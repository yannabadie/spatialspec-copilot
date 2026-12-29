package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.content.OfflineLayoutPrompts
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mode says who made what is on the table. A proposal opened and closed again left « OFFLINE · COMPUTED » on the panel, above
 * « GEMINI ON », and « CHECKED ON DEVICE » on the sign-off card of a Rev A that nothing had changed.
 */
class OnlyWhatWasAppliedTest {
    private val offline = OfflineGeometryCopilotClient()

    /** The badge of the panel with Gemini off, then on, and the mode on the sign-off card. */
    private data class Mode(val off: String, val on: String, val card: String)

    private val drawn = Mode("OFFLINE · PRESET", "GEMINI ON", "OFFLINE")
    private val preset = Mode("OFFLINE · PRESET", "OFFLINE · PRESET", "OFFLINE")
    private val computed = Mode("OFFLINE · COMPUTED", "OFFLINE · COMPUTED", "CHECKED ON DEVICE")
    private val live = Mode("LIVE · gemini-4-neon", "LIVE · gemini-4-neon", "LIVE")

    private fun mode(state: SpatialSpecState): Mode {
        fun badge(phase: AiPhase) = AiCardText.modeBadge(AiSession(phase = phase), AiCardText.sourceBadge(state), isPlanning = false, state = state)
        return Mode(badge(AiPhase.OFF), badge(AiPhase.READY), EngineeringSignOffExporter { "2026-12-26T06:00:00Z" }.generateBrief(state).copilotModeOnScreen)
    }

    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private fun SpatialSpecState.run(words: String, scenario: CopilotScenarioId? = null) =
        then(offline.evaluate(SpatialCopilotRequest.fromState(this, words, scenario)).toExecutableAction())
    private fun SpatialSpecState.ask(words: String) = then(offline.evaluate(SpatialCopilotRequest.fromState(this, words)).toProposalAction()!!)
    private fun SpatialSpecState.gemini(id: String): SpatialSpecState {
        val answer = AiTestFixtures.case(id)
        return then(AiProposalBuilder.build(this, answer.exchange, answer.request, AiTestFixtures.verified(answer)))
    }
    private fun SpatialSpecState.apply() = then(SpatialAction.ConfirmCopilotProposal)

    private val start = G4Fixtures.livingSeated()
    private val revA = SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE)

    private val states: Map<String, Pair<SpatialSpecState, Mode>> = mapOf(
        "Rev A as drawn" to (start to drawn),
        "Rev B" to (start.then(SpatialAction.ToggleDesignVariant) to drawn),
        "the bay moved by hand" to (start.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0f)) to drawn),
        "a scenario" to (start.run("", CopilotScenarioId.FULL_CLEARANCE_AUDIT) to preset),
        "a typed view" to (start.run("Rotate 5") to preset),
        "words that change nothing" to (start.run("make it nicer") to drawn),
        "a scenario, then words that change nothing" to (start.run("", CopilotScenarioId.FULL_CLEARANCE_AUDIT).run("make it nicer") to preset),
        "a scenario, then Rev A" to (start.run("", CopilotScenarioId.FULL_CLEARANCE_AUDIT).then(revA) to drawn),
        "a scenario, then Rev B" to (start.run("", CopilotScenarioId.FULL_CLEARANCE_AUDIT).then(SpatialAction.ToggleDesignVariant) to drawn),
        "a scenario, then reset" to (start.run("", CopilotScenarioId.FULL_CLEARANCE_AUDIT).then(SpatialAction.ResetWorkspace) to drawn),
        "a scenario, then the fifth one" to
            (start.run("", CopilotScenarioId.FULL_CLEARANCE_AUDIT).run("", CopilotScenarioId.NOMINAL_STAGE_RESET) to drawn),
        "the fifth scenario, on a stage already in order" to (start.run("", CopilotScenarioId.NOMINAL_STAGE_RESET) to drawn),
        "a typed view, taken back by hand, then the fifth scenario" to
            (start.run("explode 20%").then(SpatialAction.SetExplodeFactor(0f)).run("", CopilotScenarioId.NOMINAL_STAGE_RESET) to drawn),
        "a typed view, then Rev A" to (start.run("Rotate 5").then(revA) to drawn),
        "a typed view, then words that reset" to (start.run("Rotate 5").run("reset") to drawn),
        "ALPHA approved" to (start.ask("diagnose case ALPHA").apply() to computed),
        "ALPHA approved, then a typed view" to (start.ask("diagnose case ALPHA").apply().run("Rotate 5") to computed),
        "ALPHA approved, then a scenario" to (start.ask("diagnose case ALPHA").apply().run("", CopilotScenarioId.FULL_CLEARANCE_AUDIT) to preset),
        "ALPHA approved, then a typed view, then Rev A" to (start.ask("diagnose case ALPHA").apply().run("Rotate 5").then(revA) to drawn),
        "ALPHA approved, then Rev A" to (start.ask("diagnose case ALPHA").apply().then(revA) to drawn),
        "ALPHA approved, then reset" to (start.ask("diagnose case ALPHA").apply().then(SpatialAction.ResetWorkspace) to drawn),
        "Gemini's plan" to (start.gemini("REC-1").apply() to live),
        "Gemini's plan, then a typed view" to (start.gemini("REC-1").apply().run("Rotate 5") to live),
        "Gemini's plan, then a typed view, then Rev A" to (start.gemini("REC-1").apply().run("Rotate 5").then(revA) to drawn),
        "Gemini's plan, then Rev A" to (start.gemini("REC-1").apply().then(revA) to drawn),
        "Gemini's plan, then Rev B" to (start.gemini("REC-1").apply().then(SpatialAction.ToggleDesignVariant) to drawn),
        "Gemini's plan, then reset" to (start.gemini("REC-1").apply().then(SpatialAction.ResetWorkspace) to drawn)
    )

    @Test
    fun theModeSaysWhoMadeWhatIsOnTheTable() {
        for ((name, expected) in states) assertEquals(name, expected.second, mode(expected.first))
    }

    @Test
    fun aProposalThatIsNotAppliedLeavesNothingBehind() {
        val questions: Map<String, (SpatialSpecState) -> SpatialSpecState> = mapOf(
            "ALPHA" to { s -> s.ask("diagnose case ALPHA") },
            "BETA" to { s -> s.ask("diagnose case BETA") },
            "+5 mm TEST" to { s -> s.ask("diagnose case ALPHA target +5 mm") },
            "This layout" to { s -> s.ask(OfflineLayoutPrompts.THIS_LAYOUT) },
            "Gemini, accepted" to { s -> s.gemini("REC-1") },
            "Gemini, refused" to { s -> s.gemini("REC-3") }
        )
        for ((name, expected) in states) for ((question, ask) in questions) {
            val open = ask(expected.first)
            assertTrue("$name, $question", open.pendingProposal != null)
            // An open proposal says who made it.
            val maker = if (question.startsWith("Gemini")) live.on else computed.on
            assertEquals("$name, $question", maker, mode(open).on)
            assertEquals("$name, $question", maker, mode(open).off)
            assertEquals("$name, $question: nothing is applied yet", expected.second.card, mode(open).card)
            assertEquals("$name, $question, closed", expected.second, mode(open.then(SpatialAction.DismissCopilotProposal)))
            assertEquals("$name, $question, closed by a slide", expected.second, mode(open.then(SpatialAction.RotateTurntable(5f))))
        }
    }
}
