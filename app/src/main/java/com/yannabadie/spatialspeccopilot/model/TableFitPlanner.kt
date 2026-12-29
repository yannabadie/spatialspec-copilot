package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfaceOffsetSnapResult
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.hypot
import kotlin.math.sin

data class TableFitResult(
    val tableWidthMeters: Float,
    val tableDepthMeters: Float,
    val footprintWidthMeters: Float,
    val footprintDepthMeters: Float,
    val paddingMeters: Float,
    val fits: Boolean,
    val overflowXMeters: Float,
    val overflowZMeters: Float,
    val contourOverflowMeters: Float = 0f,
    val maxFittingScale: Float?,
    val maxFittingExplodeFraction: Float?,
    val recommendation: String
)

/** Projected corners of the displayed view in table-local XZ (yaw, scale, case boxes, isolation). */
data class ProjectedFootprint(
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float,
    val corners: List<Pair<Float, Float>>
) {
    val width: Float get() = maxX - minX
    val depth: Float get() = maxZ - minZ
}

/** Shared legal offset range for the displayed projected footprint on a table. */
data class SurfaceOffsetBounds(
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float
) {
    val valid: Boolean get() = minX <= maxX && minZ <= maxZ
}

data class ProjectedOverflow(
    val xMeters: Float,
    val zMeters: Float,
    val contourMeters: Float,
    val worstMeters: Float
)

/**
 * Checks whether the current assembly scale/separation fits on the detected TABLE surface.
 * A margin is kept at the table edge; anything larger is refused (no visual overflow).
 */
object TableFitPlanner {
    const val EDGE_PADDING_METERS: Float = 0.05f

    /** Every overrun starts at the line drawn [EDGE_PADDING_METERS] inside the edge of the table: a view 9 cm past that line is 4 cm past the table. */
    const val PAST_THE_USABLE_EDGE: String = "past the usable edge"

    /** Shared search limit for initial seated placement and native-table offset bounds. */
    const val MAX_OFFSET_SEARCH_METERS: Float = 0.60f

    fun pastTheUsableEdge(meters: Float): String = pastTheUsableEdge(meters, exactTenths = false)

    /** Formats an overrun from the usable edge; [exactTenths] rounds up to tenths so sliding back by that distance fits. */
    fun pastTheUsableEdge(meters: Float, exactTenths: Boolean): String = if (exactTenths) {
        val cm = ceil((meters * 100.0 - 0.001) * 10.0).coerceAtLeast(0.0) / 10.0
        String.format(Locale.US, "%.1f cm %s", cm, PAST_THE_USABLE_EDGE)
    } else {
        String.format(Locale.US, if (meters < 0.01f) "%.1f cm %s" else "%.0f cm %s", meters * 100f, PAST_THE_USABLE_EDGE)
    }

    fun evaluate(state: SpatialSpecState): TableFitResult? {
        if (!state.detectedSurface.isDetected || !state.isSurfaceLocked) return null
        return evaluate(
            tableWidthMeters = state.detectedSurface.widthMeters,
            tableDepthMeters = state.detectedSurface.depthMeters,
            state = state
        )
    }

    fun evaluate(
        tableWidthMeters: Float,
        tableDepthMeters: Float,
        state: SpatialSpecState
    ): TableFitResult {
        val usableWidth = max(0.05f, tableWidthMeters - 2f * EDGE_PADDING_METERS)
        val usableDepth = max(0.05f, tableDepthMeters - 2f * EDGE_PADDING_METERS)
        val scale = SceneSurfaceCatalog.clampScale(state.assemblyScale)
        val explode = state.explodeFactor.coerceIn(0f, 1f)
        val footprint = projectedFootprint(state, explodeFraction = explode, scale = scale)
        val footprintW = footprint.width
        val footprintD = footprint.depth
        val offsetX = state.effectiveSurfaceOffsetXMeters
        val offsetZ = state.effectiveSurfaceOffsetZMeters
        val halfW = usableWidth * 0.5f
        val halfD = usableDepth * 0.5f
        val overflowX = max(
            0f,
            max(
                footprint.maxX + offsetX - halfW,
                -halfW - (footprint.minX + offsetX)
            )
        )
        val overflowZ = max(
            0f,
            max(
                footprint.maxZ + offsetZ - halfD,
                -halfD - (footprint.minZ + offsetZ)
            )
        )
        val contourOverflow = contourOverflowCorners(
            surface = state.detectedSurface,
            corners = footprint.corners,
            offsetX = offsetX,
            offsetZ = offsetZ
        )
        val fits = overflowX <= 0.0005f && overflowZ <= 0.0005f && contourOverflow <= 0.0005f

        // Maxima include the real contour and the current footprint offset (no impossible advice).
        val maxFittingScale: Float? = when {
            fitsCandidate(state, explode, SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE, usableWidth, usableDepth) ->
                SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE
            !fitsCandidate(state, explode, SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE, usableWidth, usableDepth) ->
                null
            else -> {
                var low = SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE
                var high = SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE
                repeat(18) {
                    val mid = (low + high) * 0.5f
                    if (fitsCandidate(state, explode, mid, usableWidth, usableDepth)) {
                        low = mid
                    } else {
                        high = mid
                    }
                }
                var rounded = kotlin.math.floor(low * 100f) / 100f
                while (rounded > SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE &&
                    !fitsCandidate(state, explode, rounded, usableWidth, usableDepth)
                ) {
                    rounded = ((rounded * 100f).toInt() - 1).coerceAtLeast(1) / 100f
                }
                if (fitsCandidate(state, explode, rounded, usableWidth, usableDepth)) rounded else low
            }
        }
        val maxExplode: Float? = when {
            fitsCandidate(state, 1f, scale, usableWidth, usableDepth) -> 1f
            !fitsCandidate(state, 0f, scale, usableWidth, usableDepth) -> null
            else -> {
                var low = 0f
                var high = 1f
                repeat(18) {
                    val mid = (low + high) * 0.5f
                    if (fitsCandidate(state, mid, scale, usableWidth, usableDepth)) {
                        low = mid
                    } else {
                        high = mid
                    }
                }
                var rounded = kotlin.math.floor(low * 100f) / 100f
                while (rounded > 0f &&
                    !fitsCandidate(state, rounded, scale, usableWidth, usableDepth)
                ) {
                    rounded = (((rounded * 100f).toInt() - 1).coerceAtLeast(0)) / 100f
                }
                if (fitsCandidate(state, rounded, scale, usableWidth, usableDepth)) rounded else low
            }
        }
        fun limitText(): String = buildString {
            val parts = mutableListOf<String>()
            if (maxFittingScale != null) {
                parts += String.format(Locale.US, "scale <= %.2fx", maxFittingScale)
            }
            if (maxExplode != null) {
                parts += String.format(Locale.US, "explode <= %d%%", (maxExplode * 100f).toInt())
            }
            if (parts.isEmpty()) {
                append("re-center on TABLE / enlarge table (no fitting scale or explode at this offset)")
            } else {
                append("reduce to ")
                append(parts.joinToString(" or "))
            }
        }

        fun formatExcess(value: Float): String = if (value < 0.01f) {
            String.format(Locale.US, "%.2f mm", value * 1000f)
        } else {
            String.format(Locale.US, "+%.2f m", value)
        }
        val recommendation = if (fits) {
            String.format(
                Locale.US,
                "FITS: %.2f x %.2f m footprint at %.2fx / %d%% on %.2f x %.2f m TABLE " +
                    "(usable %.2f x %.2f m; max scale %.2fx, max explode %d%%).",
                footprintW,
                footprintD,
                scale,
                (explode * 100f).toInt(),
                tableWidthMeters,
                tableDepthMeters,
                usableWidth,
                usableDepth,
                maxFittingScale ?: 0f,
                ((maxExplode ?: 0f) * 100f).toInt()
            )
        } else {
            if (overflowX > 0.0005f || overflowZ > 0.0005f) {
                String.format(
                    Locale.US,
                    "OVERFLOW REFUSED: %.2f x %.2f m footprint exceeds usable %.2f x %.2f m TABLE by " +
                        "%s X / %s Z; at current offset %+.2f X / %+.2f Z m. %s.",
                    footprintW,
                    footprintD,
                    usableWidth,
                    usableDepth,
                    formatExcess(overflowX),
                    formatExcess(overflowZ),
                    state.effectiveSurfaceOffsetXMeters,
                    state.effectiveSurfaceOffsetZMeters,
                    limitText()
                )
            } else {
                String.format(
                    Locale.US,
                    "OVERFLOW REFUSED: %.2f x %.2f m footprint corners exceed the real TABLE contour " +
                        "inset by %.0f mm (overrun %s). %s.",
                    footprintW,
                    footprintD,
                    EDGE_PADDING_METERS * 1000f,
                    formatExcess(contourOverflow),
                    limitText()
                )
            }
        }
        return TableFitResult(
            tableWidthMeters = tableWidthMeters,
            tableDepthMeters = tableDepthMeters,
            footprintWidthMeters = footprintW,
            footprintDepthMeters = footprintD,
            paddingMeters = EDGE_PADDING_METERS,
            fits = fits,
            overflowXMeters = overflowX,
            overflowZMeters = overflowZ,
            contourOverflowMeters = contourOverflow,
            maxFittingScale = maxFittingScale,
            maxFittingExplodeFraction = maxExplode,
            recommendation = recommendation
        )
    }

    /** The same view, opened no wider than the table allows at this place. */
    fun openedToFit(state: SpatialSpecState): SpatialSpecState {
        val widest = evaluate(state)?.maxFittingExplodeFraction ?: return state
        return state.copy(explodeFactor = minOf(state.explodeFactor, widest))
    }

    fun fitsAt(
        state: SpatialSpecState,
        explodeFraction: Float = state.explodeFactor,
        scale: Float = state.assemblyScale
    ): Boolean {
        if (!state.detectedSurface.isDetected || !state.isSurfaceLocked) return true
        val footprint = projectedFootprint(state, explodeFraction, scale)
        val offsetX = state.effectiveSurfaceOffsetXMeters
        val offsetZ = state.effectiveSurfaceOffsetZMeters
        return projectedOffsetOverflow(
            surface = state.detectedSurface,
            footprint = footprint,
            offsetX = offsetX,
            offsetZ = offsetZ
        ) <= 0.0005f
    }

    /**
     * Projects the real case boxes of the displayed view (active parts, case centres and
     * dimensions, explosion, yaw and scale) into table-local XZ corners. Isolated groups are
     * recentred on the table centre like [SpatialSpecState.displayOffsetFor].
     */
    fun projectedFootprint(
        state: SpatialSpecState,
        explodeFraction: Float = state.explodeFactor,
        scale: Float = state.assemblyScale
    ): ProjectedFootprint {
        val explode = explodeFraction.coerceIn(0f, 1f)
        val caseSpec = EffectiveGeometry.caseForState(state)
        val visibleIds = state.renderedVisiblePartIds
        if (visibleIds.isEmpty()) return ProjectedFootprint(0f, 0f, 0f, 0f, emptyList())
        val boxes = PartId.entries.associateWith { id ->
            EffectiveGeometry.boxFor(caseSpec, id, explode, state.designVariant)
        }
        val recenter = isolationRecenter(state, boxes, state.isolatedPartIds)
        val yaw = Math.toRadians(state.turntableYawDeg.toDouble())
        val pitch = Math.toRadians(state.turntablePitchDeg.toDouble())
        val cosY = cos(yaw).toFloat()
        val sinY = sin(yaw).toFloat()
        val cosX = cos(pitch).toFloat()
        val sinX = sin(pitch).toFloat()
        val corners = ArrayList<Pair<Float, Float>>(visibleIds.size * 8)
        visibleIds.forEach { partId ->
            val box = boxes.getValue(partId)
            val slice = state.sectionSliceFor(partId)
            val nominal = SpatialSpecCatalog.requirePart(partId, state.designVariant).dimensionsMeters
            val sx = box.sizeMeters.x / nominal.x * when (state.sectionAxis) {
                SectionAxis.X_LATERAL -> slice.scaleFraction
                else -> 1f
            }
            val sy = box.sizeMeters.y / nominal.y * when (state.sectionAxis) {
                SectionAxis.Y_AXIAL -> slice.scaleFraction
                else -> 1f
            }
            val sz = box.sizeMeters.z / nominal.z * when (state.sectionAxis) {
                SectionAxis.Z_FORE_AFT -> slice.scaleFraction
                else -> 1f
            }
            val halfX = nominal.x * sx * 0.5f
            val halfY = nominal.y * sy * 0.5f
            val halfZ = nominal.z * sz * 0.5f
            val base = box.centerMeters + recenter
            val center = when (state.sectionAxis) {
                SectionAxis.X_LATERAL -> base + Vec3(slice.localAxisShiftMeters, 0f, 0f)
                SectionAxis.Y_AXIAL -> base + Vec3(0f, slice.localAxisShiftMeters, 0f)
                SectionAxis.Z_FORE_AFT -> base + Vec3(0f, 0f, slice.localAxisShiftMeters)
            }
            for (dx in floatArrayOf(-halfX, halfX)) {
                for (dy in floatArrayOf(-halfY, halfY)) {
                    for (dz in floatArrayOf(-halfZ, halfZ)) {
                        val x = center.x + dx
                        val y = center.y + dy
                        val z = center.z + dz
                        val rx = x * cosY + z * sinY
                        val rzYaw = -x * sinY + z * cosY
                        val rz = y * sinX + rzYaw * cosX
                        corners += (rx * scale) to (rz * scale)
                    }
                }
            }
        }
        if (corners.isEmpty()) return ProjectedFootprint(0f, 0f, 0f, 0f, emptyList())
        return ProjectedFootprint(
            minX = corners.minOf { it.first },
            maxX = corners.maxOf { it.first },
            minZ = corners.minOf { it.second },
            maxZ = corners.maxOf { it.second },
            corners = corners
        )
    }

    private fun isolationRecenter(
        caseSpec: GeometryCaseSpec,
        designVariant: DesignVariant,
        isolatedPartIds: List<PartId>,
        boxes: Map<PartId, PartBoxSpec>
    ): Vec3 {
        if (isolatedPartIds.isEmpty()) return Vec3(0f, 0f, 0f)
        val group = PartId.entries.filter { it in isolatedPartIds }
        if (group.isEmpty()) return Vec3(0f, 0f, 0f)
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        group.forEach { id ->
            val box = boxes.getValue(id)
            val half = box.sizeMeters * 0.5f
            minX = min(minX, box.centerMeters.x - half.x)
            maxX = max(maxX, box.centerMeters.x + half.x)
            minY = min(minY, box.centerMeters.y - half.y)
            minZ = min(minZ, box.centerMeters.z - half.z)
            maxZ = max(maxZ, box.centerMeters.z + half.z)
        }
        if (!minX.isFinite() || !maxX.isFinite() || !minY.isFinite() || !minZ.isFinite() || !maxZ.isFinite()) {
            return Vec3(0f, 0f, 0f)
        }
        return Vec3(
            -(minX + maxX) * 0.5f,
            -minY - GeometryBaseCatalog.COLLAR_FOOT_BELOW_PIVOT_M,
            -(minZ + maxZ) * 0.5f
        )
    }

    private fun isolationRecenter(
        caseSpec: GeometryCaseSpec,
        isolatedPartIds: List<PartId>,
        boxes: Map<PartId, PartBoxSpec>
    ): Vec3 = isolationRecenter(caseSpec, DesignVariant.REV_A_BASELINE, isolatedPartIds, boxes)

    private fun isolationRecenter(
        state: SpatialSpecState,
        boxes: Map<PartId, PartBoxSpec>,
        isolatedPartIds: List<PartId>
    ): Vec3 = isolationRecenter(EffectiveGeometry.caseForState(state), state.designVariant, isolatedPartIds, boxes)

    fun projectedFootprint(
        caseSpec: GeometryCaseSpec,
        designVariant: DesignVariant = DesignVariant.REV_A_BASELINE,
        yawDeg: Float = 0f,
        explodeFraction: Float = 0f,
        scale: Float = 1f,
        isolatedPartIds: List<PartId> = emptyList(),
        pitchDeg: Float = 0f
    ): ProjectedFootprint {
        val explode = explodeFraction.coerceIn(0f, 1f)
        val sourceIds = if (isolatedPartIds.isEmpty()) caseSpec.parts.map { it.partId } else isolatedPartIds
        val boxes = PartId.entries.associateWith { id ->
            EffectiveGeometry.boxFor(caseSpec, id, explode, designVariant)
        }
        val recenter = isolationRecenter(caseSpec, designVariant, isolatedPartIds, boxes)
        val yaw = Math.toRadians(yawDeg.toDouble())
        val pitch = Math.toRadians(pitchDeg.toDouble())
        val cosY = cos(yaw).toFloat(); val sinY = sin(yaw).toFloat()
        val cosX = cos(pitch).toFloat(); val sinX = sin(pitch).toFloat()
        val corners = ArrayList<Pair<Float, Float>>(sourceIds.size * 8)
        sourceIds.forEach { id ->
            val box = boxes.getValue(id)
            val center = box.centerMeters + recenter
            val half = box.sizeMeters * 0.5f
            for (dx in floatArrayOf(-half.x, half.x)) for (dy in floatArrayOf(-half.y, half.y)) for (dz in floatArrayOf(-half.z, half.z)) {
                val x = center.x + dx
                val y = center.y + dy
                val z = center.z + dz
                val rx = x * cosY + z * sinY
                val rzYaw = -x * sinY + z * cosY
                val rz = y * sinX + rzYaw * cosX
                corners += (rx * scale) to (rz * scale)
            }
        }
        if (corners.isEmpty()) return ProjectedFootprint(0f, 0f, 0f, 0f, emptyList())
        return ProjectedFootprint(
            minX = corners.minOf { it.first },
            maxX = corners.maxOf { it.first },
            minZ = corners.minOf { it.second },
            maxZ = corners.maxOf { it.second },
            corners = corners
        )
    }

    fun overflowComponents(
        surface: DetectedHorizontalSurface,
        footprint: ProjectedFootprint,
        offsetX: Float,
        offsetZ: Float,
        headroomMeters: Float = 0f
    ): ProjectedOverflow {
        val usableWidth = max(0.05f, surface.widthMeters - 2f * EDGE_PADDING_METERS - headroomMeters)
        val usableDepth = max(0.05f, surface.depthMeters - 2f * EDGE_PADDING_METERS - headroomMeters)
        val halfW = usableWidth * 0.5f
        val halfD = usableDepth * 0.5f
        val overflowX = max(0f, max(footprint.maxX + offsetX - halfW, -halfW - (footprint.minX + offsetX)))
        val overflowZ = max(0f, max(footprint.maxZ + offsetZ - halfD, -halfD - (footprint.minZ + offsetZ)))
        val contour = contourOverflowCorners(surface, footprint.corners, offsetX, offsetZ, headroomMeters * 0.5f)
        return ProjectedOverflow(overflowX, overflowZ, contour, maxOf(overflowX, overflowZ, contour))
    }

    fun projectedOffsetOverflow(
        surface: DetectedHorizontalSurface,
        footprint: ProjectedFootprint,
        offsetX: Float,
        offsetZ: Float,
        headroomMeters: Float = 0f
    ): Float = overflowComponents(surface, footprint, offsetX, offsetZ, headroomMeters).worstMeters

    /** Maximum violation (metres) of the projected footprint at an offset, headroom included. */
        /** Legal rectangle offset bounds shared by placement, slide and diagnosis. */
    fun offsetBounds(
        surface: DetectedHorizontalSurface,
        footprint: ProjectedFootprint,
        headroomMeters: Float = 0f
    ): SurfaceOffsetBounds {
        val usableWidth = max(
            0.05f,
            surface.widthMeters - 2f * EDGE_PADDING_METERS - headroomMeters
        )
        val usableDepth = max(
            0.05f,
            surface.depthMeters - 2f * EDGE_PADDING_METERS - headroomMeters
        )
        val rawMinX = -usableWidth * 0.5f - footprint.minX
        val rawMaxX = usableWidth * 0.5f - footprint.maxX
        val rawMinZ = -usableDepth * 0.5f - footprint.minZ
        val rawMaxZ = usableDepth * 0.5f - footprint.maxZ
        return SurfaceOffsetBounds(
            minX = max(rawMinX, -MAX_OFFSET_SEARCH_METERS),
            maxX = min(rawMaxX, MAX_OFFSET_SEARCH_METERS),
            minZ = max(rawMinZ, -MAX_OFFSET_SEARCH_METERS),
            maxZ = min(rawMaxZ, MAX_OFFSET_SEARCH_METERS)
        )
    }

    /** Clamp a native-table slide to shared geometric bounds, keeping magnetic centre snap. */
    fun clampSurfaceOffsetToBounds(
        rawX: Float,
        rawZ: Float,
        bounds: SurfaceOffsetBounds
    ): SurfaceOffsetSnapResult {
        if (!bounds.valid) {
            return SurfaceOffsetSnapResult(0f, 0f, snappedToCenter = true)
        }
        val x = rawX.coerceIn(bounds.minX, bounds.maxX)
        val z = rawZ.coerceIn(bounds.minZ, bounds.maxZ)
        val radial = hypot(x.toDouble(), z.toDouble()).toFloat()
        return if (radial <= SceneSurfaceCatalog.MAGNETIC_SNAP_RADIUS_M) {
            SurfaceOffsetSnapResult(0f, 0f, snappedToCenter = true)
        } else {
            SurfaceOffsetSnapResult(x, z, snappedToCenter = false)
        }
    }

    private fun fitsCandidate(
        state: SpatialSpecState,
        explodeFraction: Float,
        scale: Float,
        usableWidth: Float,
        usableDepth: Float
    ): Boolean {
        val footprint = projectedFootprint(state, explodeFraction, scale)
        val offsetX = state.effectiveSurfaceOffsetXMeters
        val offsetZ = state.effectiveSurfaceOffsetZMeters
        val halfW = usableWidth * 0.5f
        val halfD = usableDepth * 0.5f
        if (footprint.maxX + offsetX > halfW + 0.0005f) return false
        if (footprint.minX + offsetX < -halfW - 0.0005f) return false
        if (footprint.maxZ + offsetZ > halfD + 0.0005f) return false
        if (footprint.minZ + offsetZ < -halfD - 0.0005f) return false
        return contourOverflowCorners(
            surface = state.detectedSurface,
            corners = footprint.corners,
            offsetX = offsetX,
            offsetZ = offsetZ
        ) <= 0.0005f
    }

    fun contourOverflowCorners(
        surface: DetectedHorizontalSurface,
        corners: List<Pair<Float, Float>>,
        offsetX: Float,
        offsetZ: Float,
        extraInsetMeters: Float = 0f
    ): Float {
        if (!surface.isDetected || surface.contourXZ.size < 3) return 0f
        val contour = surface.contourXZ
        val local = contour.map {
            SurfaceContourPoint(
                it.x - surface.centerXMeters,
                it.z - surface.centerZMeters
            )
        }
        var signedArea = 0.0
        for (index in local.indices) {
            val a = local[index]
            val b = local[(index + 1) % local.size]
            signedArea += (a.x * b.z - b.x * a.z).toDouble()
        }
        if (kotlin.math.abs(signedArea) < 1e-7) return 0f
        val orientation = if (signedArea > 0.0) 1f else -1f
        var worstViolation = 0f
        corners.forEach { (rawX, rawZ) ->
            val px = rawX + offsetX
            val pz = rawZ + offsetZ
            var cornerViolation = 0f
            for (index in local.indices) {
                val a = local[index]
                val b = local[(index + 1) % local.size]
                val dx = b.x - a.x
                val dz = b.z - a.z
                val length = hypot(dx.toDouble(), dz.toDouble()).toFloat()
                if (length < 1e-5f) continue
                val cross = (dx * (pz - a.z) - dz * (px - a.x)) * orientation / length
                val insideSigned = cross - EDGE_PADDING_METERS - extraInsetMeters
                if (insideSigned < -cornerViolation) {
                    cornerViolation = -insideSigned
                }
            }
            worstViolation = max(worstViolation, cornerViolation)
        }
        return worstViolation
    }

    /**
     * Signed distance by which the scaled footprint corners exceed the actual vertex-derived
     * tabletop contour inset by [EDGE_PADDING_METERS]. Returns 0 when there is no contour.
     */
    fun contourOverflowMeters(
        state: SpatialSpecState,
        footprintWidthMeters: Float,
        footprintDepthMeters: Float
    ): Float {
        return contourOverflowMeters(
            surface = state.detectedSurface,
            offsetX = if (state.isSurfaceLocked) state.effectiveSurfaceOffsetXMeters else 0f,
            offsetZ = if (state.isSurfaceLocked) state.effectiveSurfaceOffsetZMeters else 0f,
            footprintWidthMeters = footprintWidthMeters,
            footprintDepthMeters = footprintDepthMeters
        )
    }

    fun contourOverflowMeters(
        surface: DetectedHorizontalSurface,
        offsetX: Float,
        offsetZ: Float,
        footprintWidthMeters: Float,
        footprintDepthMeters: Float
    ): Float {
        if (!surface.isDetected || surface.contourXZ.size < 3) return 0f
        val contour = surface.contourXZ
        val local = contour.map {
            SurfaceContourPoint(
                it.x - surface.centerXMeters,
                it.z - surface.centerZMeters
            )
        }
        val signedArea = (0 until local.size).sumOf { index ->
            val a = local[index]
            val b = local[(index + 1) % local.size]
            (a.x * b.z - b.x * a.z).toDouble()
        }
        if (kotlin.math.abs(signedArea) < 1e-7) return 0f
        val orientation = if (signedArea > 0.0) 1f else -1f
        val halfW = footprintWidthMeters * 0.5f
        val halfD = footprintDepthMeters * 0.5f
        val corners = listOf(
            offsetX - halfW to offsetZ - halfD,
            offsetX + halfW to offsetZ - halfD,
            offsetX + halfW to offsetZ + halfD,
            offsetX - halfW to offsetZ + halfD
        )
        var worstViolation = 0f
        corners.forEach { (px, pz) ->
            var cornerViolation = 0f
            for (index in local.indices) {
                val a = local[index]
                val b = local[(index + 1) % local.size]
                val dx = b.x - a.x
                val dz = b.z - a.z
                val length = hypot(dx.toDouble(), dz.toDouble()).toFloat()
                if (length < 1e-5f) continue
                val cross = (dx * (pz - a.z) - dz * (px - a.x)) * orientation / length
                val insideSigned = cross - EDGE_PADDING_METERS
                if (insideSigned < -cornerViolation) {
                    cornerViolation = -insideSigned
                }
            }
            worstViolation = max(worstViolation, cornerViolation)
        }
        return worstViolation
    }

    private fun fitsExplode(
        state: SpatialSpecState,
        explodeFraction: Float,
        scale: Float,
        usableWidth: Float,
        usableDepth: Float
    ): Boolean {
        val (w, d) = footprintAt(state, explodeFraction, scale)
        return w <= usableWidth + 0.0005f && d <= usableDepth + 0.0005f
    }

    /** Width (X) and depth (Z) in metres at the requested scale for the displayed view. */
    fun footprintAt(
        state: SpatialSpecState,
        explodeFraction: Float,
        scale: Float
    ): Pair<Float, Float> {
        val footprint = projectedFootprint(state, explodeFraction, scale)
        return footprint.width to footprint.depth
    }
}
