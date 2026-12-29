package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.EdgeMark
import com.yannabadie.spatialspeccopilot.model.EdgeMarks
import com.yannabadie.spatialspeccopilot.model.ProjectedFootprint
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The table says no: the line it keeps, the piece of the box that goes past it, and the way to slide the module back. */
class EdgeMarksTest {
    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private fun SpatialSpecState.slid(x: Float, z: Float, drag: Int = 1) = then(SpatialAction.TranslateOnSurface(x, z, drag = drag))
    private val living = G4Fixtures.livingSeated()
    private fun answered(place: SpatialSpecState) = place.then(AiTestFixtures.recorded("REC-1").replay(place)!!)
    private val leftEdge = living.slid(-1f, 0f)
    private val refused = answered(leftEdge)
    private val mark: EdgeMark get() = EdgeMarks.of(refused)!!

    private fun past(state: SpatialSpecState, p: SurfaceContourPoint): Float {
        val table = state.detectedSurface
        return TableFitPlanner.projectedOffsetOverflow(table, ProjectedFootprint(0f, 0f, 0f, 0f, listOf(0f to 0f)), p.x - table.centerXMeters, p.z - table.centerZMeters)
    }

    @Test
    fun onlyAPlaceThatIsRefusedHasThem() {
        assertNotNull(EdgeMarks.of(refused))
        assertNull("no answer", EdgeMarks.of(leftEdge))
        assertNull("right here", EdgeMarks.of(answered(living)))
        assertNull("refused by the part", EdgeMarks.of(living.then(AiTestFixtures.recorded("REC-3").replay(living)!!)))
    }

    /** One number for the plate, the sign, the card and the export: the one that the table was refused with. */
    @Test
    fun theNumberIsTheOneOfTheRefusal() {
        val plan = refused.pendingProposal!!.roomPlan!!
        assertEquals(plan.summaryLine, "${mark.distance} ${TableFitPlanner.PAST_THE_USABLE_EDGE}")
        // The farthest point of the drawing is that far past the line, to the tenth that is written.
        val tip = SurfaceContourPoint(mark.tip.x, mark.tip.z)
        assertEquals(plan.overrunMeters, past(refused, tip), 0.0002f)
        assertTrue(mark.distance, mark.distance.matches(Regex("""\d\.\d cm""")))
    }

    /** Slid as far as the arrow says, along it, the module stands right. A centimetre less, it does not. From every place that refuses the answer. */
    @Test
    fun theArrowLeadsToAPlaceThatFits() {
        var refusals = 0
        for (x in -6..6) for (z in -4..4) {
            val state = answered(living.then(SpatialAction.SetSurfaceOffset(0f, 0f)).slid(x * 0.1f, z * 0.1f))
            if (!state.refusedHere) continue
            val where = "from (${state.surfaceOffsetXMeters}, ${state.surfaceOffsetZMeters})"
            val way = EdgeMarks.of(state)!!.way!!
            fun after(meters: Float) = state.slid(way.x * meters, way.z * meters, drag = 3)
            assertTrue("$where: enough", !after(way.meters + 0.001f).refusedHere)
            if (way.meters > 0.012f) assertTrue("$where: not a centimetre too much", after(way.meters - 0.01f).refusedHere)
            refusals++
        }
        assertTrue("$refusals places", refusals > 15)
    }

    /** What is red is past the line, as high as the box; the rest of the box is not red. */
    @Test
    fun theRedPieceStandsWhereTheBoxWouldGo() {
        assertTrue(mark.pieces.isNotEmpty())
        for (corner in mark.pieces.flatMap { it.outlines }.flatten()) assertTrue("past the line or on it", past(refused, corner) >= -0.0002f)
        val tableTop = refused.detectedSurface.elevationYMeters
        val box = mark.pieces.single()
        // The foot of the module is 190 mm under its middle. The box goes from -50 to 70 mm, 25 mm lower with this answer.
        assertEquals("bottom of the box", tableTop + 0.190f - 0.050f - 0.025f, box.bottom, 0.0006f)
        assertEquals("top of the box", tableTop + 0.190f + 0.070f - 0.025f, box.top, 0.0006f)
        assertEquals("the tip is on its top", box.top, mark.tip.y, 0.0001f)
        assertTrue("the wall stands a little higher", mark.wallTop > box.top && mark.wallTop < box.top + 0.04f)
        // Its sides are those of the box: two of them, square to each other, from the tip back to the line. The cuts inside are left out.
        val tip = SurfaceContourPoint(mark.tip.x, mark.tip.z)
        fun way(side: Pair<SurfaceContourPoint, SurfaceContourPoint>) = side.let { (a, b) -> hypot(b.x - a.x, b.z - a.z).let { l -> (b.x - a.x) / l to (b.z - a.z) / l } }
        val ways = box.sides.filter { (a, b) -> hypot(b.x - a.x, b.z - a.z) > 0.0005f }.map(::way)
        for ((x, z) in ways) assertTrue("along the box or across it", ways.first().let { (x0, z0) -> abs(x * x0 + z * z0) }.let { it > 0.999f || it < 0.001f })
        assertTrue("both sides meet at the tip", box.sides.count { (a, b) -> listOf(a, b).any { hypot(it.x - tip.x, it.z - tip.z) < 0.0005f } } >= 2)
        assertTrue("${box.sides.size} sides for ${box.outlines.size} outlines", box.sides.size < box.outlines.sumOf { it.size })
    }

    /** The low wall follows the usable line near the box, 23 cm on each side at most, and fades at its two ends. */
    @Test
    fun theWallStandsOnTheLineNearTheBox() {
        val wall = mark.wall
        assertTrue("${wall.size} pieces", wall.size in 8..24)
        for (piece in wall) {
            for (end in listOf(piece.from, piece.to)) {
                assertEquals("on the line", 0f, past(refused, end), 0.0015f)
                assertTrue("near the box", hypot(end.x - mark.tip.x, end.z - mark.tip.z) < 0.33f)
            }
            assertTrue(piece.strength in 0f..1f)
        }
        for ((a, b) in wall.zipWithNext()) assertEquals("without a hole", 0f, hypot(a.to.x - b.from.x, a.to.z - b.from.z), 0.0001f)
        val length = wall.sumOf { hypot(it.to.x - it.from.x, it.to.z - it.from.z).toDouble() }
        assertEquals("46 cm along the edge", 0.46, length, 0.01)
        val nearest = wall.minBy { hypot((it.from.x + it.to.x) / 2 - mark.tip.x, (it.from.z + it.to.z) / 2 - mark.tip.z) }
        assertTrue("strongest where the box goes past", nearest.strength > 0.8f)
        assertTrue("almost nothing at the ends", wall.first().strength < 0.35f && wall.last().strength < 0.35f)
    }

    /** The dashes of the usable line: as long as the holes between them, all around the table. */
    @Test
    fun theUsableLineIsDashed() {
        val dashes = EdgeMarks.dashes(refused.detectedSurface)
        assertTrue("${dashes.size} dashes", dashes.size in 30..60)
        for ((a, b) in dashes) {
            for (end in listOf(a, b)) assertEquals(0f, past(refused, end), 0.0015f)
            val length = hypot(b.x - a.x, b.z - a.z)
            assertTrue("$length m", length in 0.02f..0.045f)
        }
        for ((dash, next) in dashes.zip(dashes.drop(1) + dashes.first())) {
            val hole = hypot(next.first.x - dash.second.x, next.first.z - dash.second.z)
            assertTrue("a hole of $hole m, up to the first dash again", hole in 0.02f..0.045f)
        }
        val drawn = dashes.sumOf { (a, b) -> hypot(b.x - a.x, b.z - a.z).toDouble() }
        val around = com.yannabadie.spatialspeccopilot.model.UsableTable.outline(refused.detectedSurface).let { l -> l.indices.sumOf { i -> val a = l[i]; val b = l[(i + 1) % l.size]; hypot(b.x - a.x, b.z - a.z).toDouble() } }
        assertEquals("half of the way", 0.5, drawn / around, 0.05)
    }

    /** An opened view goes past the edge with other parts than the box: all of them are red. */
    @Test
    fun everyPartThatGoesPastIsRed() {
        val case = AiTestFixtures.caseIds.map { AiTestFixtures.case(it, view = AiView.EXPLODE) }.first { AiTestFixtures.verified(it).refusals.isEmpty() }
        val opened = leftEdge.then(AiProposalBuilder.build(leftEdge, case.exchange, case.request, AiTestFixtures.verified(case)))
        assertTrue("refused at this place", opened.refusedHere)
        val mark = EdgeMarks.of(opened)!!
        val worst = mark.pieces.flatMap { it.outlines }.flatten().maxOf { past(opened, it) }
        assertEquals("the farthest one gives the number", opened.pendingProposal!!.roomPlan!!.overrunMeters, worst, 0.0003f)
        assertTrue(abs(past(opened, SurfaceContourPoint(mark.tip.x, mark.tip.z)) - worst) < 0.0003f)
    }
}
