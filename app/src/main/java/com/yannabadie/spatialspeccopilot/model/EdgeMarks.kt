package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/** A piece of the low wall that stands on the usable line, near the box. [strength] fades towards the ends of the wall. */
data class WallPiece(val from: SurfaceContourPoint, val to: SurfaceContourPoint, val strength: Float)

/**
 * What of a part would stand past the usable line, between two heights of the room: convex [outline]s side by side, and the [sides] of the part
 * itself along them. The cuts between two outlines are inside: nobody sees them.
 */
data class PastPiece(val outlines: List<List<SurfaceContourPoint>>, val sides: List<Pair<SurfaceContourPoint, SurfaceContourPoint>>, val bottom: Float, val top: Float)

/** An answer that is right, at a place that is not: everything that the table says about it. */
data class EdgeMark(
    /** « 6.5 cm »: past the usable edge. */
    val distance: String,
    val pieces: List<PastPiece>,
    /** The point that goes farthest past the line, on top of its part. */
    val tip: Vec3,
    val wall: List<WallPiece>,
    val wallTop: Float,
    /** The shortest way to slide the module back. */
    val way: WayBack?
)

object EdgeMarks {
    /** Along the usable line, on each side of the box. */
    private const val WALL_REACH = 0.23f
    private const val WALL_PIECES = 14
    private const val WALL_ABOVE = 0.02f
    private const val DASH = 0.04f
    const val MOST_DASHES = 64
    private const val ON_THE_SIDE = 0.0001f

    fun of(state: SpatialSpecState): EdgeMark? {
        if (!state.refusedHere) return null
        val proposal = state.pendingProposal ?: return null
        val case = proposal.caseSpec ?: return null
        val plan = proposal.roomPlan ?: return null
        val table = state.detectedSurface
        val frame = ModuleFrame.of(state)
        val parts = PartId.entries.map { id -> standing(EffectiveGeometry.boxFor(case, id, plan.requestedExplodeFraction, state.designVariant), frame) }
        val line = UsableTable.outline(table)
        val (farthest, part) = parts.flatMap { part -> part.outline.map { it to part } }.maxByOrNull { (corner, _) -> past(corner, table) } ?: return null
        return EdgeMark(
            distance = TableFitPlanner.pastTheUsableEdge(plan.overrunMeters, exactTenths = true).removeSuffix(" ${TableFitPlanner.PAST_THE_USABLE_EDGE}"),
            pieces = parts.mapNotNull { piecePast(it, table) },
            tip = Vec3(farthest.x, part.top, farthest.z),
            wall = wall(line, farthest),
            wallTop = part.top + WALL_ABOVE,
            way = UsableTable.wayBack(parts.flatMap { it.outline }, table)
        )
    }

    /** A part as it stands in the room: the outline that it covers, and its two heights. */
    private data class Standing(val outline: List<SurfaceContourPoint>, val bottom: Float, val top: Float)

    private fun piecePast(part: Standing, table: DetectedHorizontalSurface): PastPiece? {
        val outlines = UsableTable.outside(part.outline, table)
        if (outlines.isEmpty()) return null
        fun onOneSide(a: SurfaceContourPoint, b: SurfaceContourPoint) = part.outline.indices.any { i ->
            val from = part.outline[i]
            val to = part.outline[(i + 1) % part.outline.size]
            val length = hypot(to.x - from.x, to.z - from.z)
            listOf(a, b).all { abs((to.x - from.x) * (it.z - from.z) - (to.z - from.z) * (it.x - from.x)) <= ON_THE_SIDE * length }
        }
        val sides = outlines.flatMap { it.indices.map { i -> it[i] to it[(i + 1) % it.size] } }.filter { (a, b) -> onOneSide(a, b) }
        return PastPiece(outlines, sides, part.bottom, part.top)
    }

    private fun standing(box: PartBoxSpec, frame: ModuleFrame): Standing {
        val half = box.sizeMeters * 0.5f
        fun corner(x: Float, y: Float, z: Float) = frame.toRoom(box.centerMeters + Vec3(half.x * x, half.y * y, half.z * z))
        val outline = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (x, z) -> corner(x, 0f, z).let { SurfaceContourPoint(it.x, it.z) } }
        return Standing(outline, corner(0f, -1f, 0f).y, corner(0f, 1f, 0f).y)
    }

    private fun past(p: SurfaceContourPoint, table: DetectedHorizontalSurface): Float =
        TableFitPlanner.projectedOffsetOverflow(table, AT_ITS_CENTER, p.x - table.centerXMeters, p.z - table.centerZMeters)

    private val AT_ITS_CENTER = ProjectedFootprint(0f, 0f, 0f, 0f, listOf(0f to 0f))

    private fun wall(line: List<SurfaceContourPoint>, near: SurfaceContourPoint): List<WallPiece> {
        if (line.size < 3) return emptyList()
        val around = Around(line)
        val middle = around.nearest(near)
        val ends = List(WALL_PIECES + 1) { k -> around.at(middle + WALL_REACH * (2f * k / WALL_PIECES - 1f)) }
        return ends.zipWithNext().mapIndexed { k, (a, b) ->
            WallPiece(a, b, (1f - abs(2f * (k + 0.5f) / WALL_PIECES - 1f).pow(2.2f)).coerceIn(0f, 1f))
        }
    }

    /** The usable line of a table as dashes, each as long as the hole that follows it. Around a very large table they are longer, never more. */
    fun dashes(table: DetectedHorizontalSurface): List<Pair<SurfaceContourPoint, SurfaceContourPoint>> {
        val line = UsableTable.outline(table)
        if (line.size < 3) return emptyList()
        val around = Around(line)
        val count = (around.length / (2f * DASH)).toInt().coerceIn(3, MOST_DASHES)
        val step = around.length / count
        return List(count) { k -> around.at(k * step) to around.at((k + 0.5f) * step) }
    }

    /** The way around a closed line, measured from its first corner. */
    private class Around(private val line: List<SurfaceContourPoint>) {
        private val sides = line.indices.map { i -> line[i] to line[(i + 1) % line.size] }
        private val lengths = sides.map { (a, b) -> hypot(b.x - a.x, b.z - a.z) }
        val length = lengths.sum()

        fun at(distance: Float): SurfaceContourPoint {
            var left = ((distance % length) + length) % length
            for ((side, sideLength) in sides.zip(lengths)) {
                if (left <= sideLength && sideLength > 0f) return along(side, left / sideLength)
                left -= sideLength
            }
            return line.first()
        }

        fun nearest(p: SurfaceContourPoint): Float {
            var before = 0f
            var best = Float.MAX_VALUE to 0f
            for ((side, sideLength) in sides.zip(lengths)) {
                val (a, b) = side
                if (sideLength > 0f) {
                    val way = (((p.x - a.x) * (b.x - a.x) + (p.z - a.z) * (b.z - a.z)) / (sideLength * sideLength)).coerceIn(0f, 1f)
                    val q = along(side, way)
                    val distance = hypot(q.x - p.x, q.z - p.z)
                    if (distance < best.first) best = distance to before + way * sideLength
                }
                before += sideLength
            }
            return best.second
        }

        private fun along(side: Pair<SurfaceContourPoint, SurfaceContourPoint>, way: Float) =
            SurfaceContourPoint(side.first.x + (side.second.x - side.first.x) * way, side.first.z + (side.second.z - side.first.z) * way)
    }
}
