package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiLogSource
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.aiLogSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProvenanceJournalTest {

    private fun buildProposal(
        state: SpatialSpecState,
        id: String,
        source: AiSource
    ) = AiTestFixtures.case(id, source = source).let { fixture ->
        AiProposalBuilder.build(state, fixture.exchange, fixture.request, AiTestFixtures.verified(fixture)).proposal
    }

    @Test
    fun liveAndRecordedProvenanceMapToTheSingleLogTable() {
        val state = SpatialSpecState()
        assertEquals(
            AiLogSource(CopilotExecutionMode.LIVE_GEMINI, "GEMINI_LIVE"),
            aiLogSource(buildProposal(state, "REC-1", AiSource.LIVE).ai)
        )
        assertEquals(
            AiLogSource(CopilotExecutionMode.OFFLINE_COMPUTED, "GEMINI_RECORDED"),
            aiLogSource(buildProposal(state, "REC-1", AiSource.RECORDED).ai)
        )
        assertEquals(
            AiLogSource(CopilotExecutionMode.OFFLINE_COMPUTED, "RULE_BASED_OFFLINE"),
            aiLogSource(null)
        )
    }

    @Test
    fun liveProposalJournalEntryCarriesProvenanceAndNeverSetsLiveExecutionMode() {
        val state = SpatialSpecState()
        val proposal = buildProposal(state, "REC-1", AiSource.LIVE)
        val proposed = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ProposeCopilotPlan(proposal, proposal.caseSpec!!, emptyMap())
        )
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        val entry = confirmed.intentLog.first()
        assertEquals("APPLIED", entry.decision)
        assertEquals(CopilotExecutionMode.LIVE_GEMINI, entry.executionMode)
        assertEquals("GEMINI_LIVE", entry.source)
        assertEquals(proposal.ai, entry.ai)
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, confirmed.lastExecutionMode)
        assertTrue(confirmed.lastExecutionMode != CopilotExecutionMode.LIVE_GEMINI)
        val reset = SpatialSpecReducer.reduce(confirmed, SpatialAction.ResetWorkspace)
        assertEquals("the plan has left the table", CopilotExecutionMode.OFFLINE_DETERMINISTIC, reset.lastExecutionMode)
        assertEquals("GEMINI_LIVE", reset.intentLog.first().source)
        assertEquals(proposal.ai, reset.intentLog.first().ai)
    }

    @Test
    fun recordedProposalJournalEntryUsesGeminiRecordedWithOfflineComputedMode() {
        val state = SpatialSpecState()
        val proposal = buildProposal(state, "REC-1", AiSource.RECORDED)
        val proposed = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ProposeCopilotPlan(proposal, proposal.caseSpec!!, emptyMap())
        )
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        val entry = confirmed.intentLog.first()
        assertEquals("APPLIED", entry.decision)
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, entry.executionMode)
        assertEquals("GEMINI_RECORDED", entry.source)
        assertEquals(AiSource.RECORDED, entry.ai?.source)
        assertEquals(proposal.ai, entry.ai)
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, confirmed.lastExecutionMode)
    }

    @Test
    fun dismissInvalidationReplacementAndRefusalAllReadProvenance() {
        val state = SpatialSpecState()
        val recorded = buildProposal(state, "REC-2", AiSource.RECORDED)
        val dismissed = SpatialSpecReducer.reduce(
            SpatialSpecReducer.reduce(
                state,
                SpatialAction.ProposeCopilotPlan(recorded, recorded.caseSpec!!, emptyMap())
            ),
            SpatialAction.DismissCopilotProposal
        )
        assertEquals("DISMISSED", dismissed.intentLog.first().decision)
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, dismissed.intentLog.first().executionMode)
        assertEquals("GEMINI_RECORDED", dismissed.intentLog.first().source)
        assertEquals(recorded.ai, dismissed.intentLog.first().ai)
        // The last result at the foot of the panel no longer announces the proposal that was just closed.
        assertEquals("Proposal closed · nothing changed", dismissed.copilotHeadline)
        assertEquals("Your plan is the one you had before.", dismissed.copilotAdvisory)

        val live = buildProposal(state, "REC-1", AiSource.LIVE)
        val proposedLive = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ProposeCopilotPlan(live, live.caseSpec!!, emptyMap())
        )
        val invalidated = SpatialSpecReducer.reduce(proposedLive, SpatialAction.SetAssemblyScale(1.2f))
        assertNull(invalidated.pendingProposal)
        val invalidationEntry = invalidated.intentLog.first()
        assertEquals("REFUSED", invalidationEntry.decision)
        assertEquals(CopilotExecutionMode.LIVE_GEMINI, invalidationEntry.executionMode)
        assertEquals("GEMINI_LIVE", invalidationEntry.source)
        assertEquals(live.ai, invalidationEntry.ai)

        val replacement = buildProposal(state, "REC-2", AiSource.RECORDED)
        val replaced = SpatialSpecReducer.reduce(
            proposedLive,
            SpatialAction.ProposeCopilotPlan(replacement, replacement.caseSpec!!, emptyMap())
        )
        val refusalEntry = replaced.intentLog.first()
        assertEquals("REFUSED", refusalEntry.decision)
        assertEquals(CopilotExecutionMode.LIVE_GEMINI, refusalEntry.executionMode)
        assertEquals("GEMINI_LIVE", refusalEntry.source)
        assertEquals(live.ai, refusalEntry.ai)
        assertEquals(replacement, replaced.pendingProposal)

        val mismatchedContext = SpatialSpecState(assemblyScale = 1.2f).let { other ->
            com.yannabadie.spatialspeccopilot.model.ProposalContext.from(other)
        }
        val mismatched = replacement.copy(context = mismatchedContext)
        val mismatchedState = SpatialSpecState()
        val refusedOnInstall = SpatialSpecReducer.reduce(
            mismatchedState,
            SpatialAction.ProposeCopilotPlan(mismatched, mismatched.caseSpec!!, emptyMap())
        )
        assertNull(refusedOnInstall.pendingProposal)
        val mismatchEntry = refusedOnInstall.intentLog.first()
        assertEquals("REFUSED", mismatchEntry.decision)
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, mismatchEntry.executionMode)
        assertEquals("GEMINI_RECORDED", mismatchEntry.source)
        assertEquals(replacement.ai, mismatchEntry.ai)

        val crafted = live.copy(
            status = DiagnosisStatus.CANDIDATE,
            roomPlan = live.roomPlan!!.copy(available = true, refused = true)
        )
        val craftedState = SpatialSpecState()
        val refusedOnConfirm = SpatialSpecReducer.reduce(
            SpatialSpecReducer.reduce(
                craftedState,
                SpatialAction.ProposeCopilotPlan(crafted, crafted.caseSpec!!, emptyMap())
            ),
            SpatialAction.ConfirmCopilotProposal
        )
        assertNull(refusedOnConfirm.pendingProposal)
        val confirmationEntry = refusedOnConfirm.intentLog.first()
        assertEquals("REFUSED", confirmationEntry.decision)
        assertEquals(CopilotExecutionMode.LIVE_GEMINI, confirmationEntry.executionMode)
        assertEquals("GEMINI_LIVE", confirmationEntry.source)
        assertEquals(live.ai, confirmationEntry.ai)
    }

    @Test
    fun offlineProposalJournalEntryStaysRuleBasedOffline() {
        val state = SpatialSpecState()
        val response = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(state, "diagnose case ALPHA")
        )
        val proposed = SpatialSpecReducer.reduce(state, response.toProposalAction()!!)
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        val entry = confirmed.intentLog.first()
        assertEquals("APPLIED", entry.decision)
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, entry.executionMode)
        assertEquals("RULE_BASED_OFFLINE", entry.source)
        assertNull(entry.ai)
        assertNotNull(confirmed.activeGeometryCaseId)
    }
}
