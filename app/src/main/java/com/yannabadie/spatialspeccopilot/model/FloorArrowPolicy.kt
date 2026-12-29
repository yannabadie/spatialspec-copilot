package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The arrow on the floor that leads to a table too far, from [start] to [tip]. */
data class FloorArrow(val start: Vec3, val tip: Vec3)

/** The arrow lies ahead of the eyes, wherever they look, points to the table and stops before it. */
object FloorArrowPolicy {
    private const val AHEAD_METERS = 3.00f
    private const val NEAREST_METERS = 0.50f

    /** A little to the right: the floating model is ahead of the eyes at the start. */
    private const val ASIDE_METERS = 0.30f
    private const val LENGTH_METERS = 1.60f

    /** Room left between the tip and the middle of the table. */
    private const val BEFORE_TABLE_METERS = 0.50f
    private const val ABOVE_FLOOR_METERS = 0.01f

    fun place(viewer: Vec3, headingDegrees: Float, table: DetectedHorizontalSurface): FloorArrow {
        val distance = hypot(table.centerXMeters - viewer.x, table.centerZMeters - viewer.z).coerceAtLeast(0.1f)
        val way = Vec3((table.centerXMeters - viewer.x) / distance, 0f, (table.centerZMeters - viewer.z) / distance)
        val heading = Math.toRadians(headingDegrees.toDouble())
        val ahead = Vec3(sin(heading).toFloat(), 0f, -cos(heading).toFloat())
        val aside = Vec3(-ahead.z, 0f, ahead.x)
        // How much one metre ahead, and the step aside, bring the arrow closer to the table.
        val closer = ahead.x * way.x + ahead.z * way.z
        val room = distance - BEFORE_TABLE_METERS - LENGTH_METERS - ASIDE_METERS * (aside.x * way.x + aside.z * way.z)
        val metersAhead = if (closer > 0f) (room / closer).coerceIn(NEAREST_METERS, AHEAD_METERS) else AHEAD_METERS
        val floor = Vec3(viewer.x, table.floorYMeters + ABOVE_FLOOR_METERS, viewer.z)
        val start = floor + ahead * metersAhead + aside * ASIDE_METERS
        return FloorArrow(start, start + way * LENGTH_METERS)
    }
}
