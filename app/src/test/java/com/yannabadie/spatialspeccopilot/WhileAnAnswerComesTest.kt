package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.copilot.ai.AiEvent
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.message
import com.yannabadie.spatialspeccopilot.copilot.ai.reduceAiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.takesSentences
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** While an answer is on its way, `ALPHA` or a suggestion looked ready, did nothing, and the suggestion replaced the sentence being asked. */
class WhileAnAnswerComesTest {
    private fun source(name: String): String = listOf("src/main/java", "app/src/main/java")
        .map { File("$it/com/yannabadie/spatialspeccopilot/content/$name") }.first { it.isFile }.readText()

    /** The calls of [names] in [text], with their arguments and what they show. */
    private fun calls(text: String, vararg names: String): List<String> = Regex("\\b(${names.joinToString("|")})\\(").findAll(text).map { call ->
        var depth = 0
        val end = (call.range.last until text.length).first { at ->
            if (text[at] == '(') depth++
            if (text[at] == ')') depth--
            depth == 0
        }
        text.substring(call.range.first, end + 1)
    }.toList()

    @Test
    fun thePanelTakesASentenceUnlessAnAnswerIsOnItsWay() {
        for (phase in AiPhase.entries) for (planning in listOf(false, true)) {
            val free = !planning && phase != AiPhase.WAITING
            assertEquals("$phase, planning: $planning", free, AiSession(phase = phase).takesSentences(planning))
        }
    }

    @Test
    fun everyButtonThatRunsASentenceIsGreyMeanwhile() {
        val panel = source("SpatialPanels.kt").substringAfter("fun CopilotPanel(").substringBefore("\n@Composable")
        val buttons = calls(panel, "Button", "ToggleButton", "ToggleableChip", "ScenarioPromptRow")
        val run = buttons.filter { "submitFreePrompt(" in it || "onRunScenario(" in it }
        assertTrue("${run.size} buttons", run.size >= 13)
        // The button beside the field has the rule of what it sends, `GeminiOffTest.theButtonBesideTheFieldIsGreyWhenItCanDoNothing`.
        for (button in run) assertTrue(button, Regex("enabled = [^\n]*(takesSentence|fieldButtonIsActive\\()").containsMatchIn(button))
        assertEquals("one button asks Gemini", 1, buttons.count { "AiCardEvent.AskPressed(" in it })
        // The answer is about the table as it was when it was asked: nothing else goes on it meanwhile.
        val apply = buttons.filter { "SpatialAction.ConfirmCopilotProposal" in it }
        assertEquals(1, apply.size)
        assertTrue(apply.single(), "enabled = takesSentence" in apply.single())
        val row = source("SpatialPanels.kt").substringAfter("private fun ScenarioPromptRow(").substringBefore("\n@Composable")
        assertTrue("a scenario that cannot run is grey too", Regex("alpha\\(if \\(enabled\\)").containsMatchIn(row))
        // The keyboard and the stage follow the same rule, and a suggestion leaves the sentence alone.
        assertTrue(panel.substringAfter("val submitFreePrompt").substringBefore("onRunPrompt(trimmed)").contains("takesSentence"))
        assertTrue(panel.substringBefore("onPromptDraft(fullPrompt)").substringAfterLast("onClick = {").contains("takesSentence"))
        assertTrue(source("HomeStage.kt").substringAfter("val runCopilotPrompt").substringBefore("return@runPrompt").contains("takesSentences(isPlanning)"))
    }

    /** Whatever refuses an answer, the card has a line for it: with Rev B on the table, it said `REJECTED` and nothing else. */
    @Test
    fun aRefusedAnswerAlwaysSaysWhy() {
        val tables = mapOf("oval" to G4Fixtures.livingSeated(), "small" to G4Fixtures.bedroomSeated(), "in the air" to SpatialSpecState())
        var refused = 0
        var revB = 0
        for ((table, seated) in tables) for (variant in DesignVariant.entries) {
            val state = SpatialSpecReducer.reduce(seated, SpatialAction.SetDesignVariant(variant))
            for (id in AiTestFixtures.caseIds) {
                val answer = AiTestFixtures.case(id)
                val proposal = AiProposalBuilder.build(state, answer.exchange, answer.request, AiTestFixtures.verified(answer)).proposal
                if (proposal.ai!!.verdict != AiVerdict.REJECTED) continue
                refused++
                val why = AiCardText.refusalLines(proposal).map { it.text }
                assertTrue("$table, $variant, $id", why.isNotEmpty())
                // The small table, too small for the whole module, keeps Rev A.
                assertEquals("$table, $id: $why", state.designVariant == DesignVariant.REV_B_MITIGATED, AiCardText.REV_B_NOTICE in why)
                if (AiCardText.REV_B_NOTICE in why) {
                    revB++
                    assertNull("$table, $id", AiCardText.disagreementLine(proposal))
                }
            }
        }
        assertTrue("$refused refusals", refused > 30)
        assertEquals("every answer is refused with Rev B, on the table and in the air", 2 * AiTestFixtures.caseIds.size, revB)
    }

    /** Rev B chosen during an answer stops it. The card says so, and what to do. */
    @Test
    fun revBChosenDuringAnAnswerStopsItAndSaysWhatToDo() {
        val waiting = AiSession(phase = AiPhase.WAITING, attempt = 1)
        val stopped = reduceAiSession(waiting, AiEvent.Interrupted)
        val revB = SpatialSpecReducer.reduce(G4Fixtures.livingSeated(), SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED))
        val readiness = AiCardText.askReadiness(revB, stopped, "Give the avionics bay at least 45 mm of lateral clearance.", isPlanning = false, liveAvailable = true)
        val card = AiCardText.readyCardText(readiness, stopped.failure)
        assertEquals("Gemini request cancelled. Nothing was changed.", card.failureMessage)
        assertEquals(AiCardText.REV_B_NOTICE, card.revBNotice)
        val stage = source("HomeStage.kt").substringAfter("val dispatch: (SpatialAction) -> Unit").substringBefore("SpatialSpecReducer.reduce(previous")
        assertTrue("every way to Rev B passes there", Regex("revBSwitched\\) \\{\\s+interruptAi\\(\\)").containsMatchIn(stage))
        assertEquals("Gemini request cancelled. Nothing was changed.", stopped.failure!!.message)
    }
}
