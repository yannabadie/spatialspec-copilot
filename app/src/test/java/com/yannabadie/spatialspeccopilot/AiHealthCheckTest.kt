package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRelayResult
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRelayTransport
import com.yannabadie.spatialspeccopilot.copilot.ai.AI_HEALTH_TIMEOUT_MS
import com.yannabadie.spatialspeccopilot.copilot.ai.HttpsAiRelayTransport
import com.yannabadie.spatialspeccopilot.copilot.ai.runHealthCheck
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AiHealthCheckTest {

    private class FakeHealthTransport(
        private val healthResponse: suspend () -> AiFailure?
    ) : AiRelayTransport {
        override suspend fun propose(requestJson: String, judgeCode: String?): AiRelayResult =
            AiRelayResult.Failure(AiFailure.ServiceUnreachable)

        override suspend fun health(): AiFailure? = healthResponse()
    }

    @Test
    fun healthyNullResultIsSuccess() = runBlocking {
        val transport = FakeHealthTransport { null }
        assertNull(runHealthCheck(transport, judgeCodePresent = false, timeoutMs = 1_000L))
        assertNull(runHealthCheck(transport, judgeCodePresent = true, timeoutMs = 1_000L))
    }

    @Test
    fun timeoutIsServiceUnreachableNotHealthy() = runBlocking {
        val transport = FakeHealthTransport {
            delay(1_000L)
            null
        }
        val startedAt = System.nanoTime()
        val failure = runHealthCheck(transport, judgeCodePresent = false, timeoutMs = 150L)
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
        assertEquals(AiFailure.ServiceUnreachable, failure)
        assertTrue("health timeout must return promptly, took $elapsedMs ms", elapsedMs < 800L)
    }

    /** One hour without a visitor: the relay answered in 11.5 s, and the app used to give up at 10 s. */
    @Test
    fun theCheckOutlastsTheStartOfASleepingRelay() {
        val measuredStartMs = 11_500L
        assertTrue("$AI_HEALTH_TIMEOUT_MS ms", AI_HEALTH_TIMEOUT_MS >= 3 * measuredStartMs)
        assertTrue("the transport must not cut it short", AI_HEALTH_TIMEOUT_MS < HttpsAiRelayTransport.TOTAL_TIMEOUT_MS)
        assertTrue(AI_HEALTH_TIMEOUT_MS < HttpsAiRelayTransport.READ_TIMEOUT_MS)
    }

    /** A press on `Ask the AI` can wake the relay: its start and the 35 s it gives the model must both fit, with some room. */
    @Test
    fun aQuestionOutlastsASleepingRelayAndTheTimeItGivesTheModel() {
        assertTrue(HttpsAiRelayTransport.TOTAL_TIMEOUT_MS >= 11_500L + 35_000L + 5_000L)
        assertEquals(HttpsAiRelayTransport.TOTAL_TIMEOUT_MS, HttpsAiRelayTransport.READ_TIMEOUT_MS.toLong())
    }

    @Test
    fun quotasWithoutJudgeCodeAreErrors() = runBlocking {
        assertEquals(
            AiFailure.QuotaDay,
            runHealthCheck(FakeHealthTransport { AiFailure.QuotaDay }, false, 1_000L)
        )
        assertEquals(
            AiFailure.QuotaTotal,
            runHealthCheck(FakeHealthTransport { AiFailure.QuotaTotal }, false, 1_000L)
        )
    }

    @Test
    fun quotasWithJudgeCodeAreIgnored() = runBlocking {
        assertNull(runHealthCheck(FakeHealthTransport { AiFailure.QuotaDay }, true, 1_000L))
        assertNull(runHealthCheck(FakeHealthTransport { AiFailure.QuotaTotal }, true, 1_000L))
    }

    @Test
    fun serviceUnreachableWithJudgeCodeStaysAnError() = runBlocking {
        assertEquals(
            AiFailure.ServiceUnreachable,
            runHealthCheck(FakeHealthTransport { AiFailure.ServiceUnreachable }, true, 1_000L)
        )
        assertEquals(
            AiFailure.ServiceUnreachable,
            runHealthCheck(FakeHealthTransport { AiFailure.ServiceUnreachable }, false, 1_000L)
        )
    }

    @Test
    fun otherFailuresAndExceptionsAreServiceUnreachableOrPreserved() = runBlocking {
        assertEquals(
            AiFailure.NoNetwork,
            runHealthCheck(FakeHealthTransport { AiFailure.NoNetwork }, true, 1_000L)
        )
        assertEquals(
            AiFailure.ServiceUnreachable,
            runHealthCheck(FakeHealthTransport { throw IOException("boom") }, true, 1_000L)
        )
        assertEquals(
            AiFailure.ServiceUnreachable,
            runHealthCheck(
                FakeHealthTransport {
                    delay(40L)
                    AiFailure.ServiceUnreachable
                },
                true,
                1_000L
            )
        )
    }
}
