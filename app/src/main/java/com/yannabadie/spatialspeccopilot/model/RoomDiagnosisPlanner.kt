package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Makes the computed diagnosis depend on the detected TABLE and its real contour when the
 * assembly is seated on it. Plans that cannot fit are refused with the overrun in metres,
 * reduced to fit, switched to a section cut when an enlarged model only fits assembled, or
 * reduced to the conflict part isolated and recentred on the TABLE when even the assembled
 * assembly is too wide.
 */
object RoomDiagnosisPlanner {
    private const val FIT_TOLERANCE = 0.0005f
    private const val SECTION_HALF_SPAN_METERS = 0.24f
    private const val SECTION_SPAN_METERS = 0.48f

    private data class WorstRule(
        val rule: ClearanceRuleSpec,
        val sectionDepth: Float
    )

    private data class IsolationChoice(
        val partIds: List<PartId>,
        val scale: Float
    )

    fun plan(
        caseSpec: GeometryCaseSpec,
        state: SpatialSpecState,
        requestedExplodeFraction: Float,
        requestedScale: Float,
        requestedYawDeg: Float = state.turntableYawDeg,
        explodedPreview: Boolean = false
    ): RoomPlanSummary {
        val surface = state.detectedSurface
        val available = surface.isDetected && state.isSurfaceLocked
        val reqExplode = requestedExplodeFraction.coerceIn(0f, 1f)
        val reqScale = SceneSurfaceCatalog.clampScale(requestedScale)
        if (!available) {
            return RoomPlanSummary(
                available = false,
                requestedScale = reqScale,
                plannedScale = reqScale,
                requestedExplodeFraction = reqExplode,
                plannedExplodeFraction = reqExplode,
                summaryLine = "What this room changed · no seated native TABLE detected " +
                    "(reference fallback only) — R1/R2 clearances unchanged."
            )
        }
        val usableWidth = max(0.05f, surface.widthMeters - 2f * TableFitPlanner.EDGE_PADDING_METERS)
        val usableDepth = max(0.05f, surface.depthMeters - 2f * TableFitPlanner.EDGE_PADDING_METERS)
        val contourAvailable = surface.contourXZ.size >= 3

        val offsetX = state.effectiveSurfaceOffsetXMeters
        val offsetZ = state.effectiveSurfaceOffsetZMeters
        val halfUsableWidth = usableWidth * 0.5f
        val halfUsableDepth = usableDepth * 0.5f

        fun footprint(explode: Float, scale: Float): ProjectedFootprint =
            TableFitPlanner.projectedFootprint(
                caseSpec = caseSpec,
                designVariant = state.designVariant,
                yawDeg = requestedYawDeg,
                pitchDeg = state.turntablePitchDeg,
                explodeFraction = explode,
                scale = scale
            )

        fun fits(explode: Float, scale: Float): Boolean =
            TableFitPlanner.projectedOffsetOverflow(
                surface = surface,
                footprint = footprint(explode, scale),
                offsetX = offsetX,
                offsetZ = offsetZ
            ) <= FIT_TOLERANCE

        fun rectFits(explode: Float, scale: Float): Boolean {
            val fp = footprint(explode, scale)
            return fp.maxX + offsetX <= halfUsableWidth + FIT_TOLERANCE &&
                fp.minX + offsetX >= -halfUsableWidth - FIT_TOLERANCE &&
                fp.maxZ + offsetZ <= halfUsableDepth + FIT_TOLERANCE &&
                fp.minZ + offsetZ >= -halfUsableDepth - FIT_TOLERANCE
        }

        fun overrun(explode: Float, scale: Float): Float =
            TableFitPlanner.projectedOffsetOverflow(
                surface = surface,
                footprint = footprint(explode, scale),
                offsetX = offsetX,
                offsetZ = offsetZ
            )

        fun maxScaleAt(explode: Float): Float? = when {
            fits(explode, SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE) -> SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE
            !fits(explode, SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE) -> null
            else -> {
                var low = SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE
                var high = SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE
                repeat(18) {
                    val mid = (low + high) * 0.5f
                    if (fits(explode, mid)) low = mid else high = mid
                }
                low
            }
        }

        fun maxExplodeAt(scale: Float): Float? = when {
            fits(1f, scale) -> 1f
            !fits(0f, scale) -> null
            else -> {
                var low = 0f
                var high = 1f
                repeat(18) {
                    val mid = (low + high) * 0.5f
                    if (fits(mid, scale)) low = mid else high = mid
                }
                low
            }
        }

        val maxScaleRequested = maxScaleAt(reqExplode)
        val maxExplodeRequested = maxExplodeAt(reqScale)
        val requestedFits = fits(reqExplode, reqScale)
        val requestedOverrun = overrun(reqExplode, reqScale)
        val tableLabel = String.format(
            Locale.US,
            "TABLE %.2f × %.2f m%s",
            surface.widthMeters,
            surface.depthMeters,
            if (contourAvailable) " (contour)" else ""
        )
        if (requestedFits) {
            return RoomPlanSummary(
                available = true,
                tableId = surface.surfaceId,
                tableWidthMeters = surface.widthMeters,
                tableDepthMeters = surface.depthMeters,
                contourAvailable = contourAvailable,
                requestedScale = reqScale,
                plannedScale = reqScale,
                requestedExplodeFraction = reqExplode,
                plannedExplodeFraction = reqExplode,
                maxFittingScale = maxScaleRequested,
                maxFittingExplodeFraction = maxExplodeRequested,
                overrunMeters = 0f,
                fits = true,
                refused = false,
                summaryLine = "What this room changed · $tableLabel: plan fits at ${fmtScale(reqScale)} / ${pct(reqExplode)}; " +
                    "max scale ${maxScaleRequested?.let(::fmtScale) ?: "n/a"}, " +
                    "max explode ${maxExplodeRequested?.let { pct(it) } ?: "n/a"}."
            )
        }

        // Enlarged model (museum 1.65x): exploded view overruns, but the assembled footprint fits.
        // Keep the enlargement and cut the model open instead of shrinking the separation.
        if (reqScale > 1.001f && fits(0f, reqScale)) {
            val worst = worstRule(caseSpec)
            val sourceLabel = if (explodedPreview) "exploded preview" else "requested explode"
            return RoomPlanSummary(
                available = true,
                tableId = surface.surfaceId,
                tableWidthMeters = surface.widthMeters,
                tableDepthMeters = surface.depthMeters,
                contourAvailable = contourAvailable,
                requestedScale = reqScale,
                plannedScale = reqScale,
                requestedExplodeFraction = reqExplode,
                plannedExplodeFraction = 0f,
                maxFittingScale = maxScaleAt(0f),
                maxFittingExplodeFraction = maxExplodeAt(reqScale),
                overrunMeters = requestedOverrun,
                fits = true,
                refused = false,
                changedScale = false,
                changedExplode = reqExplode > 0.0005f,
                summaryLine = String.format(
                    Locale.US,
                    "%.2f× · %.0f%% %s · %s → schematic section cut",
                    reqScale,
                    reqExplode * 100f,
                    sourceLabel,
                    TableFitPlanner.pastTheUsableEdge(requestedOverrun)
                ),
                viewMode = RoomPlanViewMode.SECTION,
                explodedOverrunMeters = requestedOverrun,
                sectionAxis = worst?.rule?.axis,
                sectionDepth = worst?.sectionDepth
            )
        }

        // Even the assembled assembly at the requested scale is too wide for this table:
        // isolate the part in conflict and recentre it on the TABLE.
        if (!rectFits(0f, reqScale)) {
            val isolation = chooseIsolation(
                caseSpec = caseSpec,
                state = state,
                surface = surface,
                usableWidth = usableWidth,
                usableDepth = usableDepth,
                requestedYawDeg = requestedYawDeg
            )
            if (isolation != null) {
                val tableCm = (surface.widthMeters * 100f).roundToInt()
                val partText = if (isolation.partIds.size == 1) {
                    val singleLabel = isolation.partIds.first().plainName
                    if (kotlin.math.abs(isolation.scale - 1f) < 0.005f) {
                        "$singleLabel only, true size"
                    } else {
                        "$singleLabel only, ${fmtScale(isolation.scale)}"
                    }
                } else {
                    isolation.partIds.joinToString(" + ") { it.plainName } +
                        String.format(Locale.US, ", %.2fx", isolation.scale)
                }
                return RoomPlanSummary(
                    available = true,
                    tableId = surface.surfaceId,
                    tableWidthMeters = surface.widthMeters,
                    tableDepthMeters = surface.depthMeters,
                    contourAvailable = contourAvailable,
                    requestedScale = reqScale,
                    plannedScale = isolation.scale,
                    requestedExplodeFraction = reqExplode,
                    plannedExplodeFraction = 0f,
                    maxFittingScale = isolation.scale,
                    maxFittingExplodeFraction = 0f,
                    overrunMeters = requestedOverrun,
                    fits = true,
                    refused = false,
                    changedScale = kotlin.math.abs(reqScale - isolation.scale) > 0.001f,
                    changedExplode = reqExplode > 0.0005f,
                    summaryLine = String.format(
                        Locale.US,
                        "%d cm table · assembly too wide → %s",
                        tableCm,
                        partText
                    ),
                    viewMode = RoomPlanViewMode.ISOLATE,
                    isolatedPartIds = isolation.partIds,
                    explodedOverrunMeters = requestedOverrun
                )
            }
        }

        var plannedScale = reqScale
        var plannedExplode = reqExplode
        var changedScale = false
        var changedExplode = false
        when {
            maxExplodeRequested != null -> {
                plannedExplode = minOf(maxExplodeRequested, reqExplode)
                changedExplode = plannedExplode != reqExplode
            }
            maxScaleRequested != null -> {
                plannedScale = minOf(maxScaleRequested, reqScale)
                changedScale = plannedScale != reqScale
            }
            fits(0f, SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE) -> {
                plannedScale = SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE
                plannedExplode = maxExplodeAt(plannedScale) ?: 0f
                changedScale = true
                changedExplode = plannedExplode != reqExplode
            }
            else -> {
                val over = requestedOverrun
                val smallestOver = overrun(0f, SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE)
                return RoomPlanSummary(
                    available = true,
                    tableId = surface.surfaceId,
                    tableWidthMeters = surface.widthMeters,
                    tableDepthMeters = surface.depthMeters,
                    contourAvailable = contourAvailable,
                    requestedScale = reqScale,
                    plannedScale = reqScale,
                    requestedExplodeFraction = reqExplode,
                    plannedExplodeFraction = reqExplode,
                    maxFittingScale = null,
                    maxFittingExplodeFraction = null,
                    overrunMeters = over,
                    fits = false,
                    refused = true,
                    summaryLine = String.format(
                        Locale.US,
                        "What this room changed · ROOM OVERFLOW REFUSED: %s, %s at %.2fx / %d%% (still %s at %.2fx / 0%%).",
                        tableLabel,
                        TableFitPlanner.pastTheUsableEdge(over),
                        reqScale,
                        (reqExplode * 100f).toInt(),
                        TableFitPlanner.pastTheUsableEdge(smallestOver),
                        SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE
                    )
                )
            }
        }
        val plannedMaxScale = maxScaleAt(plannedExplode)
        val plannedMaxExplode = maxExplodeAt(plannedScale)
        val clampDescription = buildList {
            if (changedExplode) add("explode ${pct(reqExplode)} → ${pct(plannedExplode)}")
            if (changedScale) add("scale ${fmtScale(reqScale)} → ${fmtScale(plannedScale)}")
        }.joinToString(" / ")
        return RoomPlanSummary(
            available = true,
            tableId = surface.surfaceId,
            tableWidthMeters = surface.widthMeters,
            tableDepthMeters = surface.depthMeters,
            contourAvailable = contourAvailable,
            requestedScale = reqScale,
            plannedScale = plannedScale,
            requestedExplodeFraction = reqExplode,
            plannedExplodeFraction = plannedExplode,
            maxFittingScale = plannedMaxScale,
            maxFittingExplodeFraction = plannedMaxExplode,
            overrunMeters = requestedOverrun,
            fits = true,
            refused = false,
            changedScale = changedScale,
            changedExplode = changedExplode,
            summaryLine = "What this room changed · $tableLabel: $clampDescription to fit; " +
                "max scale ${plannedMaxScale?.let(::fmtScale) ?: "n/a"}, " +
                "max explode ${plannedMaxExplode?.let { pct(it) } ?: "n/a"}."
        )
    }

    private fun chooseIsolation(
        caseSpec: GeometryCaseSpec,
        state: SpatialSpecState,
        surface: DetectedHorizontalSurface,
        usableWidth: Float,
        usableDepth: Float,
        requestedYawDeg: Float
    ): IsolationChoice? {
        val worst = worstRule(caseSpec) ?: return null
        val partA = worst.rule.partA
        val partB = worst.rule.partB

        fun fitsIsolated(partIds: List<PartId>, scale: Float): Boolean {
            val fp = TableFitPlanner.projectedFootprint(
                caseSpec = caseSpec,
                designVariant = state.designVariant,
                yawDeg = requestedYawDeg,
                pitchDeg = state.turntablePitchDeg,
                explodeFraction = 0f,
                scale = scale,
                isolatedPartIds = partIds
            )
            if (fp.width <= 0f || fp.depth <= 0f) return false
            return TableFitPlanner.projectedOffsetOverflow(
                surface = surface,
                footprint = fp,
                offsetX = 0f,
                offsetZ = 0f
            ) <= 0.00005f
        }

        val pair = listOf(partA, partB).distinct()
        if (pair.size > 1 && fitsIsolated(pair, SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE)) {
            return IsolationChoice(pair, SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE)
        }
        val single = listOf(partA)
        if (fitsIsolated(single, 1.0f)) {
            return IsolationChoice(single, 1.0f)
        }
        if (fitsIsolated(single, SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE)) {
            return IsolationChoice(single, SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE)
        }
        return null
    }

    private fun worstRule(caseSpec: GeometryCaseSpec): WorstRule? {
        if (caseSpec.rules.isEmpty()) return null
        val measured = caseSpec.rules.map { rule ->
            val partA = caseSpec.part(rule.partA)
            val partB = caseSpec.part(rule.partB)
            val axis = rule.axis
            val aCenter = partA.centerOn(axis)
            val bCenter = partB.centerOn(axis)
            val faceA: Float
            val faceB: Float
            val gap: Float
            if (bCenter >= aCenter) {
                faceA = partA.maxOn(axis)
                faceB = partB.minOn(axis)
                gap = faceB - faceA
            } else {
                faceA = partA.minOn(axis)
                faceB = partB.maxOn(axis)
                gap = faceA - faceB
            }
            val marginMm = gap * 1000f - rule.requiredMm
            val interfaceCoord = (faceA + faceB) * 0.5f
            val depth = ((interfaceCoord + SECTION_HALF_SPAN_METERS) / SECTION_SPAN_METERS)
                .coerceIn(0f, 1f)
            Triple(rule, marginMm, depth)
        }.minByOrNull { it.second } ?: return null
        return WorstRule(rule = measured.first, sectionDepth = measured.third)
    }

    private fun fmtScale(scale: Float): String = String.format(Locale.US, "%.2fx", scale)
    private fun pct(fraction: Float): String = String.format(Locale.US, "%.0f%%", fraction * 100f)
}
