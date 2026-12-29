package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.EdgeMarks
import com.yannabadie.spatialspeccopilot.model.MainScreenLayout
import com.yannabadie.spatialspeccopilot.model.MarkShapes
import com.yannabadie.spatialspeccopilot.model.ModuleFrame
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.UsableTable
import com.yannabadie.spatialspeccopilot.model.Vec3
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The headset refuses a mesh without points or with a corner left alone, and draws a triangle without surface as nothing. */
class MarkShapesTest {
    private fun area(a: Vec3, b: Vec3, c: Vec3): Float {
        val u = b - a
        val v = c - a
        val n = Vec3(u.y * v.z - u.z * v.y, u.z * v.x - u.x * v.z, u.x * v.y - u.y * v.x)
        return sqrt(n.x * n.x + n.y * n.y + n.z * n.z) / 2f
    }

    private fun List<Vec3>.areas() = chunked(3).map { (a, b, c) -> area(a, b, c) }

    private val refused = G4Fixtures.livingSeated().let { SpatialSpecReducer.reduce(it, SpatialAction.TranslateOnSurface(-1f, 0f, drag = 1)) }.let { SpatialSpecReducer.reduce(it, AiTestFixtures.kept("ASK-1").replay(it)!!) }

    @Test
    fun everyShapeIsMadeOfRealTriangles() {
        val axes = listOf(Vec3(1f, 0f, 0f), Vec3(-1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f))
        val shapes = mapOf("arrow" to MarkShapes.slideArrow(), "chevron" to MarkShapes.chevron(), "hand" to MarkShapes.hand(), "outline of the hand" to MarkShapes.hand(grown = true)) +
            axes.associate { "head along $it" to MarkShapes.arrowHead(it, 0.016f) } + EdgeMarks.of(refused)!!.pieces.withIndex().associate { "piece ${it.index}" to MarkShapes.piece(it.value) }
        for ((name, triangles) in shapes) {
            assertTrue(name, triangles.isNotEmpty() && triangles.size % 3 == 0)
            for (area in triangles.areas()) if (!name.startsWith("piece")) assertTrue("$name: a triangle of $area m2", area > 1e-8f)
            assertTrue(name, triangles.all { it.x.isFinite() && it.y.isFinite() && it.z.isFinite() })
        }
    }

    @Test
    fun theArrowsPointWhereTheySay() {
        val slide = MarkShapes.slideArrow()
        assertEquals("the tip", MainScreenLayout.ARROW_LENGTH, slide.maxOf { it.x }, 0f)
        assertEquals("the tip is one point, in the middle", 0f, slide.filter { it.x == slide.maxOf { p -> p.x } }.maxOf { abs(it.z) }, 0f)
        assertTrue("flat on the table", slide.all { it.y == 0f })
        assertEquals("the chevron opens behind its tip", 0f, MarkShapes.chevron().minOf { it.x }, 0f)
        for (way in listOf(Vec3(1f, 0f, 0f), Vec3(-1f, 0f, 0f), Vec3(0f, 1f, 0f))) for (p in MarkShapes.arrowHead(way, 0.016f)) {
            assertTrue("behind the tip", p.x * way.x + p.y * way.y + p.z * way.z in -0.0161f..0f)
        }
    }

    /** The red volume has the surface of the piece on its top, worked out from the box and the line. */
    @Test
    fun theRedPieceIsAsLargeAsWhatGoesPast() {
        val piece = EdgeMarks.of(refused)!!.pieces.single()
        val triangles = MarkShapes.piece(piece)
        val top = triangles.chunked(3).filter { t -> t.all { it.y == piece.top } }.sumOf { (a, b, c) -> area(a, b, c).toDouble() }
        // Counted another way: a grid of points on the box, one square millimetre each.
        val table = refused.detectedSurface
        val line = UsableTable.outline(table)
        fun usable(x: Float, z: Float) = line.indices.map { i -> line[i].let { a -> line[(i + 1) % line.size].let { b -> (b.x - a.x) * (z - a.z) - (b.z - a.z) * (x - a.x) } } }.let { s -> s.all { it >= 0f } || s.all { it <= 0f } }
        val frame = ModuleFrame.of(refused)
        val bay = refused.pendingProposal!!.caseSpec!!.part(PartId.AVIONICS_BAY)
        var past = 0
        for (i in 0 until 141) for (j in 0 until 113) {
            val p = frame.toRoom(bay.centerMeters + Vec3((i + 0.5f) / 1000f - 0.0705f, 0f, (j + 0.5f) / 1000f - 0.0565f))
            if (!usable(p.x, p.z)) past++
        }
        assertEquals("square centimetres", past / 100.0, top * 10000, 0.6)
        assertTrue("$past mm2, of the 15 933 of the box", past in 4000..6000)
    }

    @Test
    fun theHandIsUprightAndInsideItsOutline() {
        val hand = MarkShapes.hand()
        val outline = MarkShapes.hand(grown = true)
        assertTrue("4 to 7 cm", hand.maxOf { it.y } - hand.minOf { it.y } in 0.04f..0.07f)
        assertTrue(outline.maxOf { it.y } > hand.maxOf { it.y } && outline.minOf { it.x } < hand.minOf { it.x })
        assertTrue("behind it", outline.all { it.z < 0f } && hand.all { it.z == 0f })
        assertTrue("the fingers are up", hand.filter { it.y > 0.012f }.map { it.x }.let { x -> x.max() - x.min() } < 0.032f)
    }
}
