package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.content.OfflineLayoutPrompts
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.contourTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A refused answer gives nothing. After Gemini's refusal of 110 mm, « OPT −1 » went on from the moves of that refusal and offered them to
 * `Apply`, without the 110 mm. On the small table, the sign over an impossible target said « Proposed » and named a view no button gives.
 */
class RefusedAnswerTest {
    private val offline = OfflineGeometryCopilotClient()
    private fun SpatialSpecState.then(vararg actions: SpatialAction) = actions.fold(this) { state, action -> SpatialSpecReducer.reduce(state, action) }
    private fun SpatialSpecState.answer(words: String) = offline.evaluate(SpatialCopilotRequest.fromState(this, words))
    private fun SpatialSpecState.ask(words: String) = then(answer(words).toProposalAction()!!)
    private fun SpatialSpecState.rec(id: String) = then(AiTestFixtures.recorded(id).replay(this)!!)
    private fun SpatialSpecState.gemini(id: String) = AiTestFixtures.case(id).let { then(AiProposalBuilder.build(this, it.exchange, it.request, AiTestFixtures.verified(it))) }
    private fun SpatialSpecState.gaps() = pendingProposal!!.findings.map { it.measuredGapMm }

    /** Every button that opens a proposal, with what the panel sends. */
    private val buttons: Map<String, (SpatialSpecState) -> SpatialSpecState> = mapOf(
        "This layout" to { it.ask(OfflineLayoutPrompts.THIS_LAYOUT) },
        "ALPHA" to { it.ask("diagnose case ALPHA") },
        "BETA" to { it.ask("diagnose case BETA") },
        "+5 mm TEST" to { it.ask("diagnose case ALPHA target +5 mm") },
        "OPT −1" to { it.ask(OfflineLayoutPrompts.step(it, opticsMm = -1)) },
        "OPT +1" to { it.ask(OfflineLayoutPrompts.step(it, opticsMm = 1)) },
        "R1 −1" to { it.ask(OfflineLayoutPrompts.step(it, rule1Mm = -1)) },
        "R1 +1" to { it.ask(OfflineLayoutPrompts.step(it, rule1Mm = 1)) },
        "R2 −1" to { it.ask(OfflineLayoutPrompts.step(it, rule2Mm = -1)) },
        "R2 +1" to { it.ask(OfflineLayoutPrompts.step(it, rule2Mm = 1)) },
        "REC-1" to { it.rec("REC-1") },
        "REC-2" to { it.rec("REC-2") },
        "REC-3" to { it.rec("REC-3") }
    )

    /** A plan and a place: in the air, in the middle, at the edge, on a table too small for the module, on one too small for two parts. */
    private val stages: Map<String, SpatialSpecState> = SpatialSpecState().let { floating ->
        val living = G4Fixtures.livingSeated()
        val bedroom = G4Fixtures.bedroomSeated()
        mapOf(
            "floating" to floating,
            "floating, Gemini's plan" to floating.rec("REC-1").then(SpatialAction.ConfirmCopilotProposal),
            "floating, bay moved by hand" to floating.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0.004f)),
            "living room" to living,
            "living room, in the middle, BETA" to living.then(SpatialAction.SetSurfaceOffset(0f, 0f)).ask("diagnose case BETA").then(SpatialAction.ConfirmCopilotProposal),
            "living room, at the edge" to living.then(SpatialAction.TranslateOnSurface(-2f, 0f, drag = 1)),
            "museum" to G3Fixtures.seated(G3Fixtures.table(0.995f, 0.995f, cx = 0f, cz = -1.2f, id = "MUSEUM")),
            "bedroom" to bedroom,
            "bedroom, two parts" to bedroom.ask("diagnose case ALPHA").then(SpatialAction.ConfirmCopilotProposal),
            "a stool" to G3Fixtures.seated(G3Fixtures.table(0.2f, 0.2f, cx = 0f, cz = -0.6f, id = "STOOL"))
        )
    }

    /** Whatever can be refused, asked on each stage. */
    private val asked: Map<String, (SpatialSpecState) -> SpatialSpecState> = buttons +
        AiTestFixtures.caseIds.associate { id -> "Gemini, $id" to { state: SpatialSpecState -> state.gemini(id) } }

    private fun eachRefusal(check: (name: String, before: SpatialSpecState, refused: SpatialSpecState) -> Unit) {
        val reasons = mutableSetOf<Any?>()
        for ((stage, before) in stages) for ((question, ask) in asked) {
            val refused = ask(before).takeIf { it.pendingProposal!!.isInfeasible } ?: continue
            val proposal = refused.pendingProposal!!
            reasons += proposal.ai?.refusals ?: (proposal.roomPlan?.refused == true)
            check("$stage, $question", before, refused)
        }
        assertTrue("the target, the table, the place and Gemini's own refusals: $reasons", reasons.containsAll(listOf(true, false)) &&
            reasons.containsAll(listOf(listOf(AiRefusal.NOT_HERE), listOf(AiRefusal.ROOM_OVERFLOW), listOf(AiRefusal.TARGET_NOT_MET))) && reasons.size >= 7)
    }

    /** With the refusal still open, every button gives what it gives once the refusal is closed. */
    @Test
    fun noButtonStartsFromARefusedAnswer() = eachRefusal { name, _, refused ->
        val closed = refused.then(SpatialAction.DismissCopilotProposal)
        for ((button, press) in buttons) {
            assertEquals("$name, then $button", press(closed).pendingProposal, press(refused).pendingProposal)
        }
    }

    /** The case of the review: REC-3 brings the bay 10.5 mm out and 70 mm down, and nobody approved it. */
    @Test
    fun aStepNeverStartsFromRejectedMoves() {
        val p = SpatialSpecState().rec("REC-3")
        val next = p.ask(OfflineLayoutPrompts.step(p, opticsMm = -1))
        assertEquals(19.5f, next.gaps()[0], 0.01f)
        assertEquals(4f, next.gaps()[1], 0.01f)
    }

    /** The steps still add up on a proposal that `Apply` can give. */
    @Test
    fun theStepsGoOnFromAProposalThatCanBeApplied() {
        val first = SpatialSpecState().rec("REC-1")
        val next = first.ask(OfflineLayoutPrompts.step(first, opticsMm = -1))
        assertEquals(listOf(45f, 29f), next.gaps().map { Math.round(it * 10f) / 10f })
    }

    @Test
    fun anImpossibleTargetDoesNotOfferAView() {
        val p = G4Fixtures.bedroomSeated().ask("diagnose case ALPHA target +5 mm")
        val sign = SceneVerdictPolicy.evaluate(p)
        assertFalse(sign.primary.startsWith("Proposed"))
    }

    /** The sign and the outline stay those of the model, unless the table is what refuses: then both say so. */
    @Test
    fun aRefusalShowsNoView() = eachRefusal { name, before, refused ->
        val proposal = refused.pendingProposal!!
        val byTheTable = proposal.roomPlan?.refused == true
        val sign = SceneVerdictPolicy.evaluate(refused)
        // An answer that opens ends the refusal of a gesture, and the sign no longer says it.
        val ofTheModel = SceneVerdictPolicy.evaluate(before.copy(tableFitRefusalMessage = null))
        val expected = when {
            !before.isSurfaceLocked -> ""
            proposal.ai != null -> if (AiRefusal.NOT_HERE in proposal.ai!!.refusals) "NOT HERE · nothing was changed" else "REJECTED · nothing was changed"
            byTheTable -> "TOO SMALL · cannot fit on this table"
            else -> ofTheModel.primary
        }
        assertEquals(name, expected, sign.primary)
        if (proposal.ai == null && !byTheTable) assertEquals(name, ofTheModel, sign)
        if (byTheTable) assertEquals(name, RoomPlanContourTone.RED, refused.displayedRoomPlan.contourTone())
        else assertEquals(name, before.displayedRoomPlan, refused.displayedRoomPlan)
        assertEquals("$name: closing it changes nothing on the stage", ofTheModel, SceneVerdictPolicy.evaluate(refused.then(SpatialAction.DismissCopilotProposal)))
    }

    /** The composable cannot run here: its table banner must come from what may be shown, not from the refused answer itself. */
    @Test
    fun theCardShowsOnlyTheRoomPlanThatMayBeShown() {
        val panels = listOf("src/main/java", "app/src/main/java").map { java.io.File("$it/com/yannabadie/spatialspeccopilot/content/SpatialPanels.kt") }.first { it.isFile }.readText()
        val before = panels.substringBefore("RoomPlanDiagnosisBanner(roomPlan)").trimEnd().lines().last().trim()
        assertEquals("state.proposedRoomPlan?.let { roomPlan ->", before)
    }

    /** Nor does the card: no scale, no cut and no parts of a view that nothing gives. */
    @Test
    fun theCardOfAnImpossibleTargetNamesNoView() = eachRefusal { name, _, refused ->
        val proposal = refused.pendingProposal!!
        if (proposal.roomPlan?.refused == true) return@eachRefusal
        assertNull(name, refused.proposedRoomPlan)
        if (proposal.ai == null) for (text in listOf(proposal.headline, proposal.rationale, refused.copilotAdvisory)) {
            assertFalse("$name: $text", "What this room changed" in text || "room fit" in text)
        }
    }

    /** « Geometry changed: yes » stood beside a refusal, in both columns of `Same sentence offline`. */
    @Test
    fun aRefusedAnswerChangesNoGeometry() = eachRefusal { name, before, refused ->
        val proposal = refused.pendingProposal!!
        if (proposal.ai != null) {
            assertEquals(name, "Geometry changed: no · REJECTED", AiCardText.comparisonGeminiLines(refused, proposal).last())
            assertEquals(name, AiVerdict.REJECTED, proposal.ai!!.verdict)
        } else {
            assertEquals(name, "Geometry changed: no", AiCardText.comparisonOfflineLines(before, before.answer(proposal.userPrompt)).last())
        }
    }

    @Test
    fun aRejectedAnswerKeepsTheForcedIsolationLineAfterACut() {
        val before = G4Fixtures.bedroomSeated()
            .ask("diagnose case ALPHA")
            .then(
                SpatialAction.ConfirmCopilotProposal,
                SpatialAction.ToggleSectionCut,
                SpatialAction.ToggleSectionCut
            )
        assertNull(before.lastAppliedRoomPlan)
        assertEquals(RoomPlanContourTone.RED, before.tableLineTone)

        val rejected = before.rec("REC-3")
        assertNull(rejected.proposedRoomPlan)
        assertEquals(before.tableLineTone, rejected.tableLineTone)

        val brief = EngineeringSignOffExporter { "2026-12-26T12:00:00Z" }.generateBrief(before)
        val exported = before.then(SpatialAction.CompleteSignOffExport(brief))
        assertTrue(exported.showSignOffCard)
        assertEquals(before.tableLineTone, exported.tableLineTone)
    }

    @Test
    fun theFileDoesNotOfferTheViewOfAnImpossibleTarget() {
        val exporter = EngineeringSignOffExporter { "2026-12-26T12:00:00Z" }
        val impossible = G4Fixtures.bedroomSeated()
            .ask("diagnose case ALPHA target +5 mm")
        val impossibleBrief = exporter.generateBrief(impossible)

        assertTrue(impossible.pendingProposal!!.isInfeasible)
        assertNull(impossible.proposedRoomPlan)
        assertNull(impossibleBrief.roomPlanPending)

        val stool = stages.getValue("a stool").ask("diagnose case ALPHA")
        val stoolBrief = exporter.generateBrief(stool)
        assertTrue(stool.pendingProposal!!.isInfeasible)
        assertTrue(stoolBrief.roomPlanPending?.refused == true)
    }
}
