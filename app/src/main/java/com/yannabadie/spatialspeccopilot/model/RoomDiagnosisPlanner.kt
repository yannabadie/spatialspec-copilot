package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import java.util.Locale
import kotlin.math.max

/**
 * Makes the computed diagnosis depend on the detected TABLE and its real contour when the
 * assembly is seated on it. Plans that cannot fit are refused with the overrun in metres.
 */
object RoomDiagnosisPlanner {
    fun plan(
        caseSpec: GeometryCaseSpec,
        state: SpatialSpecState,
        requestedExplodeFraction: Float,
        requestedScale: Float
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

        fun footprint(explode: Float, scale: Float): Pair<Float, Float> {
            val parts = EffectiveGeometry.explodedParts(caseSpec, explode)
            var minX = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var minZ = Float.POSITIVE_INFINITY
            var maxZ = Float.NEGATIVE_INFINITY
            parts.forEach { part ->
                val half = part.sizeMeters * 0.5f
                minX = kotlin.math.min(minX, part.centerMeters.x - half.x)
                maxX = kotlin.math.max(maxX, part.centerMeters.x + half.x)
                minZ = kotlin.math.min(minZ, part.centerMeters.z - half.z)
                maxZ = kotlin.math.max(maxZ, part.centerMeters.z + half.z)
            }
            if (!minX.isFinite() || !maxX.isFinite()) return 0f to 0f
            return ((maxX - minX) * scale) to ((maxZ - minZ) * scale)
        }

        fun fits(explode: Float, scale: Float): Boolean {
            val (w, d) = footprint(explode, scale)
            return w <= usableWidth + 0.0005f &&
                d <= usableDepth + 0.0005f &&
                TableFitPlanner.contourOverflowMeters(state, w, d) <= 0.0005f
        }

        fun overrun(explode: Float, scale: Float): Float {
            val (w, d) = footprint(explode, scale)
            val overflowX = max(0f, w - usableWidth)
            val overflowZ = max(0f, d - usableDepth)
            val contour = TableFitPlanner.contourOverflowMeters(state, w, d)
            return maxOf(overflowX, overflowZ, contour)
        }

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
                val over = overrun(reqExplode, reqScale)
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
                        "What this room changed · ROOM OVERFLOW REFUSED: %s overrun +%.2f m at %.2fx / %d%% " +
                            "(smallest overrun at %.2fx / 0%% is +%.2f m).",
                        tableLabel,
                        over,
                        reqScale,
                        (reqExplode * 100f).toInt(),
                        SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE,
                        smallestOver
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
            overrunMeters = overrun(reqExplode, reqScale),
            fits = true,
            refused = false,
            changedScale = changedScale,
            changedExplode = changedExplode,
            summaryLine = "What this room changed · $tableLabel: $clampDescription to fit; " +
                "max scale ${plannedMaxScale?.let(::fmtScale) ?: "n/a"}, " +
                "max explode ${plannedMaxExplode?.let { pct(it) } ?: "n/a"}."
        )
    }

    private fun fmtScale(scale: Float): String = String.format(Locale.US, "%.2fx", scale)
    private fun pct(fraction: Float): String = String.format(Locale.US, "%.0f%%", fraction * 100f)
}
