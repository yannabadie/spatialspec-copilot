package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** A direction on the table, of length 1, and how far to go that way, in metres. */
data class WayBack(val x: Float, val z: Float, val meters: Float)

/**
 * The part of a table where the module may stand: [TableFitPlanner.EDGE_PADDING_METERS] inside the edge, all around. What is drawn on the table
 * comes from here: the line, the piece that goes past it and the way back. They follow the rule of [TableFitPlanner], which refuses.
 */
object UsableTable {
    /** One limit of the usable part: a point is inside when `x * nx + z * nz >= from`. */
    private data class Limit(val nx: Float, val nz: Float, val from: Float) {
        fun missing(p: SurfaceContourPoint): Float = from - (p.x * nx + p.z * nz)
    }

    private fun limits(table: DetectedHorizontalSurface): List<Limit> {
        val padding = TableFitPlanner.EDGE_PADDING_METERS
        val halfWidth = max(0.05f, table.widthMeters - 2f * padding) * 0.5f
        val halfDepth = max(0.05f, table.depthMeters - 2f * padding) * 0.5f
        val box = listOf(
            Limit(1f, 0f, table.centerXMeters - halfWidth), Limit(-1f, 0f, -table.centerXMeters - halfWidth),
            Limit(0f, 1f, table.centerZMeters - halfDepth), Limit(0f, -1f, -table.centerZMeters - halfDepth)
        )
        val edge = table.contourXZ
        val turned = doubleArea(edge)
        if (abs(turned) < 1e-7f) return box
        val side = if (turned > 0f) 1f else -1f
        return box + edge.indices.mapNotNull { index ->
            val a = edge[index]
            val b = edge[(index + 1) % edge.size]
            val length = hypot(b.x - a.x, b.z - a.z)
            if (length < 1e-5f) return@mapNotNull null
            val nx = -(b.z - a.z) * side / length
            val nz = (b.x - a.x) * side / length
            Limit(nx, nz, a.x * nx + a.z * nz + padding)
        }
    }

    /** The line around the usable part, in the room, corner after corner. Empty when nothing of a very small table is usable. */
    fun outline(table: DetectedHorizontalSurface): List<SurfaceContourPoint> {
        val wide = table.widthMeters + 1f
        val deep = table.depthMeters + 1f
        val all = listOf(-wide to -deep, wide to -deep, wide to deep, -wide to deep)
            .map { (x, z) -> SurfaceContourPoint(table.centerXMeters + x, table.centerZMeters + z) }
        return limits(table).fold(all) { left, limit -> split(left, limit).first }
    }

    /** What of [shape], a convex outline, is past the usable edge: convex pieces, side by side. */
    fun outside(shape: List<SurfaceContourPoint>, table: DetectedHorizontalSurface): List<List<SurfaceContourPoint>> {
        var left = shape
        val pieces = mutableListOf<List<SurfaceContourPoint>>()
        for (limit in limits(table)) {
            val (kept, cut) = split(left, limit)
            if (cut.size >= 3) pieces += cut
            left = kept
        }
        return pieces
    }

    /** The shortest slide that brings all the [points] back on the usable part. Null when they are there already, and when no place of this table holds them. */
    fun wayBack(points: List<SurfaceContourPoint>, table: DetectedHorizontalSurface): WayBack? {
        val needs = limits(table).map { limit -> limit to points.maxOf(limit::missing) }
        val broken = needs.filter { it.second > 0f }
        if (broken.isEmpty()) return null
        fun enough(x: Float, z: Float) = needs.all { (limit, need) -> x * limit.nx + z * limit.nz >= need - 1e-5f }
        // The shortest way goes straight from one limit, or to the corner where two of them meet.
        val straight = broken.map { (limit, need) -> limit.nx * need to limit.nz * need }
        val corners = needs.indices.flatMap { i ->
            (i + 1 until needs.size).map { j ->
                val (a, needA) = needs[i]
                val (b, needB) = needs[j]
                val turn = a.nx * b.nz - a.nz * b.nx
                (needA * b.nz - needB * a.nz) / turn to (a.nx * needB - b.nx * needA) / turn   // two sides that never meet give no number, and `enough` drops them
            }
        }
        val (x, z) = (straight + corners).filter { (x, z) -> enough(x, z) }.minByOrNull { (x, z) -> x * x + z * z } ?: return null
        val length = hypot(x, z)
        return WayBack(x / length, z / length, length)
    }

    /** What of a convex [shape] is inside the [limit], then what is outside. */
    private fun split(shape: List<SurfaceContourPoint>, limit: Limit): Pair<List<SurfaceContourPoint>, List<SurfaceContourPoint>> {
        val kept = mutableListOf<SurfaceContourPoint>()
        val cut = mutableListOf<SurfaceContourPoint>()
        for (index in shape.indices) {
            val a = shape[index]
            val b = shape[(index + 1) % shape.size]
            val missingA = limit.missing(a)
            val missingB = limit.missing(b)
            if (missingA <= 0f) kept += a
            if (missingA >= 0f) cut += a
            if ((missingA < 0f && missingB > 0f) || (missingA > 0f && missingB < 0f)) {
                val way = missingA / (missingA - missingB)
                val crossing = SurfaceContourPoint(a.x + (b.x - a.x) * way, a.z + (b.z - a.z) * way)
                kept += crossing
                cut += crossing
            }
        }
        return kept to cut
    }

    private fun doubleArea(shape: List<SurfaceContourPoint>): Float =
        shape.indices.sumOf { i -> shape[i].let { a -> shape[(i + 1) % shape.size].let { b -> (a.x.toDouble() * b.z - b.x.toDouble() * a.z) } } }.toFloat()
}
