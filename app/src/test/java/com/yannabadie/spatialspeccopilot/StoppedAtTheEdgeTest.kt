package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SceneVerdictTone
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The table stops a change: the line around it turned red and the bar said « TABLE FIT REFUSED », under a sign that stayed green and
 * wrote « fits inside the measured table edge ».
 */
class StoppedAtTheEdgeTest {
    private val hand = SpatialInputModality.GAZE_PINCH
    private val stopped = "Stopped at the edge of the table"

    private fun SpatialSpecState.then(vararg actions: SpatialAction) = actions.fold(this, SpatialSpecReducer::reduce)
    private fun SpatialSpecState.asked(id: String) = AiTestFixtures.recorded(id).replay(this)?.let { then(it) } ?: this

    /** The original module, with two gaps too small, then the recorded answer applied: both gaps pass, and only the table is left to turn the sign amber. */
    private val revA = G4Fixtures.livingSeated().then(SpatialAction.SetSurfaceOffset(0f, 0f))
    private val approved = revA.asked("REC-1").then(SpatialAction.ConfirmCopilotProposal)

    /** As far to the left as the table goes, to half a centimetre. */
    private fun SpatialSpecState.nearTheEdge(): SpatialSpecState =
        (1..200).asSequence().map { then(SpatialAction.TranslateOnSurface(-0.005f * it, 0f, hand, 2)) }.takeWhile { it.tableFitRefusalMessage == null }.last()

    private class Gesture(val name: String, val start: SpatialSpecState, val back: SpatialAction, val step: (Int) -> SpatialAction)

    /** The four changes that a table can stop, as the hand and the bar send them: one step after the other, and the step that goes back. */
    private fun gestures(from: SpatialSpecState): List<Gesture> = listOf(
        Gesture("open the parts", from.nearTheEdge(), SpatialAction.SetExplodeFactor(0f)) { SpatialAction.SetExplodeFactor(0.05f * it) },
        Gesture("pull the bay", from.nearTheEdge(), SpatialAction.ManuallyMoveAvionics(0.01f, 0f, hand, 4)) { SpatialAction.ManuallyMoveAvionics(-0.004f, 0f, hand, 3) },
        Gesture("slide the module", from, SpatialAction.TranslateOnSurface(0.05f, 0f, hand, 6)) { SpatialAction.TranslateOnSurface(-0.03f, 0f, hand, 5) },
        Gesture("enlarge the module", from.nearTheEdge(), SpatialAction.ScaleAssemblyBy(0.9f)) { SpatialAction.ScaleAssemblyBy(1.03f) }
    )

    @Test
    fun theSignSaysWhatTheLineAndTheBarSay() {
        for ((layout, from) in mapOf("both gaps pass" to approved, "two gaps too small" to revA)) for (gesture in gestures(from)) {
            val what = "${gesture.name}, $layout"
            assertNull("$what: nothing is refused yet", gesture.start.tableFitRefusalMessage)
            val end = generateSequence(1 to gesture.start) { (i, state) -> i + 1 to state.then(gesture.step(i)) }.take(41)
                .map { it.second }.firstOrNull { it.tableFitRefusalMessage != null } ?: error("$what: the table never stops it")
            assertTrue("$what: the module fits where it stopped", TableFitPlanner.fitsAt(end))

            val sign = SceneVerdictPolicy.evaluate(end)
            val otherwise = SceneVerdictPolicy.evaluate(end.copy(tableFitRefusalMessage = null))
            assertEquals("$what: the line", RoomPlanContourTone.RED, end.tableLineTone)
            assertEquals("$what: the sign", SceneVerdictTone.AMBER to stopped, sign.tone to sign.secondary)
            assertEquals("$what: the title and the gaps stay", otherwise.primary to otherwise.gaps, sign.primary to sign.gaps)

            val back = end.then(gesture.back)
            assertNull("$what: the hand comes back", back.tableFitRefusalMessage)
            val after = SceneVerdictPolicy.evaluate(back)
            assertEquals("$what: the sign as before", if (from === approved) SceneVerdictTone.GREEN else SceneVerdictTone.AMBER, after.tone)
            assertTrue("$what: ${after.secondary}", after.secondary != stopped && back.tableLineTone != RoomPlanContourTone.RED)
        }
    }

    /**
     * Five tables, twelve views, everything the app can be asked there, then a gesture as far as it goes. The sign and the line never say the
     * opposite of each other, with one exception: the sign of an open answer of Gemini is about the answer, and the answer can be right for
     * a module that is too wide for this table.
     */
    @Test
    fun neverARedLineUnderAGreenSign() {
        val farAway: List<SpatialAction> = listOf(
            SpatialAction.TranslateOnSurface(0.9f, 0.1f, hand, 91), SpatialAction.SetSurfaceOffset(0f, 0.9f), SpatialAction.ManuallyMoveAvionics(-0.9f, 0f, hand, 92),
            SpatialAction.ManuallyMoveAvionics(-0.9f, 0f), SpatialAction.SetExplodeFactor(1f), SpatialAction.SetAssemblyScale(1.65f), SpatialAction.RotateTurntable(45f)
        )
        val tables = listOf(
            G4Fixtures.livingSeated(), G4Fixtures.bedroomSeated(), AiTestFixtures.seatedState(AiTestFixtures.roundTable(1.0f, "ROUND")),
            AiTestFixtures.seatedState(AiTestFixtures.table(width = 0.60f, depth = 0.55f)), AiTestFixtures.seatedState(AiTestFixtures.table(contour = false))
        )
        fun views(seated: SpatialSpecState) = listOf("ALPHA", "BETA", "LAYOUT").map { G3Fixtures.proposeAlpha(seated, "diagnose case $it") }.let { open ->
            listOf(
                seated, seated.then(SpatialAction.SetAssemblyScale(0.65f), farAway.first()), seated.then(SpatialAction.SetExplodeFactor(0.4f)),
                seated.then(SpatialAction.SetAssemblyScale(1.65f)), seated.asked("REC-3"), seated.asked("REC-1"), seated.asked("REC-1").then(SpatialAction.ConfirmCopilotProposal), open[0], open[2]
            ) + open.map { it.then(SpatialAction.ConfirmCopilotProposal) }
        }

        val wrong = sortedMapOf<String, Int>()
        var refusals = 0
        var aboutTheAnswer = 0
        fun look(state: SpatialSpecState) {
            val sign = SceneVerdictPolicy.evaluate(state)
            val refused = state.tableFitRefusalMessage != null
            val answer = state.pendingProposal?.ai != null
            fun check(what: String, isTrue: Boolean) { if (!isTrue) wrong.merge("$what, line ${state.tableLineTone}: ${sign.tone} ${sign.primary} / ${sign.secondary}", 1, Int::plus) }
            if (state.tableFit?.fits == false && state.displayedRoomPlan == null) check("a view that sticks out without a red line", state.tableLineTone == RoomPlanContourTone.RED)
            if (answer && state.proposedRoomPlan == null) check("a refused answer changes the line", state.tableLineTone == state.copy(pendingProposal = null).tableLineTone)
            if (!sign.visible) return
            if (sign.tone == SceneVerdictTone.GREEN && state.tableLineTone == RoomPlanContourTone.RED) {
                check("a red line under a green sign", answer && state.proposedRoomPlan?.isolationForcedByRoom == true)
                aboutTheAnswer++
            }
            if (sign.primary.startsWith("TOO SMALL")) check("a table too small without a red line", state.tableLineTone == RoomPlanContourTone.RED)
            if (!refused || answer) return
            refusals++
            check("a refusal without a red line", state.tableLineTone == RoomPlanContourTone.RED)
            if (sign.primary.startsWith("FITS")) check("a refusal that the sign does not say", sign.secondary == stopped)
        }
        val states = tables.flatMap(::views).flatMap { view -> (G4Fixtures.representativeActions(view).map { it.action } + farAway).map { view.then(it) } }.distinct()
        states.forEach(::look)
        states.forEachIndexed { i, state -> look(state.then(farAway[i % farAway.size])) }
        assertEquals("", wrong.entries.joinToString("\n") { "${it.value} x ${it.key}" })
        assertTrue("$refusals refusals, $aboutTheAnswer answers", refusals > 1_000 && aboutTheAnswer > 50)
    }
}
