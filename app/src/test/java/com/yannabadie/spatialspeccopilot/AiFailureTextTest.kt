package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AiFailureTextTest {

    @Test
    fun everyRelayErrorHasItsMessage() {
        val expected = mapOf(
            AiFailure.NoNetwork to "Gemini unavailable — no network. Nothing was changed.",
            AiFailure.ServiceUnreachable to "Gemini unavailable — service unreachable.",
            AiFailure.QuotaDay to "Gemini unavailable — today's demo quota is used up.",
            AiFailure.QuotaTotal to "Gemini unavailable — the demo quota is used up.",
            AiFailure.TimedOutServer to "Gemini unavailable — timed out after 35 s.",
            AiFailure.TimedOutClient to "Gemini unavailable — timed out after 55 s.",
            AiFailure.InvalidProposal to "Gemini proposal failed validation — discarded.",
            AiFailure.Cancelled to "Gemini request cancelled. Nothing was changed.",
            AiFailure.RateLimited(180) to "Too many requests — try again in 3 min.",
            AiFailure.BadJudgeCode to
                "Judge code not recognised. Clear it to use the public quota."
        )
        for ((failure, text) in expected) {
            assertEquals(text, failure.message)
        }
        assertEquals("Too many requests — try again in 4 min.", AiFailure.RateLimited(181).message)
        assertEquals("Too many requests — try again in 1 min.", AiFailure.RateLimited(1).message)
        for ((failure, text) in expected) {
            assertFalse("No failure may announce an automatic offline fallback: $failure", text.contains("fall"))
        }
    }
}
