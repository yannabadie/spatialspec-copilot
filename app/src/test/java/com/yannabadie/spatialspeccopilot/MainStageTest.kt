package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.LABEL_NUMBER_SP
import com.yannabadie.spatialspeccopilot.content.LABEL_TEXT_SP
import com.yannabadie.spatialspeccopilot.content.MAIN_MARK_BLOCKS
import com.yannabadie.spatialspeccopilot.content.MainInputs
import com.yannabadie.spatialspeccopilot.content.MainPage
import com.yannabadie.spatialspeccopilot.content.MainPath
import com.yannabadie.spatialspeccopilot.content.MainScreen
import com.yannabadie.spatialspeccopilot.content.MainStage
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.model.EdgeMarks
import com.yannabadie.spatialspeccopilot.model.HeadPose
import com.yannabadie.spatialspeccopilot.model.MainPanel
import com.yannabadie.spatialspeccopilot.model.MainScreenLayout
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.model.Vec3
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the stage draws is what the rules say: nothing without a place, no label without its point, no mark left out for want of a block. */
class MainStageTest {
    private fun SpatialSpecState.then(vararg actions: SpatialAction) = actions.fold(this) { state, action -> SpatialSpecReducer.reduce(state, action) }
    private val living = G4Fixtures.livingSeated()
    private val edge = living.then(SpatialAction.TranslateOnSurface(-1f, 0f, drag = 1))
    private val states = buildList {
        for (start in listOf(SpatialSpecState(), living, edge, G4Fixtures.bedroomSeated())) {
            add(start)
            for (x in listOf(-90, -14, 20, 90)) for (y in listOf(-70, -22, 0, 100)) add(start.then(SpatialAction.ManuallyMoveAvionics(x / 1000f, y / 1000f, drag = 1)))
            for (kept in AiTestFixtures.keptAnswers + AiTestFixtures.recorded("REC-1") + AiTestFixtures.recorded("REC-3")) {
                add(start.then(kept.replay(start)!!))
                add(start.then(kept.replay(start)!!, SpatialAction.ConfirmCopilotProposal))
            }
            add(start.then(SpatialAction.SetExplodeFactor(0.3f)))
            add(start.then(SpatialAction.SetSectionCut(true)))
        }
    }
    private val inputs = states.flatMap { state ->
        listOf(
            MainInputs(state, liveAvailable = true), MainInputs(state, path = MainPath(page = MainPage.RECORDED)),
            MainInputs(state, AiSession(phase = AiPhase.WAITING), MainPath(page = MainPage.LIVE), liveAvailable = true), MainInputs(state, AiSession(phase = AiPhase.ASKING_CONSENT), liveAvailable = true)
        )
    }

    @Test
    fun everyPanelThatIsShownHasItsPlaceAndEveryLabelItsPoint() {
        val head = HeadPose(Vec3(0f, 1.65f, -0.256f), Vec3(0f, -0.7f, -0.7f))
        var refused = 0
        for (on in inputs) {
            val stage = MainStage.of(on)
            val name = "${MainScreen.step(on)}, ${on.state.recentActions.first()}"
            val eye = head.takeIf { on.onTable }
            val places = MainScreenLayout.places(stage.scene, eye, MainScreenLayout.spot(stage.scene, eye, null))
            assertEquals(name, stage.shown, places.keys)
            assertEquals(name, stage.shown.filter { it in setOf(MainPanel.CABLE_LABEL, MainPanel.LIDAR_LABEL, MainPanel.EDGE_LABEL) }.toSet(), stage.points.keys)
            assertEquals("$name: the sign is written when it is shown", MainPanel.SIGN in stage.shown, stage.sign.primary.isNotEmpty())
            if (stage.scene.edge != null) refused++
        }
        assertTrue("$refused refused by the place", refused > 8)
    }

    /**
     * Every panel is made when the app opens, shown or not. On the very first screen an assistive tool read « Look down at your table », which nobody
     * could see: that panel alone was drawn without a word on when. It keeps its size, to be there at once, and says nothing until then.
     */
    @Test
    fun aPanelThatIsNotShownHasNothingToRead() {
        fun source(name: String) = listOf("src/main/java", "app/src/main/java").map { File("$it/com/yannabadie/spatialspeccopilot/content/$name.kt") }.first { it.isFile }.readText()
        val panels = source("HomeStage").substringAfter("attachments = {").substringBefore("initial = {").split(Regex("""\n\s+(?=(?:pressable|Attachment)Panel\()""")).drop(1)
        assertTrue("${panels.size} panels", panels.size >= 13)
        for (panel in panels) assertTrue("shown or not? $panel", Regex("""shown = !?\w+|\?: NothingHere\(\)|else NothingHere\(\)|mainStage\?\.sign""").containsMatchIn(panel))
        assertTrue("LookDownGuidePanel(shown = lookDownGuideVisible)" in panels.single { "ATTACHMENT_LOOK_DOWN_GUIDE" in it })
        val guide = source("SpatialPanels").substringAfter("fun LookDownGuidePanel(").substringBefore("\n}\n")
        assertTrue(guide, "if (shown) Modifier else Modifier.clearAndSetSemantics { }" in guide)
        assertEquals("the sign has no words of its own while it is not shown", "" to null, MainScreen.sign(MainInputs(SpatialSpecState())).let { it.primary to it.secondary })
    }

    /** Drawn on a computer with the panels of the app, « ✓ 100.0 mm » lost its « mm »: a label has one line for its number, and must hold the longest. */
    @Test
    fun everyLabelHoldsItsNumberAndItsWords() {
        for (on in inputs) {
            val stage = MainStage.of(on)
            val labels = listOf(MainPanel.CABLE_LABEL, MainPanel.LIDAR_LABEL).zip(stage.labels).map { (panel, label) -> Triple(panel, label.number, label.lines) } +
                listOfNotNull(stage.scene.edge?.let { Triple(MainPanel.EDGE_LABEL, it.distance, listOf(TableFitPlanner.PAST_THE_USABLE_EDGE)) })
            for ((panel, number, lines) in labels) {
                val room = panel.widthDp - 24f
                assertTrue("$panel: $number", number.length * LABEL_NUMBER_SP * 0.6f <= room)
                for (line in lines) assertTrue("$panel: $line", line.length * LABEL_TEXT_SP * 0.55f <= room)
            }
        }
    }

    /** The blocks are made once, when the app opens. */
    @Test
    fun thereAreEnoughBlocksForEveryMark() {
        val most = inputs.flatMap { on -> MainStage.of(on).gaps.flatMap { it.blocks }.groupingBy { it.tone }.eachCount().entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.max() }
        for ((tone, count) in most) assertTrue("$tone: $count needed, ${MAIN_MARK_BLOCKS.getValue(tone)} ready", count <= MAIN_MARK_BLOCKS.getValue(tone))
        assertEquals("each kind is used", MAIN_MARK_BLOCKS.keys, most.keys)
        for ((width, depth) in listOf(1.56f to 0.93f, 2.4f to 1.1f, 0.6f to 0.6f, 4f to 1.4f)) {
            val dashes = EdgeMarks.dashes(AiTestFixtures.table(width = width, depth = depth))
            assertTrue("${dashes.size} dashes around a table of $width x $depth m", dashes.size in 10..EdgeMarks.MOST_DASHES)
            val hole = dashes.first().first.let { first -> dashes.last().second.let { last -> kotlin.math.hypot(first.x - last.x, first.z - last.z) } }
            val dash = dashes.first().let { (a, b) -> kotlin.math.hypot(b.x - a.x, b.z - a.z) }
            assertTrue("the line goes all around: a hole of $hole m, a dash of $dash m", hole < dash * 1.3f)
        }
    }
}
