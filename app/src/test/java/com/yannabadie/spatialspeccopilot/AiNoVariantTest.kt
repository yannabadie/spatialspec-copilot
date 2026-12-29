package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiNoVariantTest {

    private fun repoDir(): File {
        val candidates = listOf(File(".."), File("."))
        return candidates.first { File(it, "contracts/change-request-v1").isDirectory }
    }

    private fun filesUnder(dir: File, exclude: String? = null): List<File> =
        dir.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "json", "txt") }
            .filter { exclude == null || it.name != exclude }
            .toList()

    @Test
    fun setVariantIsAbsentFromContractAiSourcesAndRelay() {
        val repo = repoDir()
        val contractFiles = filesUnder(File(repo, "contracts/change-request-v1"), exclude = "canary_v1.json")
        assertTrue(contractFiles.isNotEmpty())
        for (file in contractFiles) {
            assertFalse(
                "SET_VARIANT found in ${file.path}",
                file.readText().contains("SET_VARIANT")
            )
        }
        val aiDir = File(repo, "app/src/main/java/com/yannabadie/spatialspeccopilot/copilot/ai")
        val aiFiles = filesUnder(aiDir)
        assertTrue(aiFiles.isNotEmpty())
        for (file in aiFiles) {
            val text = file.readText()
            assertFalse("SET_VARIANT found in ${file.path}", text.contains("SET_VARIANT"))
            assertFalse("SetDesignVariant found in ${file.path}", text.contains("SetDesignVariant"))
            assertFalse("ToggleDesignVariant found in ${file.path}", text.contains("ToggleDesignVariant"))
        }
        val relayDir = File(repo, "relay")
        if (relayDir.isDirectory) {
            // relay/tests/test_prompt.py pins the canary word list, which names the forbidden command.
            val relayFiles = relayDir.walkTopDown()
                .filter { it.isFile && it.extension in setOf("py", "json", "txt") }
                .filter { it.relativeTo(repo).invariantSeparatorsPath != "relay/tests/test_prompt.py" }
                .toList()
            assertTrue(relayFiles.isNotEmpty())
            for (file in relayFiles) {
                assertFalse("SET_VARIANT found in ${file.path}", file.readText().contains("SET_VARIANT"))
            }
        }
    }

    @Test
    fun applyingGeminiProposalKeepsOriginalRevAState() {
        val state = SpatialSpecState()
        val fixture = AiTestFixtures.case("REC-1", source = AiSource.RECORDED)
        val action = AiProposalBuilder.build(
            state,
            fixture.exchange,
            fixture.request,
            AiTestFixtures.verified(fixture)
        )
        assertEquals(DesignVariant.REV_A_BASELINE, state.designVariant)
        val proposal = action.proposal
        assertFalse(proposal.actions.any { it is SpatialAction.SetDesignVariant })
        assertFalse(proposal.actions.any { it is SpatialAction.ToggleDesignVariant })
        val proposed = SpatialSpecReducer.reduce(state, action)
        assertEquals(DesignVariant.REV_A_BASELINE, proposed.designVariant)
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(DesignVariant.REV_A_BASELINE, confirmed.designVariant)
        assertEquals("AI_CHANGE_REQUEST", confirmed.intentLog.first().intentId)
        assertTrue(confirmed.activeGeometryCaseId!!.startsWith("AI-REC-L2-"))
    }
}
