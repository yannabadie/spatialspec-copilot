package com.yannabadie.spatialspeccopilot.model

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** The shapes of the marks as triangles, three points after three points, in metres. The stage makes one mesh of each. */
object MarkShapes {
    /** « Slide the whole module this way »: a large arrow that lies on the table. It starts at the origin and points along x. */
    fun slideArrow(): List<Vec3> {
        val length = MainScreenLayout.ARROW_LENGTH
        val neck = length - 0.075f
        return onTheTable(listOf(0f to -0.030f, neck to -0.030f, neck to 0.030f, 0f to 0.030f)) + onTheTable(listOf(neck to -0.069f, length to 0f, neck to 0.069f))
    }

    /** « Pull »: a chevron that lies level and points along minus x, where the box comes out. Its tip is the origin. */
    fun chevron(width: Float = 0.009f): List<Vec3> = listOf(-1f, 1f).flatMap { side ->
        val across = width * 1.2f
        onTheTable(listOf(0f to 0f, 0.022f to side * 0.034f, 0.022f + across to side * 0.034f, across to 0f))
    }

    /** The head of an arrow: a small pyramid that ends at the origin and points along [way], an axis of the module. */
    fun arrowHead(way: Vec3, length: Float): List<Vec3> {
        val side = if (way.y == 0f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)
        val other = Vec3(way.y * side.z - way.z * side.y, way.z * side.x - way.x * side.z, way.x * side.y - way.y * side.x)
        val base = way * -length
        val corners = listOf(side + other, other - side, (side + other) * -1f, side - other).map { base + it * (length * 0.55f) }
        val tip = Vec3(0f, 0f, 0f)
        return corners.indices.flatMap { i -> listOf(tip, corners[i], corners[(i + 1) % 4]) } + fan(corners)
    }

    /** The piece of a part that would stand past the usable line: its top, and its own sides. */
    fun piece(piece: PastPiece): List<Vec3> =
        piece.outlines.flatMap { outline -> fan(outline.map { Vec3(it.x, piece.top, it.z) }) } + piece.sides.flatMap { (a, b) ->
            fan(listOf(Vec3(a.x, piece.bottom, a.z), Vec3(b.x, piece.bottom, b.z), Vec3(b.x, piece.top, b.z), Vec3(a.x, piece.top, a.z)))
        }

    /**
     * An open hand that takes hold, upright and turned to z, 6.7 cm high and centred on the origin. [grown] gives its dark outline, a little larger
     * and a little behind.
     */
    fun hand(grown: Boolean = false): List<Vec3> {
        val more = if (grown) 2.6f else 0f
        val z = if (grown) -0.0008f else 0f
        fun shape(points: List<Pair<Float, Float>>) = fan(points.map { (x, y) -> Vec3((x - 24f) * HAND_UNIT, (24f - y) * HAND_UNIT, z) })
        val fingers = listOf(17.0f to 13.5f, 22.8f to 9.5f, 28.6f to 10.5f, 34.2f to 15.0f).flatMap { (x, top) -> shape(capsule(x, top, x, 28f, 2.5f + more)) }
        val palm = List(28) { k -> (2 * PI * k / 28).toFloat() }.map { a -> 25.5f + (11.4f + more) * cos(a) to 32f + (10.4f + more) * sin(a) }
        val heel = listOf(14.6f - more to 24f, 36.6f + more to 24f, 36.6f + more to 33f, 14.6f - more to 33f)
        return fingers + shape(capsule(9.5f, 23.5f, 18.5f, 34.5f, 2.7f + more)) + shape(palm) + shape(heel)
    }

    private const val HAND_UNIT = 0.0014f

    /** A thick line with round ends. */
    private fun capsule(ax: Float, ay: Float, bx: Float, by: Float, radius: Float): List<Pair<Float, Float>> {
        val way = atan2(by - ay, bx - ax)
        fun half(x: Float, y: Float, from: Double) = List(9) { k -> (way + from + PI * k / 8).toFloat() }.map { a -> x + radius * cos(a) to y + radius * sin(a) }
        return half(ax, ay, PI / 2) + half(bx, by, -PI / 2)
    }

    private fun onTheTable(outline: List<Pair<Float, Float>>): List<Vec3> = fan(outline.map { (x, z) -> Vec3(x, 0f, z) })

    /** A convex outline as triangles around its first corner. */
    private fun fan(outline: List<Vec3>): List<Vec3> = (1 until outline.size - 1).flatMap { i -> listOf(outline[0], outline[i], outline[i + 1]) }
}
