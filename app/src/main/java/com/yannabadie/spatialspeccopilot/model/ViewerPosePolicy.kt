package com.yannabadie.spatialspeccopilot.model

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * How far the head must move before the state hears of it. Each new state draws every panel again, and nothing in it uses the centimetre
 * once the model is seated on a table: the panels follow the head by themselves. While a table is still too far, the arrow on the floor and
 * the distance to walk need the centimetre.
 */
object ViewerPosePolicy {
    const val SEARCH_STEP_METERS = 0.01f
    const val SEATED_STEP_METERS = 0.05f
    const val HEADING_STEP_DEGREES = 5f

    fun movedEnough(last: Vec3?, now: Vec3, state: SpatialSpecState): Boolean {
        if (last == null) return true
        val step = if (state.isSurfaceLocked && state.detectedSurface.isDetected) SEATED_STEP_METERS else SEARCH_STEP_METERS
        return maxOf(abs(now.x - last.x), abs(now.y - last.y), abs(now.z - last.z)) > step
    }

    /** The state hears of a turn of the head only while it tells the way to a table too far. */
    fun turnedEnough(lastDegrees: Float, nowDegrees: Float, state: SpatialSpecState): Boolean =
        state.surfaceFarTable != null && !state.isSurfaceLocked && abs(shorterWay(nowDegrees - lastDegrees)) >= HEADING_STEP_DEGREES

    /** Horizontal direction of a gaze, in degrees to the right of the front of the stage. Straight up or down there is none: [last] stays. */
    fun headingDegrees(forward: Vec3, last: Float): Float =
        if (hypot(forward.x, forward.z) < 0.2f) last else Math.toDegrees(atan2(forward.x.toDouble(), -forward.z.toDouble())).toFloat()

    /** The same turn, by the shorter way: from -180 to 180 degrees. */
    fun shorterWay(degrees: Float): Float = ((degrees % 360f) + 540f) % 360f - 180f
}
