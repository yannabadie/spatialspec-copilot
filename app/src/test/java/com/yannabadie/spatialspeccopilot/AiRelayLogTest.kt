package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRelayLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AiRelayLogTest {

    @Test
    fun formatsTheSpecExampleLineExactly() {
        val line = AiRelayLog.line(
            attempt = 3,
            outcome = "OK",
            http = 200,
            elapsedMs = 16840L,
            requestId = "b1f7c9e2a4d84c0f9a3e5d6c7b8a9f01",
            verdict = "VERIFIED"
        )
        assertEquals(
            "AI_RELAY attempt=3 outcome=OK http=200 ms=16840 request=b1f7c9e2 verdict=VERIFIED",
            line
        )
    }

    @Test
    fun failureLineHasNumericHttpAndSafePlaceholders() {
        val line = AiRelayLog.line(
            attempt = 1,
            outcome = AiRelayLog.outcome(AiFailure.NoNetwork),
            http = null,
            elapsedMs = 12L,
            requestId = null,
            verdict = null
        )
        assertEquals(
            "AI_RELAY attempt=1 outcome=NO_NETWORK http=0 ms=12 request=none verdict=none",
            line
        )
        assertTrue(line.startsWith("AI_RELAY attempt=1 outcome=NO_NETWORK"))
    }

    @Test
    fun injectedSensitiveTextNeverReachesTheLogLine() {
        val line = AiRelayLog.line(
            attempt = 2,
            outcome = "OK\nJUDGE-SECRET",
            http = 200,
            elapsedMs = 5L,
            requestId = "b1f7\nJUDGE-SECRET 10.0.0.1",
            verdict = "VERIFIED\nCheck this sentence"
        )
        assertFalse(line.contains("SECRET"))
        assertFalse(line.contains("10.0.0.1"))
        assertFalse(line.contains("sentence"))
        assertFalse(line.contains("\n"))
        assertEquals("AI_RELAY attempt=2 outcome=UNKNOWN http=200 ms=5 request=none verdict=none", line)
    }

    @Test
    fun everyFailureOutcomeIsMapped() {
        val expected = mapOf(
            AiFailure.NoNetwork to "NO_NETWORK",
            AiFailure.ServiceUnreachable to "SERVICE_UNREACHABLE",
            AiFailure.ServiceUnreachableDate to "SERVICE_UNREACHABLE_DATE",
            AiFailure.QuotaDay to "QUOTA_DAY",
            AiFailure.QuotaTotal to "QUOTA_TOTAL",
            AiFailure.TimedOutServer to "TIMED_OUT_SERVER",
            AiFailure.TimedOutClient to "TIMED_OUT_CLIENT",
            AiFailure.InvalidProposal to "INVALID_PROPOSAL",
            AiFailure.Cancelled to "CANCELLED",
            AiFailure.RateLimited(120) to "RATE_LIMITED",
            AiFailure.BadJudgeCode to "BAD_JUDGE_CODE"
        )
        for ((failure, outcome) in expected) {
            assertEquals(outcome, AiRelayLog.outcome(failure))
        }
    }

    @Test
    fun homeStageEmitsTheRelayLogLine() {
        val repo = listOf(File(".."), File(".")).first { File(it, "app/src/main").isDirectory }
        val home = File(
            repo,
            "app/src/main/java/com/yannabadie/spatialspeccopilot/content/HomeStage.kt"
        ).readText()
        assertTrue(home.contains("AiRelayLog.line("))
        assertTrue(home.contains("AI_RELAY") || home.contains("AiRelayLog.outcome("))
    }
}
