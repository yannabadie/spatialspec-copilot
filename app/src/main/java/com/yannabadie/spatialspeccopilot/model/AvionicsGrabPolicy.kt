package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality

/**
 * Product fallback for the avionics bay when direct 3D drag does not reach the part:
 * an enlarged invisible grab box around the bay plus direct 1 mm step buttons that update the
 * live clearances without waiting for a diagnosis confirmation.
 */
object AvionicsGrabPolicy {
    const val STEP_METERS: Float = 0.001f
    const val AVIONICS_HIT_SCALE: Float = 1.75f

    fun grabZoneScale(partId: PartId): Float =
        if (partId == PartId.AVIONICS_BAY) AVIONICS_HIT_SCALE else 1.0f

    fun grabZoneSize(partId: PartId, dimensionsMeters: Vec3): Vec3 =
        dimensionsMeters * grabZoneScale(partId)

    /**
     * One-millimetre X step for the avionics bay. Negative steps move it outboard (away from the
     * core) and increase the R1 clearance; positive steps move it inboard.
     */
    fun stepAvionicsX(steps: Int): SpatialAction =
        SpatialAction.ManuallyMoveAvionics(
            deltaXMeters = steps * STEP_METERS,
            deltaYMeters = 0f,
            modality = SpatialInputModality.PANEL_UI
        )
}
