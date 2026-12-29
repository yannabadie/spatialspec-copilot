package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.ActiveLayoutPolicy
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AvionicsGrabPolicy
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sign-off card names the layout that is on the table and gives its margins, whatever last moved it. */
class ActiveLayoutPolicyTest {

    private val opening = AiTestFixtures.seatedState()

    private fun reduce(state: SpatialSpecState, action: SpatialAction) = SpatialSpecReducer.reduce(state, action)

    private fun byHand(state: SpatialSpecState, millimetresOutboard: Int): SpatialSpecState =
        (1..millimetresOutboard).fold(state) { current, _ -> reduce(current, AvionicsGrabPolicy.stepAvionicsX(-1)) }

    private fun byGemini(state: SpatialSpecState): SpatialSpecState =
        reduce(reduce(state, AiTestFixtures.recorded("REC-1").replay(state)!!), SpatialAction.ConfirmCopilotProposal)

    private fun liveCase(state: SpatialSpecState, id: String): SpatialSpecState {
        val fixture = AiTestFixtures.case(id, source = AiSource.LIVE)
        val proposal = AiProposalBuilder.build(state, fixture.exchange, fixture.request, AiTestFixtures.verified(fixture))
        return reduce(reduce(state, proposal), SpatialAction.ConfirmCopilotProposal)
    }

    private fun byOfflineCase(state: SpatialSpecState, name: String): SpatialSpecState {
        val answer = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(state, "diagnose case $name"))
        val proposal = SpatialAction.ProposeCopilotPlan(answer.computedProposal!!, answer.caseSpec!!, answer.caseOverrides)
        return reduce(reduce(state, proposal), SpatialAction.ConfirmCopilotProposal)
    }

    private fun assertCard(state: SpatialSpecState, status: String, active: String, margins: String) {
        val brief = EngineeringSignOffExporter { "2027-01-06T10:00:00Z" }.generateBrief(state)
        assertEquals(status, brief.complianceStatus)
        // The file keeps its words. On the screen, "5/5 PASS" sent people looking for five rules: two gaps are measured.
        val parts = mapOf('3' to "0 of 2 gaps right", '4' to "1 of 2 gaps right", '5' to "2 of 2 gaps right").getValue(status.first())
        assertEquals(parts, brief.partsOnScreen)
        assertEquals("Engineering Sign-Off Exported · $parts", reduce(state, SpatialAction.CompleteSignOffExport(brief)).copilotHeadline)
        assertEquals(active, brief.activeLayoutLabel)
        assertEquals(margins, brief.activeMarginSummary)
        val advisory = reduce(state, SpatialAction.CompleteSignOffExport(brief)).copilotAdvisory
        assertTrue(advisory, advisory.startsWith("$margins · "))
    }

    @Test
    fun catalogueRevisionComparesTheTwoRevisions() {
        val comparison = "Rev A -10.5 / -20.0 → Rev B +31.5 / +30.0 mm"
        assertCard(opening, "3/5 PASS (2 WARN)", "Rev A", comparison)
        assertCard(
            reduce(opening, SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED)),
            "5/5 PASS", "Rev B", comparison
        )
    }

    @Test
    fun handMoveGivesTheMarginsOfTheMovedPart() {
        assertCard(
            byHand(opening, 14),
            "4/5 PASS (1 WARN)", "Rev A, moved by hand", "Rev A -10.5 / -20.0 → now +3.5 / -20.0 mm"
        )
        assertCard(byHand(opening, 1).let { reduce(it, AvionicsGrabPolicy.stepAvionicsX(1)) }, "3/5 PASS (2 WARN)", "Rev A", "Rev A -10.5 / -20.0 → Rev B +31.5 / +30.0 mm")
    }

    @Test
    fun approvedGeminiProposalGivesItsOwnMargins() {
        val margins = "Rev A -10.5 / -20.0 → approved +15.0 / +5.0 mm"
        assertCard(byGemini(opening), "5/5 PASS", "Rev A, moved by Gemini", margins)
        assertCard(byGemini(byHand(opening, 14)), "5/5 PASS", "Rev A, moved by Gemini", margins)
        assertEquals("Rev A, moved by Gemini", EngineeringSignOffExporter().generateBrief(liveCase(opening, "REC-1")).activeLayoutLabel)
        assertCard(
            byHand(byGemini(opening), 3),
            "5/5 PASS", "Rev A, moved by Gemini + hand", "Rev A -10.5 / -20.0 → now +18.0 / +5.0 mm"
        )
    }

    @Test
    fun geminiProposalWithoutAMoveLeavesTheRevision() {
        val applied = liveCase(opening, "P09-c")
        assertEquals("APPLIED", applied.intentLog.first().decision)
        assertCard(applied, "3/5 PASS (2 WARN)", "Rev A", "Rev A -10.5 / -20.0 → Rev B +31.5 / +30.0 mm")
    }

    @Test
    fun offlineCaseIsNamedAndGivesItsOwnMargins() {
        assertCard(
            byOfflineCase(opening, "ALPHA"),
            "3/5 PASS (2 WARN)", "Rev A, offline case ALPHA", "Rev A -10.5 / -20.0 → case ALPHA -30.5 / -25.0 mm"
        )
        assertCard(
            byOfflineCase(opening, "BETA"),
            "4/5 PASS (1 WARN)", "Rev A, offline case BETA", "Rev A -10.5 / -20.0 → case BETA +4.5 / -38.0 mm"
        )
    }

    @Test
    fun revisionLineNeverGivesASecondCountForAMovedRevision() {
        assertEquals("Rev A · 0 of 2 gaps right", ActiveLayoutPolicy.revisionLine(opening))
        val revB = reduce(opening, SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED))
        assertEquals("Rev B · 2 of 2 gaps right", ActiveLayoutPolicy.revisionLine(revB))
        assertEquals("Rev A, moved · 1 of 2 gaps right", ActiveLayoutPolicy.revisionLine(byHand(opening, 14)))
        assertEquals("Rev A, moved · 2 of 2 gaps right", ActiveLayoutPolicy.revisionLine(byGemini(opening)))
        assertEquals("Rev A, moved · 0 of 2 gaps right", ActiveLayoutPolicy.revisionLine(byOfflineCase(opening, "ALPHA")))
        assertEquals("Rev B, moved · 2 of 2 gaps right", ActiveLayoutPolicy.revisionLine(byHand(revB, 1)))
    }

    /** The chosen button said "Rev A · 2 to fix" above "Rev A, moved · 5/5 PASS". */
    @Test
    fun theChosenRevisionButtonDropsItsCountOnceTheLayoutMoved() {
        fun buttons(state: SpatialSpecState) =
            listOf(DesignVariant.REV_A_BASELINE, DesignVariant.REV_B_MITIGATED).map { ActiveLayoutPolicy.revisionButton(state, it) }
        val untouched = listOf("Rev A · 2 to fix", "Rev B · 0 to fix")
        assertEquals(untouched, buttons(opening))
        listOf(byHand(opening, 1), byGemini(opening), byOfflineCase(opening, "ALPHA")).forEach { moved ->
            assertEquals(listOf("Rev A, moved", "Rev B · 0 to fix"), buttons(moved))
        }
        val revB = reduce(opening, SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED))
        assertEquals(untouched, buttons(revB))
        assertEquals(listOf("Rev A · 2 to fix", "Rev B, moved"), buttons(byHand(revB, 1)))
        val pressedAgain = reduce(byGemini(opening), SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE))
        assertEquals("the button still brings the revision back", untouched, buttons(pressedAgain))
    }

    /** "Rev A, moved" left the bay where the hand had put it, and the button went on saying "moved". */
    @Test
    fun aRevisionButtonPutsTheWholeRevisionBackTheBayIncluded() {
        val revB = reduce(opening, SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED))
        val untouched = listOf(opening, revB).associateBy { it.designVariant }
        val layouts = mapOf(
            "by hand" to byHand(opening, 14),
            "by Gemini, then by hand" to byHand(byGemini(opening), 3),
            "an offline case, then by hand" to byHand(byOfflineCase(opening, "ALPHA"), 3),
            "Rev B by hand" to byHand(revB, 14)
        )
        for ((name, moved) in layouts) {
            val other = DesignVariant.entries.first { it != moved.designVariant }
            val presses = DesignVariant.entries.map { SpatialAction.SetDesignVariant(it) to it } + (SpatialAction.ToggleDesignVariant to other)
            for ((press, revision) in presses) {
                val back = reduce(moved, press)
                val expected = untouched.getValue(revision)
                assertEquals("$name, $press", ActiveLayoutPolicy.revisionLine(expected), ActiveLayoutPolicy.revisionLine(back))
                assertEquals("$name, $press", expected.liveClearances, back.liveClearances)
            }
        }
    }
}
