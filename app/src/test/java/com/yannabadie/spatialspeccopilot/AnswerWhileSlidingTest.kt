package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.ProposalContext
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The hand slides the module with an answer open: the same answer is measured again where the module stands, and nothing more is asked of anybody. */
class AnswerWhileSlidingTest {
    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private fun SpatialSpecState.slid(x: Float, z: Float, drag: Int = 1) = then(SpatialAction.TranslateOnSurface(x, z, drag = drag))
    private fun seatedOn(table: com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface) = AiTestFixtures.seatedState(table)

    private val living = G4Fixtures.livingSeated()
    private val leftEdge = living.slid(-1f, 0f)

    private val places = mapOf(
        "living room" to living,
        "oval" to seatedOn(AiTestFixtures.table()),
        "rectangle" to seatedOn(AiTestFixtures.table(contour = false)),
        "bedroom" to G4Fixtures.bedroomSeated()
    )

    /** What the card would hold if the answer had arrived at this very place. */
    private val answers: Map<String, (SpatialSpecState) -> SpatialAction.ProposeCopilotPlan> =
        listOf("REC-1", "REC-2", "REC-3").associateWith { id -> { state: SpatialSpecState -> AiTestFixtures.recorded(id).replay(state)!! } } +
            AiTestFixtures.caseIds.flatMap { id -> AiView.entries.map { view -> id to view } }.associate { (id, view) ->
                val case = AiTestFixtures.case(id, view = view)
                "$id $view" to { state: SpatialSpecState -> AiProposalBuilder.build(state, case.exchange, case.request, AiTestFixtures.verified(case)) }
            }

    @Test
    fun atEveryPlaceTheAnswerIsTheOneThatWouldArriveThere() {
        val random = Random(1)
        var refusedHere = 0
        var right = 0
        for ((room, seated) in places) for ((name, answer) in answers) {
            val from = seated.slid(random.nextFloat() - 0.5f, random.nextFloat() * 0.6f - 0.3f)
            var state = from.then(answer(from))
            assertEquals("$room, $name: open", answer(from).proposal, state.pendingProposal)
            for (step in 1..6) {
                state = state.slid((random.nextFloat() - 0.5f) * 0.5f, (random.nextFloat() - 0.5f) * 0.4f, drag = step)
                val fresh = answer(state).proposal
                assertEquals("$room, $name, step $step at (${state.surfaceOffsetXMeters}, ${state.surfaceOffsetZMeters})", fresh, state.pendingProposal)
                assertEquals(ProposalContext.from(state), state.pendingProposal!!.context)
                if (state.refusedHere) refusedHere++ else if (fresh.ai!!.verdict == AiVerdict.VERIFIED) right++
            }
        }
        assertTrue("$refusedHere refused by the place, $right right", refusedHere > 40 && right > 40)
    }

    /** The scene of the guide: refused at the edge, slid back, right, applied where it stands. */
    @Test
    fun refusedAtTheEdgeThenRightAFewCentimetresFurther() {
        val open = leftEdge.then(AiTestFixtures.recorded("REC-1").replay(leftEdge)!!)
        assertTrue(open.refusedHere)
        assertEquals("nothing to apply here", open, open.then(SpatialAction.ConfirmCopilotProposal))
        val journal = open.intentLog
        var state = open
        var steps = 0
        while (state.refusedHere) {
            state = state.slid(0.004f, 0f, drag = 2)
            steps++
            assertTrue("still open after $steps steps", state.pendingProposal != null && steps < 20)
        }
        assertEquals(AiVerdict.VERIFIED, state.pendingProposal!!.ai!!.verdict)
        assertNull("no trace of the first place", state.pendingProposal!!.infeasibleReason)
        assertEquals("a slide writes no decision", journal, state.intentLog)
        val applied = state.then(SpatialAction.ConfirmCopilotProposal)
        assertNull(applied.pendingProposal)
        assertEquals("AI-REC", applied.activeGeometryCaseId!!.take(6))
        assertEquals("the module stays where the hand left it", state.surfaceOffsetXMeters, applied.surfaceOffsetXMeters, 0f)
        assertEquals("APPLIED", applied.intentLog.first().decision)
        // And back to the edge before Apply: refused again.
        assertTrue(state.slid(-1f, 0f, drag = 3).refusedHere)
    }

    /** « NOT HERE » says that another place would do. It must never be said of an answer that the part itself refuses. */
    @Test
    fun whatThePartRefusesIsRefusedEverywhereForTheSameReason() {
        val refused = answers.filter { (_, answer) -> answer(living).proposal.let { it.ai!!.verdict == AiVerdict.REJECTED && AiRefusal.ROOM_OVERFLOW !in it.ai!!.refusals } }
        assertTrue("REC-3" in refused && refused.size > 5)
        for ((room, seated) in places) for ((name, answer) in refused) {
            val there = seated.then(answer(seated))
            val reasons = there.pendingProposal!!.ai!!.refusals
            for (way in listOf(-1f to 0f, 1f to 0f, 0f to -1f, 0f to 1f, 0.03f to 0.02f)) {
                val slid = there.slid(way.first, way.second)
                assertEquals("$room, $name, $way", reasons, slid.pendingProposal!!.ai!!.refusals)
                assertFalse("$room, $name, $way", slid.refusedHere)
                assertEquals("$room, $name, $way", AiVerdict.REJECTED, slid.pendingProposal!!.ai!!.verdict)
            }
        }
    }

    @Test
    fun aHandStoppedAtTheEdgeKeepsTheAnswerToo() {
        val open = living.then(AiTestFixtures.recorded("REC-1").replay(living)!!)
        val stopped = open.slid(-1f, 0f)
        assertTrue("the table stops the hand", stopped.tableFitRefusalMessage != null)
        assertTrue(stopped.refusedHere)
        assertEquals("the button that moves the module too", open.then(SpatialAction.SetSurfaceOffset(0f, 0f)).pendingProposal, AiTestFixtures.recorded("REC-1").replay(living.then(SpatialAction.SetSurfaceOffset(0f, 0f)))!!.proposal)
    }

    /** Only the place on the table can change under an open answer. Everything else closes it, as before. */
    @Test
    fun anythingElseStillClosesTheAnswer() {
        val open = living.then(AiTestFixtures.recorded("REC-1").replay(living)!!)
        val others = listOf(
            SpatialAction.ManuallyMoveAvionics(-0.005f, 0f, drag = 1), SpatialAction.SetTurntableYaw(30f), SpatialAction.SetAssemblyScale(0.9f), SpatialAction.SetExplodeFactor(0.2f),
            SpatialAction.SetSectionCut(true), SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY)), SpatialAction.ToggleDesignVariant, SpatialAction.FloatInStage, SpatialAction.ResetWorkspace,
            SpatialAction.SurfaceLost, SpatialAction.SurfacePermissionLost, SpatialAction.RequestSurfaceScan,
            SpatialAction.SyncDetectedSurface(living.detectedSurface.copy(centerXMeters = living.detectedSurface.centerXMeters + 0.01f))
        )
        for (action in others) assertNull(action.toDslString(), open.then(action).pendingProposal)
        // The plans that the app computes by itself are not measured again.
        val diagnosis = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(living, "diagnose case ALPHA"))
        val computed = living.then(SpatialAction.ProposeCopilotPlan(diagnosis.computedProposal!!, diagnosis.caseSpec!!, diagnosis.caseOverrides))
        assertTrue(computed.pendingProposal != null)
        assertNull(computed.slid(0.03f, 0f).pendingProposal)
    }
}
