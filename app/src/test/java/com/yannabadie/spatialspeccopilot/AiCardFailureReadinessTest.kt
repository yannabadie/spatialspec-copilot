package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AiCardFailureReadinessTest {

    @Test
    fun failureKeepsCounterAndWhatWillBeSentVisible() {
        val readiness = AiCardText.askReadiness(
            SpatialSpecState(),
            AiSession(phase = AiPhase.READY),
            "Give the avionics bay at least 45 mm of lateral clearance from the core.",
            isPlanning = false,
            liveAvailable = true
        )
        val failed = AiCardText.readyCardText(readiness, AiFailure.ServiceUnreachable)
        assertEquals("Gemini unavailable — service unreachable.", failed.failureMessage)
        assertEquals("72/200", failed.counter)
        assertNull(failed.stopReason)
        assertNotNull(failed.requestJson)
        assertEquals(readiness.requestJson, failed.requestJson)
    }

    @Test
    fun failureKeepsStopReasonVisible() {
        val stopped = AiCardText.askReadiness(
            SpatialSpecState(),
            AiSession(phase = AiPhase.READY),
            "Get at least 45 to 50 mm between the bay and the core.",
            isPlanning = false,
            liveAvailable = true
        )
        val failed = AiCardText.readyCardText(stopped, AiFailure.NoNetwork)
        assertEquals("Gemini unavailable — no network. Nothing was changed.", failed.failureMessage)
        assertEquals(stopped.counter, failed.counter)
        assertEquals(AiCardText.STOP_REASON, failed.stopReason)
        assertNull(failed.requestJson)
    }

    @Test
    fun cardAlwaysRendersReadinessOutsideFailureBranch() {
        val repo = listOf(File(".."), File(".")).first { File(it, "app/src/main").isDirectory }
        val card = File(
            repo,
            "app/src/main/java/com/yannabadie/spatialspeccopilot/content/AiCopilotCard.kt"
        ).readText()
        assertTrue(card.contains("AiCardText.readyCardText("))
        assertTrue(card.contains("ready.counter"))
        assertTrue(card.contains("ready.stopReason"))
        assertTrue(card.contains("ready.requestJson"))
        assertFalse(card.contains("text = readiness.counter"))
    }
}
