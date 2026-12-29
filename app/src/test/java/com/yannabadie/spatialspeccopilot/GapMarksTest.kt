package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.GapMark
import com.yannabadie.spatialspeccopilot.model.GapMarks
import com.yannabadie.spatialspeccopilot.model.MarkBlock
import com.yannabadie.spatialspeccopilot.model.MarkTone
import com.yannabadie.spatialspeccopilot.model.ModuleFrame
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is wrong is read on the module itself. The lengths below are worked out by hand from the sizes of the parts, not with the code. */
class GapMarksTest {
    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private fun SpatialSpecState.pulled(xMm: Float, yMm: Float) = then(SpatialAction.ManuallyMoveAvionics(xMm / 1000f, yMm / 1000f, SpatialInputModality.GAZE_PINCH, drag = 1))
    private val seated = G4Fixtures.livingSeated()
    private fun marks(state: SpatialSpecState): Pair<GapMark, GapMark> = GapMarks.of(state).let { (cable, lidar) -> cable to lidar }
    private fun GapMark.blocks(tone: MarkTone) = blocks.filter { it.tone == tone }
    private fun MarkBlock.low() = center - size * 0.5f
    private fun MarkBlock.high() = center + size * 0.5f
    private fun mm(what: String, expected: Float, metres: Float) = assertEquals(what, expected, metres * 1000f, 0.06f)

    /** The box ends 19.5 mm from the column and must leave 30: 10.5 mm of it stand in the way. Its top is 5 mm under the LiDAR and must be 25: 20 mm. */
    @Test
    fun theSliceOfTheBoxThatStandsInTheWayIsAsThickAsWhatIsMissing() {
        for (state in listOf(SpatialSpecState(), seated)) {
            val (cable, lidar) = marks(state)
            assertFalse(cable.right || lidar.right)
            val beside = cable.blocks(MarkTone.WRONG_GLASS).single()
            mm("30 mm from the column", -100f, beside.low().x)
            mm("to the side of the box, a hair outside", -89.5f + 1.5f, beside.high().x)
            val above = lidar.blocks(MarkTone.WRONG_GLASS).single()
            mm("25 mm under the LiDAR", 50f, above.low().y)
            mm("to the top of the box", 70f + 1.5f, above.high().y)
            mm("over the whole width of the box", 141f + 3f, above.size.x)
            mm("the two slices do not cover each other", above.low().y * 1000f, beside.high().y)
        }
    }

    @Test
    fun theDimensionOfTheCableGoesFromTheBoxToTheColumnAndTheRoomItNeedsStandsUnderIt() {
        val (cable, _) = marks(seated)
        val has = cable.blocks(MarkTone.WRONG).single()
        mm("from the side of the box", -89.5f, has.low().x)
        mm("to the side of the column", -70f, has.high().x)
        val needs = cable.blocks(MarkTone.NEEDED).maxBy { it.size.x }
        mm("30 mm", 30f, needs.size.x)
        mm("from the column too", -70f, needs.high().x)
        assertTrue("under it", needs.high().y < has.low().y)
        assertTrue("in front of the box", has.low().z >= 0.0765f)
        assertEquals("one arrow on each side, towards each other", listOf(-1f, 1f), cable.arrows.filter { it.tone == MarkTone.WRONG }.map { it.way.x }.sorted())
        for (arrow in cable.arrows) mm("its tip on the side it shows", if (arrow.way.x > 0) -89.5f else -70f, arrow.tip.x)
    }

    @Test
    fun theLabelsNameTheTwoPartsAndWhatIsNeeded() {
        val (cable, lidar) = marks(seated)
        assertEquals("19.5 mm", cable.label.number)
        assertEquals(listOf("box to column", "the cable needs 30"), cable.label.lines)
        assertEquals("5.0 mm", lidar.label.number)
        assertEquals(listOf("box to LiDAR", "needs 25"), lidar.label.lines)
    }

    /** The hand pulls the box: the marks follow it at each step, and turn green one after the other. */
    @Test
    fun theMarksFollowTheHand() {
        val halfWay = marks(seated.pulled(-6f, -10f))
        assertEquals("25.5 mm", halfWay.first.label.number)
        mm("4.5 mm left in the way", 4.5f + 1.5f, halfWay.first.blocks(MarkTone.WRONG_GLASS).single().size.x)
        mm("10 mm left under the LiDAR", 10f + 1.5f, halfWay.second.blocks(MarkTone.WRONG_GLASS).single().size.y)
        val (cable, lidar) = marks(seated.pulled(-12f, -10f))
        assertTrue("the cable has its room", cable.right)
        assertFalse(lidar.right)
        assertEquals("✓ 31.5 mm", cable.label.number)
        assertEquals("nothing red is left on it", emptyList<MarkBlock>(), cable.blocks.filter { it.tone in setOf(MarkTone.WRONG, MarkTone.WRONG_GLASS, MarkTone.WRONG_EDGE) })
        mm("the green dimension", 31.5f, cable.blocks(MarkTone.RIGHT).single().size.x)
        mm("the other slice then goes over the whole box", 141f + 3f, lidar.blocks(MarkTone.WRONG_GLASS).single().size.x)
        val both = marks(seated.pulled(-12f, -21f))
        assertTrue(both.first.right && both.second.right)
        mm("the green dimension under the LiDAR", 26f, both.second.blocks(MarkTone.RIGHT).single().size.y)
        for (mark in both.toList()) mark.label.let { assertTrue(it.number, it.right && it.number.startsWith("✓ ")) }
    }

    /** Pushed into the column, the box leaves no gap: no dimension backwards, and no negative length to read. */
    @Test
    fun aBoxPushedTooFarLeavesNoGap() {
        val (cable, lidar) = marks(seated.pulled(60f, 40f))
        for (mark in listOf(cable, lidar)) {
            assertFalse(mark.right)
            assertEquals("No gap", mark.label.number)
            assertEquals(emptyList<MarkBlock>(), mark.blocks(MarkTone.WRONG))
            for (block in mark.blocks) assertTrue("$block", block.size.x > 0f && block.size.y > 0f && block.size.z > 0f)
        }
        val box = marks(seated.pulled(90f, 0f)).first.blocks(MarkTone.WRONG_GLASS).single()
        assertTrue("never larger than the box", box.size.x <= 0.141f + 0.0031f)
    }

    /** A module opened, cut or reduced to two parts does not stand as it was measured. */
    @Test
    fun onlyTheWholeModuleCarriesMarks() {
        val others = listOf(SpatialAction.SetExplodeFactor(0.3f), SpatialAction.SetSectionCut(true), SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY, PartId.LIDAR_DOME)))
        for (action in others) assertEquals(action.toDslString(), emptyList<GapMark>(), GapMarks.of(seated.then(action)))
        assertEquals("turned, scaled: still whole", 2, GapMarks.of(seated.then(SpatialAction.SetTurntableYaw(120f)).then(SpatialAction.SetAssemblyScale(0.8f))).size)
    }

    /** An answer that is right here shows its own gaps. Refused by the place, the table says it, and the gaps wait. */
    @Test
    fun anOpenAnswerShowsTheGapsItWouldGive() {
        val (cable, lidar) = marks(seated.then(AiTestFixtures.recorded("REC-1").replay(seated)!!))
        assertEquals("✓ 45.0 mm", cable.label.number)
        assertEquals("✓ 30.0 mm", lidar.label.number)
        assertEquals("short: the card says the rest", listOf("box to column"), cable.label.lines)
        mm("from the new side of the box", -115f, cable.blocks(MarkTone.RIGHT).single().low().x)
        val edge = seated.then(SpatialAction.TranslateOnSurface(-1f, 0f, drag = 1))
        assertEquals(emptyList<GapMark>(), GapMarks.of(edge.then(AiTestFixtures.recorded("REC-1").replay(edge)!!)))
    }

    /** « At least 110 mm » above the box: the design stops at 83.0. The gap that was asked for stays red, whatever its rule needs. */
    @Test
    fun whatWasAskedForCountsBeforeTheRule() {
        val (cable, lidar) = marks(seated.then(AiTestFixtures.recorded("REC-3").replay(seated)!!))
        assertFalse(lidar.right)
        assertEquals("83.0 mm", lidar.label.number)
        assertEquals(listOf("box to LiDAR", "110 wanted"), lidar.label.lines)
        mm("a red dimension of 83 mm", 83f, lidar.blocks(MarkTone.WRONG).single().size.y)
        assertEquals("nothing stands in the way: the box is as low as it goes", emptyList<MarkBlock>(), lidar.blocks(MarkTone.WRONG_GLASS))
        assertTrue(cable.label.number, cable.right || cable.label.number == "19.5 mm")
    }

    /**
     * Read on a capture of the start, module at (-0.02, 1.43, -1.40), turned by 18 degrees and tilted by 10: the column leans to the right as it
     * goes down. The top of the dome is seen 25 pixels to the left of the foot; written the other way round, the two turns kept it upright.
     */
    @Test
    fun theModuleTiltsBeforeItTurns() {
        val frame = ModuleFrame(Vec3(-0.02f, 1.43f, -1.40f), yawDeg = -18f, pitchDeg = 10f, scale = 1f)
        val top = frame.toRoom(Vec3(0f, 0.2f, 0f))
        val foot = frame.toRoom(Vec3(0f, -0.185f, 0f))
        fun pixel(p: Vec3) = 1080f + 1287.1f * (p.x + 0.032f) / (-0.256f - p.z)
        assertEquals("pixels between the dome and the foot", 23f, pixel(foot) - pixel(top), 3f)
        val upright = ModuleFrame(Vec3(1f, 0.7f, -1f), yawDeg = -18f, pitchDeg = 0f, scale = 0.5f)
        val right = upright.toRoom(Vec3(0.2f, 0f, 0f))
        assertEquals("half size, 18 degrees: 95 mm to the right", 1.0951f, right.x, 0.0001f)
        assertEquals("and 31 mm towards the person", -1f + 0.0309f, right.z, 0.0001f)
        assertEquals("upright, its height does not change", 0.7f, right.y, 0f)
        assertTrue(abs(top.y - 1.43f) > 0.19f)
    }
}
