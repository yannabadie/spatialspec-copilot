package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceOffsetSnapResult
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Places the seated assembly inside the detected TABLE at the point furthest from the viewer
 * while its footprint still fits the real contour. On a close table (the living-room coffee
 * table), this lifts the model further into the downward view so the user sees it on the table
 * without being asked to step back. Far tables and missing poses keep the table centre.
 */
object SeatedPlacementPlanner {
    /** Tables closer than this between viewer and centre are eligible for auto placement. */
    const val CLOSE_TABLE_DISTANCE_M: Float = 1.20f
    /** Maximum offset searched along the viewer-to-table direction (documented limit 0.60 m). */
    const val SEARCH_LIMIT_M: Float = TableFitPlanner.MAX_OFFSET_SEARCH_METERS
    private const val PLACEMENT_HEADROOM_METERS = 0.04f

    fun placementFor(
        state: SpatialSpecState,
        surface: DetectedHorizontalSurface,
        viewerX: Float = state.surfaceViewerX,
        viewerZ: Float = state.surfaceViewerZ,
        poseAvailable: Boolean = state.surfaceViewerPoseAvailable
    ): SurfaceOffsetSnapResult {
        if (!surface.isDetected || !poseAvailable) {
            return SurfaceOffsetSnapResult(0f, 0f, snappedToCenter = true)
        }
        val placementState = state.copy(
            isolatedPartIds = emptyList(),
            turntablePitchDeg = SceneSurfaceCatalog.SURFACE_LOCKED_PITCH_DEG
        )
        val footprint = TableFitPlanner.projectedFootprint(
            state = placementState,
            explodeFraction = state.explodeFactor,
            scale = state.assemblyScale
        )
        return inViewOffset(
            surface = surface,
            viewerX = viewerX,
            viewerZ = viewerZ,
            footprint = footprint,
            poseAvailable = poseAvailable
        )
    }

    fun inViewOffset(
        surface: DetectedHorizontalSurface,
        viewerX: Float,
        viewerZ: Float,
        footprintWidthMeters: Float,
        footprintDepthMeters: Float,
        poseAvailable: Boolean
    ): SurfaceOffsetSnapResult {
        if (!footprintWidthMeters.isFinite() || !footprintDepthMeters.isFinite() ||
            footprintWidthMeters <= 0f || footprintDepthMeters <= 0f
        ) {
            return SurfaceOffsetSnapResult(0f, 0f, snappedToCenter = true)
        }
        val halfW = footprintWidthMeters * 0.5f
        val halfD = footprintDepthMeters * 0.5f
        val footprint = ProjectedFootprint(
            minX = -halfW,
            maxX = halfW,
            minZ = -halfD,
            maxZ = halfD,
            corners = listOf(
                -halfW to -halfD,
                halfW to -halfD,
                halfW to halfD,
                -halfW to halfD
            )
        )
        return inViewOffset(
            surface = surface,
            viewerX = viewerX,
            viewerZ = viewerZ,
            footprint = footprint,
            poseAvailable = poseAvailable
        )
    }

    fun inViewOffset(
        surface: DetectedHorizontalSurface,
        viewerX: Float,
        viewerZ: Float,
        footprint: ProjectedFootprint,
        poseAvailable: Boolean
    ): SurfaceOffsetSnapResult {
        val centered = SurfaceOffsetSnapResult(0f, 0f, snappedToCenter = true)
        if (!poseAvailable || !surface.isDetected) return centered
        if (footprint.width <= 0f || footprint.depth <= 0f) return centered
        val toCenterX = surface.centerXMeters - viewerX
        val toCenterZ = surface.centerZMeters - viewerZ
        val horizontalDistance = hypot(toCenterX.toDouble(), toCenterZ.toDouble()).toFloat()
        if (horizontalDistance > CLOSE_TABLE_DISTANCE_M || horizontalDistance < 0.001f) {
            return centered
        }
        val bounds = TableFitPlanner.offsetBounds(
            surface = surface,
            footprint = footprint,
            headroomMeters = PLACEMENT_HEADROOM_METERS
        )
        if (!bounds.valid || 0f !in bounds.minX..bounds.maxX || 0f !in bounds.minZ..bounds.maxZ) {
            return centered
        }
        fun fitsAt(offsetX: Float, offsetZ: Float): Boolean =
            TableFitPlanner.projectedOffsetOverflow(
                surface = surface,
                footprint = footprint,
                offsetX = offsetX,
                offsetZ = offsetZ,
                headroomMeters = PLACEMENT_HEADROOM_METERS
            ) <= 0f

        if (!fitsAt(0f, 0f)) return centered
        val dirX = toCenterX / horizontalDistance
        val dirZ = toCenterZ / horizontalDistance
        var low = 0f
        var high = SEARCH_LIMIT_M
        repeat(18) {
            val mid = (low + high) * 0.5f
            if (fitsAt(mid * dirX, mid * dirZ)) low = mid else high = mid
        }
        if (low <= SceneSurfaceCatalog.MAGNETIC_SNAP_RADIUS_M) return centered
        return SurfaceOffsetSnapResult(
            offsetXMeters = low * dirX,
            offsetZMeters = low * dirZ,
            snappedToCenter = false
        )
    }
}
