package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.OfflineLayoutPrompts
import com.yannabadie.spatialspeccopilot.content.computedCaseLine
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a person approves is what was measured. The solver announced the gaps of its best solution and put back the parts it had
 * started from: 37.5 mm announced, 25.5 mm on the table.
 */
class ApprovedIsMeasuredTest {
    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)

    private fun SpatialSpecState.ask(words: String): SpatialSpecState {
        val answer = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(this, words))
        return then(answer.toProposalAction()!!)
    }

    private fun SpatialSpecState.gaps() = listOf(liveClearances.avnCore.measuredGapMm, liveClearances.optAvn.measuredGapMm)
    private fun places(state: SpatialSpecState) = EffectiveGeometry.caseForState(state).parts.associate { it.partId to it.centerMeters }

    /** Where the module can be when somebody asks. */
    private val starts: Map<String, SpatialSpecState> = SpatialSpecState().let { floating ->
        val plan = AiTestFixtures.case("REC-1", source = AiSource.LIVE)
        mapOf(
            "floating" to floating,
            "living-room table" to G4Fixtures.livingSeated(),
            "small table" to G4Fixtures.bedroomSeated(),
            "bay moved by hand" to floating.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0.004f)),
            "Gemini's plan" to floating.then(AiProposalBuilder.build(floating, plan.exchange, plan.request, AiTestFixtures.verified(plan)))
                .then(SpatialAction.ConfirmCopilotProposal)
        )
    }

    /** Every case with a name, then a grid of typed ones: place of the bay, place of the optics, smallest margin asked for. */
    private val questions: List<String> = buildList {
        for (case in listOf("ALPHA", "BETA", "INFEASIBLE", "LAYOUT")) { add("diagnose case $case"); add("diagnose case $case target +5 mm") }
        for (bay in listOf(-190, -178, -166, -150)) for (optics in listOf(160, 175, 181, 200)) {
            for (target in listOf(null, -10, 0, 5, 12)) {
                add("diagnose case CUSTOM avn_dx_mm=$bay avn_dy_mm=4 opt_y_mm=$optics" + target?.let { " target_margin_mm=$it" }.orEmpty())
            }
        }
        add("diagnose case CUSTOM avn_dx_mm=-166 opt_y_mm=181 required_r1_mm=20 required_r2_mm=30 target_margin_mm=2")
    }

    @Test
    fun theGapsOfAProposalAreThoseOfTheModuleOnceApplied() {
        val seen = HashMap<DiagnosisStatus, Int>()
        for ((name, start) in starts) for (words in questions) {
            val where = "$name, « $words »"
            val asked = start.ask(words)
            val proposal = asked.pendingProposal!!
            seen.merge(proposal.status, 1, Int::plus)
            val after = asked.then(SpatialAction.ConfirmCopilotProposal)
            if (proposal.status == DiagnosisStatus.INFEASIBLE) {
                assertEquals("$where: refused, nothing moves", places(start), places(after))
                continue
            }
            assertEquals(where, "APPLIED", after.intentLog.first().decision)
            proposal.findings.map { it.measuredGapMm }.zip(after.gaps()).forEach { (approved, read) -> assertEquals(where, approved, read, 0.01f) }
            proposal.targetMarginMm?.let { target ->
                assertTrue("$where: the margin asked for is there", minOf(after.liveClearances.avnCore.marginMm, after.liveClearances.optAvn.marginMm) >= target - 0.01f)
            }
            if (start.detectedSurface.isDetected) assertTrue("$where: the plan applied fits on the table", TableFitPlanner.fitsAt(after))
        }
        assertTrue("the three answers were seen, $seen", DiagnosisStatus.entries.all { (seen[it] ?: 0) >= 20 })
    }

    @Test
    fun theCardNamesThePlacesThatWillBeApplied() {
        val solved = SpatialSpecState().ask("diagnose case CUSTOM avn_dx_mm=-166 opt_y_mm=181 target_margin_mm=5").pendingProposal!!
        assertTrue(computedCaseLine(solved), computedCaseLine(solved).startsWith("Case CUSTOM · plan AVN X=-178.0 mm, OPT Y=189.0 mm · hash "))
        assertTrue(solved.rationale, solved.rationale.contains("Moves: AVIONICS_BAY X -12.0 mm, LIDAR_DOME Y +8.0 mm."))
        val measured = SpatialSpecState().ask("diagnose case ALPHA").pendingProposal!!
        assertTrue(computedCaseLine(measured), computedCaseLine(measured).startsWith("Case ALPHA · inputs AVN X=-140.0 mm, OPT Y=155.0 mm · hash "))
        assertTrue(computedCaseLine(SpatialSpecState().ask(OfflineLayoutPrompts.THIS_LAYOUT).pendingProposal!!).startsWith("This layout · inputs AVN X=-160.0 mm, OPT Y=160.0 mm"))
    }

    /** A solved plan and the same places typed by hand are one plan: the table answers the same for both. */
    @Test
    fun theTableIsCheckedWithThePartsThatWillBeApplied() {
        for ((name, start) in starts.filterValues { it.detectedSurface.isDetected }) for (target in listOf(0, 5)) {
            val solved = start.ask("diagnose case CUSTOM avn_dx_mm=-166 opt_y_mm=181 target_margin_mm=$target").pendingProposal!!
            val typed = start.ask("diagnose case CUSTOM avn_dx_mm=-178 opt_y_mm=189").pendingProposal!!
            assertEquals(name, DiagnosisStatus.FEASIBLE, solved.status)
            assertEquals(name, typed.roomPlan!!.viewMode, solved.roomPlan!!.viewMode)
            assertEquals(name, typed.roomPlan!!.plannedScale, solved.roomPlan!!.plannedScale, 0.0001f)
            assertEquals(name, typed.roomPlan!!.plannedExplodeFraction, solved.roomPlan!!.plannedExplodeFraction, 0.0001f)
            assertEquals(name, typed.roomPlan!!.overrunMeters, solved.roomPlan!!.overrunMeters, 0.0001f)
        }
    }

    /** A target is a question, not a part of the plan: once the plan is on the table, a step of 1 mm moves one part by 1 mm. */
    @Test
    fun aSolvedPlanIsWhereTheNextQuestionStarts() {
        val solved = SpatialSpecState().ask("diagnose case CUSTOM avn_dx_mm=-166 opt_y_mm=181 target_margin_mm=5").then(SpatialAction.ConfirmCopilotProposal)
        val bay = places(solved).getValue(PartId.AVIONICS_BAY)
        val optics = places(solved).getValue(PartId.LIDAR_DOME)
        assertEquals(-0.178f, bay.x, 0.00001f)
        assertEquals(0.189f, optics.y, 0.00001f)
        val stepped = solved.ask(OfflineLayoutPrompts.step(solved, opticsMm = 1)).pendingProposal!!
        assertNull("no target is solved again", stepped.targetMarginMm)
        assertEquals(bay.x, stepped.caseSpec!!.part(PartId.AVIONICS_BAY).centerMeters.x, 0.00006f)
        assertEquals(optics.y + 0.001f, stepped.caseSpec!!.part(PartId.LIDAR_DOME).centerMeters.y, 0.00006f)
        val typed = solved.ask("diagnose case CUSTOM opt_y_mm=195").pendingProposal!!
        assertEquals("the bay stays where the plan put it", bay.x, typed.caseSpec!!.part(PartId.AVIONICS_BAY).centerMeters.x, 0.00001f)
        assertEquals(0.195f, typed.caseSpec!!.part(PartId.LIDAR_DOME).centerMeters.y, 0.00001f)
    }
}
