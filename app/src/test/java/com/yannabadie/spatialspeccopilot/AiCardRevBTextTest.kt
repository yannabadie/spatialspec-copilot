package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AiCardRevBTextTest {

    @Test
    fun revBShowsExactSwitchToRevATextAndDisablesAsk() {
        val expected =
            "Switch to Rev A to ask Gemini. Its proposals start from the original layout."
        assertEquals(expected, AiCardText.REV_B_NOTICE)

        val revA = AiCardText.askReadiness(
            state = SpatialSpecState(),
            session = AiSession(phase = AiPhase.READY),
            draft = "Give the avionics bay at least 45 mm of lateral clearance.",
            isPlanning = false,
            liveAvailable = true
        )
        assertNull(revA.revBNotice)
        assertTrue(revA.enabled)

        val revB = AiCardText.askReadiness(
            state = SpatialSpecState(designVariant = DesignVariant.REV_B_MITIGATED),
            session = AiSession(phase = AiPhase.READY),
            draft = "Give the avionics bay at least 45 mm of lateral clearance.",
            isPlanning = false,
            liveAvailable = true
        )
        assertEquals(expected, revB.revBNotice)
        assertFalse(revB.enabled)
    }

    /** With Rev B chosen, a press on a recorded answer did nothing, without a word. */
    @Test
    fun aRecordedAnswerThatCannotBeReplayedSaysWhy() {
        val revA = SpatialSpecState()
        val revB = SpatialSpecState(designVariant = DesignVariant.REV_B_MITIGATED)
        for (state in listOf(revA, revB)) for (id in listOf("REC-1", "REC-2", "REC-3")) {
            val closed = AiTestFixtures.recorded(id).replay(state) == null
            assertEquals("$id, ${state.designVariant}", closed, AiCardText.recordedNotice(state) != null)
        }
        assertEquals("Switch to Rev A to replay it. Recorded answers start from the original layout.", AiCardText.recordedNotice(revB))
    }

    @Test
    fun cardRendersRevBNotice() {
        val repo = listOf(File(".."), File(".")).first { File(it, "app/src/main").isDirectory }
        val card = File(
            repo,
            "app/src/main/java/com/yannabadie/spatialspeccopilot/content/AiCopilotCard.kt"
        ).readText()
        assertTrue(card.contains("revBNotice"))
        assertTrue(card.contains("recordedNotice"))
    }
}
