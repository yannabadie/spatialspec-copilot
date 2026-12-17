package com.yannabadie.spatialspeccopilot.model

import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Pure rule for the eye-level escape card shown after auto-seat: the seated assembly is
 * considered outside a horizontal gaze when the downward angle from the user's eye height to
 * the table top, over the horizontal eye-to-table distance, exceeds a vertical-FOV margin.
 */
object SeatedViewHintPolicy {
    const val MIN_DOWN_ANGLE_DEGREES: Float = 32f
    const val MIN_HORIZONTAL_DISTANCE_M: Float = 0.05f

    fun downAngleDegrees(
        eyeHeightMeters: Float,
        tableTopY: Float,
        viewerXMeters: Float,
        viewerZMeters: Float,
        tableCenterXMeters: Float,
        tableCenterZMeters: Float
    ): Float {
        val horizontalDistance = hypot(
            (tableCenterXMeters - viewerXMeters).toDouble(),
            (tableCenterZMeters - viewerZMeters).toDouble()
        ).coerceAtLeast(MIN_HORIZONTAL_DISTANCE_M.toDouble())
        val eyeAboveTable = (eyeHeightMeters - tableTopY).coerceAtLeast(0f)
        return Math.toDegrees(
            atan2(eyeAboveTable.toDouble(), horizontalDistance)
        ).toFloat()
    }

    fun shouldShow(
        isSeated: Boolean,
        isSurfaceDetected: Boolean,
        dismissed: Boolean,
        downAngleDegrees: Float,
        poseAvailable: Boolean = true
    ): Boolean = isSeated && isSurfaceDetected && !dismissed &&
        (!poseAvailable || (downAngleDegrees.isFinite() && downAngleDegrees > MIN_DOWN_ANGLE_DEGREES))
}
