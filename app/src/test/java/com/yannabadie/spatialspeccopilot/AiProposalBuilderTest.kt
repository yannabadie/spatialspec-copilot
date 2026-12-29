package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.copilot.ai.ProposalVerifier
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.ProposalContext
import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.contourTone
import com.yannabadie.spatialspeccopilot.model.infeasibleSummaryLine
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProposalBuilderTest {

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun build(
        state: SpatialSpecState,
        fixture: AiTestFixtures.CaseFixture
    ): SpatialAction.ProposeCopilotPlan =
        AiProposalBuilder.build(state, fixture.exchange, fixture.request, AiTestFixtures.verified(fixture))

    @Test
    fun verifiedProposalMapping() {
        val fixture = AiTestFixtures.case("REC-1", source = AiSource.LIVE)
        val state = SpatialSpecState()
        val action = build(state, fixture)
        val proposal = action.proposal
        val verification = AiTestFixtures.verified(fixture)

        assertEquals(DiagnosisStatus.FEASIBLE, proposal.status)
        assertEquals("Gemini proposal · VERIFIED", proposal.headline)
        assertEquals(fixture.request.explanation, proposal.rationale)
        assertEquals(listOf("R1", "R2", "G1", "G2"), proposal.findings.map { it.ruleId })
        assertEquals(verification.after, proposal.findings)
        assertEquals("AI-LIVE-L2-" + sha256(fixture.exchange.envelope.modelOutput).take(8), proposal.caseId)
        assertEquals("AI_CHANGE_REQUEST", proposal.intentId)
        assertEquals("gemini-4-neon@vertex-relay", proposal.providerId)
        assertEquals(emptyMap<String, Float>(), proposal.overrides)
        assertEquals(verification.moved, proposal.caseSpec)
        assertEquals(verification.moved, action.caseSpec)
        assertEquals(ProposalContext.from(state), proposal.context)
        assertNotNull(proposal.diagnosis)
        assertEquals(proposal.diagnosis!!.inputHash, proposal.inputHash)
        assertEquals(
            listOf(
                SpatialAction.SelectPart(PartId.AVIONICS_BAY)
            ),
            proposal.actions
        )
        assertNull(proposal.infeasibleReason)
        assertNull(proposal.bestAchievableMarginMm)
        assertNull(proposal.targetMarginMm)
        assertNull(proposal.shortfallMm)
        assertNull(proposal.limitingRule)

        val ai = proposal.ai
        assertNotNull(ai)
        assertEquals(AiSource.LIVE, ai!!.source)
        assertEquals(fixture.exchange.envelope.requestId, ai.requestId)
        assertEquals(fixture.exchange.envelope.promptId, ai.promptId)
        assertEquals("gemini-4-neon", ai.modelRequested)
        assertEquals("gemini-4-neon", ai.modelVersion)
        assertEquals(16840, ai.latencyMs)
        assertEquals("2027-01-06T10:12:31Z", ai.capturedAtUtc)
        assertEquals(2, ai.designLevel)
        assertEquals(AiVerdict.VERIFIED, ai.verdict)
        assertEquals(emptyList<AiRefusal>(), ai.refusals)
        assertEquals(fixture.request.moves, ai.moves)
        assertEquals(fixture.request.rules, ai.rules)
        assertEquals(AiView.NONE, ai.view)
        assertFalse(ai.viewClampedByRoom)
        assertEquals(fixture.request.assumptions, ai.assumptions)
        assertTrue(ai.feasibleClaim)
        assertEquals(fixture.request.explanation, ai.explanation)
    }

    @Test
    fun partialWithMoveMapsToCandidateAndRecordedProvider() {
        val fixture = AiTestFixtures.case("REC-2", source = AiSource.RECORDED)
        val state = SpatialSpecState()
        val proposal = build(state, fixture).proposal
        assertEquals(DiagnosisStatus.CANDIDATE, proposal.status)
        assertEquals("Gemini proposal · PARTIAL", proposal.headline)
        assertEquals("gemini-4-neon@recorded", proposal.providerId)
        assertTrue(proposal.caseId.startsWith("AI-REC-L1-"))
        assertEquals(AiSource.RECORDED, proposal.ai?.source)
        assertEquals(AiVerdict.PARTIAL, proposal.ai?.verdict)
        assertEquals(1, proposal.ai?.designLevel)
        assertEquals(
            listOf(
                SpatialAction.SelectPart(PartId.AVIONICS_BAY)
            ),
            proposal.actions
        )
        assertNull(proposal.limitingRule)
    }

    @Test
    fun targetNotMetExposesBestLevelMarginShortfallAndLimitingRule() {
        val p08c = build(SpatialSpecState(), AiTestFixtures.case("P08-c", source = AiSource.RECORDED)).proposal
        assertEquals(DiagnosisStatus.INFEASIBLE, p08c.status)
        assertEquals("Gemini proposal · REJECTED", p08c.headline)
        assertTrue(p08c.actions.isEmpty())
        assertEquals(AiVerdict.REJECTED, p08c.ai?.verdict)
        assertEquals(listOf(AiRefusal.TARGET_NOT_MET), p08c.ai?.refusals)
        assertEquals("G1", p08c.limitingRule)
        assertEquals(0f, p08c.targetMarginMm!!, 0f)
        assertEquals(31.5f - 40f, p08c.bestAchievableMarginMm!!, 0.01f)
        assertEquals(40f - 31.5f, p08c.shortfallMm!!, 0.01f)
        assertEquals(listOf("R1", "R2", "G1", "G2"), p08c.findings.map { it.ruleId })
        assertNotNull(p08c.caseSpec)
        assertEquals("Case P08-c explanation", p08c.rationale)

        val rec3 = build(SpatialSpecState(), AiTestFixtures.case("REC-3", source = AiSource.RECORDED)).proposal
        assertEquals(DiagnosisStatus.INFEASIBLE, rec3.status)
        assertEquals("G1", rec3.limitingRule)
        assertEquals(0f, rec3.targetMarginMm!!, 0f)
        assertEquals(83f - 110f, rec3.bestAchievableMarginMm!!, 0.01f)
        assertEquals(110f - 83f, rec3.shortfallMm!!, 0.01f)
    }

    @Test
    fun rejectedCannotBeApplied() {
        val fixture = AiTestFixtures.case("P08-b", source = AiSource.RECORDED)
        val action = build(SpatialSpecState(), fixture)
        assertEquals(DiagnosisStatus.INFEASIBLE, action.proposal.status)
        assertTrue(action.proposal.actions.isEmpty())
        assertEquals(listOf(AiRefusal.OUT_OF_RANGE), action.proposal.ai?.refusals)
        assertNull(action.proposal.caseSpec)

        val state = SpatialSpecState()
        val proposed = SpatialSpecReducer.reduce(state, action)
        assertEquals(action.proposal, proposed.pendingProposal)
        val afterConfirm = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(proposed, afterConfirm)
        assertNull(afterConfirm.activeGeometryCaseId)
        assertNull(afterConfirm.activeGeometryCase)
        assertEquals(state.manualAvionicsOffsetXMeters, afterConfirm.manualAvionicsOffsetXMeters, 0f)
        assertEquals(state.manualAvionicsOffsetYMeters, afterConfirm.manualAvionicsOffsetYMeters, 0f)
    }

    @Test
    fun nothingMovesBeforeApply() {
        val fixture = AiTestFixtures.case("REC-1", source = AiSource.LIVE)
        val state = SpatialSpecState()
        val action = build(state, fixture)
        val proposed = SpatialSpecReducer.reduce(state, action)
        assertEquals(action.proposal, proposed.pendingProposal)
        assertNull(proposed.activeGeometryCaseId)
        assertNull(proposed.activeGeometryCase)
        assertEquals(state.selectedPartId, proposed.selectedPartId)
        assertEquals(state.explodeFactor, proposed.explodeFactor, 0f)
        assertEquals(state.manualAvionicsOffsetXMeters, proposed.manualAvionicsOffsetXMeters, 0f)
        assertEquals(state.manualAvionicsOffsetYMeters, proposed.manualAvionicsOffsetYMeters, 0f)
        assertEquals(DesignVariant.REV_A_BASELINE, proposed.designVariant)

        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertNotNull(confirmed.activeGeometryCaseId)
        assertTrue(confirmed.activeGeometryCaseId!!.startsWith("AI-LIVE-L2-"))
        assertEquals(action.proposal.caseId, confirmed.activeGeometryCaseId)
        assertNull(confirmed.pendingProposal)
        assertEquals(action.proposal.caseSpec, confirmed.activeGeometryCase)
        assertEquals("APPLIED", confirmed.intentLog.first().decision)
        assertEquals(action.proposal.ai, confirmed.intentLog.first().ai)
        assertEquals(DesignVariant.REV_A_BASELINE, confirmed.designVariant)
    }

    @Test
    fun outOfRangePassesOriginalGeometryToTheProposeAction() {
        val fixture = AiTestFixtures.case("P08-b", source = AiSource.RECORDED)
        val action = build(SpatialSpecState(), fixture)
        val nominal = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        assertEquals(nominal.parts, action.caseSpec.parts)
        assertEquals(nominal.rules, action.caseSpec.rules)
        assertNull(action.proposal.caseSpec)
        assertEquals(listOf("R1", "R2"), action.proposal.findings.map { it.ruleId })
        assertEquals("BASELINE_REV A", action.proposal.diagnosis?.caseId)
        assertEquals(19.5f, action.proposal.findings.first { it.ruleId == "R1" }.measuredGapMm, 0.01f)
    }

    @Test
    fun viewActionsForExplodeSectionAndIsolateWithoutTable() {
        val state = SpatialSpecState()
        val explode = build(state, AiTestFixtures.case("REC-1", view = AiView.EXPLODE)).proposal
        assertEquals(
            listOf(
                SpatialAction.SelectPart(PartId.AVIONICS_BAY),
                SpatialAction.SetExplodeFactor(0.75f),
                SpatialAction.SetSectionCut(false)
            ),
            explode.actions
        )
        assertFalse(explode.ai!!.viewClampedByRoom)
        assertEquals(false, explode.roomPlan?.available)

        val sectionFixture = AiTestFixtures.case("REC-1", view = AiView.SECTION)
        val g1 = AiTestFixtures.verified(sectionFixture).after.first { it.ruleId == "G1" }
        val section = build(state, sectionFixture).proposal
        assertEquals(
            listOf(
                SpatialAction.SelectPart(PartId.AVIONICS_BAY),
                SpatialAction.SetExplodeFactor(0f),
                SpatialAction.SetSectionCut(true, g1.axis, g1.sectionDepth)
            ),
            section.actions
        )
        assertEquals(g1.axis, (section.actions[2] as SpatialAction.SetSectionCut).axis)
        assertEquals(SectionAxis.X_LATERAL, g1.axis)
        assertFalse(section.ai!!.viewClampedByRoom)

        val isolate = build(state, AiTestFixtures.case("REC-1", view = AiView.ISOLATE)).proposal
        assertEquals(
            listOf(
                SpatialAction.SelectPart(PartId.AVIONICS_BAY),
                SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD)),
                SpatialAction.SetExplodeFactor(0f),
                SpatialAction.SetSectionCut(false)
            ),
            isolate.actions
        )
        assertFalse(isolate.ai!!.viewClampedByRoom)
        assertEquals(false, isolate.roomPlan?.available)
    }

    /** Zones, pins and code came up together at `Apply`: nobody saw the part go. What is drawn over the module stays the choice of the person. */
    @Test
    fun anApprovedPlanLeavesZonesAndPinsAsThePersonLeftThem() {
        for (view in AiView.entries) for (zones in listOf(false, true)) for (pins in listOf(false, true)) {
            val before = AiTestFixtures.seatedState().copy(showClearanceZones = zones, showMeasurementPins = pins)
            val applied = listOf(build(before, AiTestFixtures.case("REC-1", view = view)), SpatialAction.ConfirmCopilotProposal).fold(before, SpatialSpecReducer::reduce)
            assertNotNull("$view: approved", applied.activeGeometryCase)
            assertEquals("$view: zones", zones, applied.showClearanceZones)
            assertEquals("$view: pins", pins, applied.showMeasurementPins)
        }
    }

    @Test
    fun isolateOnFittingTableUsesExplicitRoomPlan() {
        val state = AiTestFixtures.seatedState(AiTestFixtures.roundTable(1.564f, "PICO-MESH-LIVING"))
        val action = build(state, AiTestFixtures.case("REC-1", view = AiView.ISOLATE))
        val proposal = action.proposal
        assertEquals(DiagnosisStatus.FEASIBLE, proposal.status)
        assertEquals(AiVerdict.VERIFIED, proposal.ai?.verdict)
        val plan = proposal.roomPlan
        assertNotNull(plan)
        assertEquals(true, plan!!.available)
        assertEquals(RoomPlanViewMode.ISOLATE, plan.viewMode)
        assertEquals(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD), plan.isolatedPartIds)
        assertEquals(0f, plan.overrunMeters, 0f)
        assertEquals(true, plan.fits)
        assertEquals(false, plan.refused)
        assertEquals(0f, plan.plannedExplodeFraction, 0f)
        assertEquals(1f, plan.plannedScale, 0.001f)
        assertFalse(plan.isolationForcedByRoom)
        assertEquals(RoomPlanContourTone.AMBER, plan.contourTone())
        assertFalse(proposal.ai!!.viewClampedByRoom)
        assertEquals(
            listOf(
                SpatialAction.SelectPart(PartId.AVIONICS_BAY),
                SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD)),
                SpatialAction.SetExplodeFactor(0f),
                SpatialAction.SetSectionCut(false)
            ),
            proposal.actions
        )

        val proposed = SpatialSpecReducer.reduce(state, action)
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(
            listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD),
            confirmed.isolatedPartIds
        )
        assertEquals(RoomPlanViewMode.ISOLATE, confirmed.lastAppliedRoomPlan?.viewMode)
        assertFalse(confirmed.lastAppliedRoomPlan!!.isolationForcedByRoom)
        assertEquals(RoomPlanContourTone.AMBER, confirmed.displayedRoomPlan.contourTone())
    }

    @Test
    fun roomOverflowAddsRefusalAndRejects() {
        val tiny = AiTestFixtures.roundTable(0.15f, "PICO-MESH-TINY")
        val state = AiTestFixtures.seatedState(tiny)
        val action = build(state, AiTestFixtures.case("REC-1", view = AiView.EXPLODE))
        val proposal = action.proposal
        assertEquals(DiagnosisStatus.INFEASIBLE, proposal.status)
        assertEquals("Gemini proposal · REJECTED", proposal.headline)
        assertTrue(proposal.actions.isEmpty())
        assertEquals(AiVerdict.REJECTED, proposal.ai?.verdict)
        assertEquals(listOf(AiRefusal.ROOM_OVERFLOW), proposal.ai?.refusals)
        assertNull("the geometry check agrees with Gemini", AiCardText.disagreementLine(proposal))
        assertEquals(true, proposal.roomPlan?.refused)
        assertNotNull(proposal.caseSpec)
        assertEquals(listOf("R1", "R2", "G1", "G2"), proposal.findings.map { it.ruleId })
        val reason = proposal.infeasibleReason.orEmpty().lowercase()
        assertTrue("reason=$reason", reason.contains("table"))
        assertTrue("reason=$reason", reason.contains("geometry"))
    }

    @Test
    fun viewClampedByRoomKeepsTheRoomPlan() {
        val museum = AiTestFixtures.roundTable(0.995f, "PICO-MESH-MUSEUM")
        val state = AiTestFixtures.seatedState(museum, scale = 1.65f, explode = 0f)
        val action = build(state, AiTestFixtures.case("REC-1", view = AiView.EXPLODE))
        val proposal = action.proposal
        assertEquals(DiagnosisStatus.FEASIBLE, proposal.status)
        assertEquals(AiVerdict.VERIFIED, proposal.ai?.verdict)
        assertTrue(proposal.ai!!.viewClampedByRoom)
        val plan = proposal.roomPlan
        assertNotNull(plan)
        assertEquals(RoomPlanViewMode.SECTION, plan!!.viewMode)
        assertEquals(1.65f, plan.plannedScale, 0.001f)
        assertEquals(0f, plan.plannedExplodeFraction, 0f)
        assertTrue(plan.changedExplode)
        assertEquals(
            listOf(
                SpatialAction.SelectPart(PartId.AVIONICS_BAY),
                SpatialAction.SetExplodeFactor(0f),
                SpatialAction.SetSectionCut(false)
            ),
            proposal.actions
        )

        val proposed = SpatialSpecReducer.reduce(state, action)
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertTrue(confirmed.sectionCutEnabled)
        assertEquals(RoomPlanViewMode.SECTION, confirmed.lastAppliedRoomPlan?.viewMode)
        assertEquals(1.65f, confirmed.assemblyScale, 0.001f)
    }

    @Test
    fun whatOnlyTheMiddleOfTheTableHoldsIsRefusedHere() {
        val living = AiTestFixtures.table()
        val state = AiTestFixtures.seatedState(living).copy(surfaceOffsetXMeters = 0.9f)
        val action = build(state, AiTestFixtures.case("REC-1", view = AiView.EXPLODE))
        val proposal = action.proposal
        assertEquals(DiagnosisStatus.INFEASIBLE, proposal.status)
        assertEquals(AiVerdict.REJECTED, proposal.ai?.verdict)
        assertEquals(listOf(AiRefusal.NOT_HERE), proposal.ai?.refusals)
        assertTrue(proposal.actions.isEmpty())
        val plan = proposal.roomPlan
        assertNotNull(plan)
        assertEquals(true, plan!!.available)
        assertEquals(RoomPlanViewMode.NORMAL, plan.viewMode)
        assertEquals(1f, plan.plannedScale, 0.001f)
        assertEquals(0.75f, plan.plannedExplodeFraction, 0.001f)
        assertEquals(true, plan.refused)
        assertFalse(proposal.ai!!.viewClampedByRoom)
        assertEquals("Refused at this place: ${plan.summaryLine}.", proposal.infeasibleReason)
    }

    @Test
    fun reachableTargetNotMetNeverProducesNegativeShortfall() {
        val base = AiTestFixtures.case("REC-1", source = AiSource.RECORDED)
        val sentence = "Give the avionics bay at least 45 mm of lateral clearance from the core."
        val request = ChangeRequest(
            moves = listOf(AiMove(PartId.AVIONICS_BAY, -16.5, 0.0, 0.0)),
            rules = listOf(
                AiRule(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD, SectionAxis.X_LATERAL, 45.0, "G1")
            ),
            view = AiView.NONE,
            assumptions = emptyList(),
            feasibleClaim = false,
            explanation = "Short move leaving G1 unsatisfied."
        )
        val exchange = base.exchange.copy(sentence = sentence, level = DesignLevel.ALLOW_REDESIGN)
        val verification = ProposalVerifier.verify(sentence, DesignLevel.ALLOW_REDESIGN, request)
        assertEquals(AiVerdict.REJECTED, verification.verdict)

        val proposal = AiProposalBuilder.build(SpatialSpecState(), exchange, request, verification).proposal
        assertEquals(DiagnosisStatus.INFEASIBLE, proposal.status)
        assertNotNull(proposal.bestAchievableMarginMm)
        assertTrue("expected positive best margin, got ${proposal.bestAchievableMarginMm}", proposal.bestAchievableMarginMm!! > 0f)
        assertEquals(0f, proposal.shortfallMm!!, 0f)
        val summary = proposal.infeasibleSummaryLine().orEmpty()
        assertFalse("summary must not show negative shortfall: $summary", summary.contains("shortfall -"))
    }
}
