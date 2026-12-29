package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiAskStart
import com.yannabadie.spatialspeccopilot.copilot.ai.AiEvent
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRelayResult
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRelayTransport
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.OfflineComparison
import com.yannabadie.spatialspeccopilot.copilot.ai.message
import com.yannabadie.spatialspeccopilot.copilot.ai.reduceAiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.sendAiAsk
import com.yannabadie.spatialspeccopilot.copilot.ai.startAiAsk
import com.yannabadie.spatialspeccopilot.model.AiExchange
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSessionTest {

    private class CountingTransport(
        private val answer: AiRelayResult
    ) : AiRelayTransport {
        var proposeCalls: Int = 0
        var healthCalls: Int = 0

        override suspend fun propose(requestJson: String, judgeCode: String?): AiRelayResult {
            proposeCalls += 1
            return answer
        }

        override suspend fun health(): AiFailure? {
            healthCalls += 1
            return null
        }
    }

    private fun exchange(): AiExchange = AiTestFixtures.case("REC-1").exchange

    private suspend fun tryAsk(
        session: AiSession,
        transport: AiRelayTransport,
        nowMs: Long = 1_000L
    ): AiSession = when (val start = startAiAsk(session, AiEvent.AskPressed("{\"probe\":true}", nowMs))) {
        is AiAskStart.NotSent -> start.session
        is AiAskStart.Send -> {
            val (next, result) = sendAiAsk(start, transport)
            assertNotNull(result)
            next
        }
    }

    @Test
    fun offByDefault() {
        val session = AiSession()
        assertEquals(AiPhase.OFF, session.phase)
        assertEquals(DesignLevel.BRACKET_ONLY, session.level)
        assertNull(session.judgeCode)
        assertEquals(0, session.attempt)
        assertEquals(0L, session.startedAtMs)
        assertNull(session.failure)
        assertNull(session.exchange)
        assertNull(session.comparison)

        val quiet = listOf(
            AiEvent.AskPressed("{}", 5L),
            AiEvent.Answered(0, exchange()),
            AiEvent.Failed(0, AiFailure.ServiceUnreachable),
            AiEvent.ServiceChecked(AiFailure.NoNetwork),
            AiEvent.Interrupted,
            AiEvent.ConsentGiven,
            AiEvent.ConsentDeclined
        )
        for (event in quiet) {
            val next = reduceAiSession(session, event)
            assertEquals("Event $event must not wake an off session", session, next)
        }
    }

    @Test
    fun noCallWithoutConsentAndPress() = runBlocking {
        val transport = CountingTransport(AiRelayResult.Answer(exchange().envelope))
        var session = AiSession()

        // Press while off: no request leaves.
        session = tryAsk(session, transport)
        assertEquals(0, transport.proposeCalls)
        assertEquals(0, transport.healthCalls)

        // Turn on asks for consent; still no request leaves.
        session = reduceAiSession(session, AiEvent.TurnOnPressed)
        assertEquals(AiPhase.ASKING_CONSENT, session.phase)
        session = tryAsk(session, transport)
        assertEquals(0, transport.proposeCalls)

        // Declining returns to off.
        assertEquals(
            AiPhase.OFF,
            reduceAiSession(session, AiEvent.ConsentDeclined).phase
        )
        session = reduceAiSession(session, AiEvent.TurnOnPressed)

        // Consent alone does not send a request.
        session = reduceAiSession(session, AiEvent.ConsentGiven)
        assertEquals(AiPhase.READY, session.phase)
        assertEquals(0, transport.proposeCalls)
        assertEquals(0, transport.healthCalls)

        // Consent and one press send exactly one request.
        val waiting = tryAsk(session, transport)
        assertEquals(1, transport.proposeCalls)
        assertEquals(AiPhase.WAITING, waiting.phase)
        assertEquals(1, waiting.attempt)
        assertEquals(1_000L, waiting.startedAtMs)

        // Two rapid presses still make one request.
        val secondPress = startAiAsk(waiting, AiEvent.AskPressed("{}", 1_100L))
        assertTrue(secondPress is AiAskStart.NotSent)
        assertEquals(waiting, (secondPress as AiAskStart.NotSent).session)
        assertEquals(1, transport.proposeCalls)
    }

    @Test
    fun failureChangesNothing() {
        val state = SpatialSpecState()
        var session = AiSession(phase = AiPhase.READY)
        session = (startAiAsk(session, AiEvent.AskPressed("{}", 2_000L)) as AiAskStart.Send).session
        assertEquals(AiPhase.WAITING, session.phase)
        val failed = reduceAiSession(
            session,
            AiEvent.Failed(session.attempt, AiFailure.ServiceUnreachable)
        )
        assertEquals(AiPhase.READY, failed.phase)
        assertEquals(AiFailure.ServiceUnreachable, failed.failure)
        assertNull(failed.exchange)
        assertEquals(session.attempt, failed.attempt)
        assertFalse("A failure never selects an offline proposal", failed.failure is AiFailure.InvalidProposal)
        assertEquals(SpatialSpecState(), state)
        assertEquals(
            "Gemini unavailable — service unreachable.",
            failed.failure?.message
        )
    }

    @Test
    fun timeoutChangesNothing() {
        var session = AiSession(phase = AiPhase.READY)
        session = (startAiAsk(session, AiEvent.AskPressed("{}", 3_000L)) as AiAskStart.Send).session
        val attempt = session.attempt
        val timedOut = reduceAiSession(session, AiEvent.Failed(attempt, AiFailure.TimedOutClient))
        assertEquals(AiPhase.READY, timedOut.phase)
        assertEquals(AiFailure.TimedOutClient, timedOut.failure)
        assertNull(timedOut.exchange)
        assertNull(timedOut.comparison)
        assertEquals(attempt, timedOut.attempt)
        assertEquals(3_000L, timedOut.startedAtMs)
    }

    @Test
    fun lateAnswerIsIgnored() {
        val exh = exchange()
        var session = AiSession(phase = AiPhase.READY)
        session = (startAiAsk(session, AiEvent.AskPressed("{}", 4_000L)) as AiAskStart.Send).session
        assertEquals(AiPhase.WAITING, session.phase)
        assertEquals(1, session.attempt)

        // Stale attempt while still waiting changes nothing.
        val stale = reduceAiSession(session, AiEvent.Answered(0, exh))
        assertEquals(session, stale)
        assertEquals(session, reduceAiSession(session, AiEvent.Failed(0, AiFailure.NoNetwork)))

        // Cancel interrupts the wait and reports Cancelled.
        val interrupted = reduceAiSession(session, AiEvent.Interrupted)
        assertEquals(AiPhase.READY, interrupted.phase)
        assertEquals(AiFailure.Cancelled, interrupted.failure)
        assertNull(interrupted.exchange)

        // A late answer or failure after cancellation changes nothing.
        assertEquals(interrupted, reduceAiSession(interrupted, AiEvent.Answered(1, exh)))
        assertEquals(interrupted, reduceAiSession(interrupted, AiEvent.Failed(1, AiFailure.NoNetwork)))

        // A second ask starts attempt 2; attempt 1 stays ignored.
        val second = startAiAsk(interrupted, AiEvent.AskPressed("{}", 4_500L)) as AiAskStart.Send
        assertEquals(2, second.session.attempt)
        assertEquals(AiPhase.WAITING, second.session.phase)
        assertEquals(second.session, reduceAiSession(second.session, AiEvent.Answered(1, exh)))

        // The current attempt is accepted and returns to READY with its exchange.
        val accepted = reduceAiSession(second.session, AiEvent.Answered(2, exh))
        assertEquals(AiPhase.READY, accepted.phase)
        assertNull(accepted.failure)
        assertEquals(exh, accepted.exchange)
        assertEquals(second.session, reduceAiSession(second.session, AiEvent.Answered(3, exh)))
    }

    @Test
    fun levelsJudgeCodeConsentAndComparisonFollowTheSessionRules() {
        var session = AiSession()
        session = reduceAiSession(session, AiEvent.TurnOnPressed)
        session = reduceAiSession(session, AiEvent.ConsentGiven)
        assertEquals(AiPhase.READY, session.phase)
        session = reduceAiSession(session, AiEvent.LevelChosen(DesignLevel.ALLOW_REDESIGN))
        assertEquals(DesignLevel.ALLOW_REDESIGN, session.level)
        session = reduceAiSession(session, AiEvent.JudgeCodeSaved("  team-code  "))
        assertEquals("team-code", session.judgeCode)
        session = reduceAiSession(session, AiEvent.JudgeCodeSaved("   "))
        assertNull(session.judgeCode)

        val comparison = OfflineComparison(
            offlineLines = listOf("Clearance envelopes on", "Geometry changed: no"),
            geminiLines = emptyList()
        )
        session = reduceAiSession(session, AiEvent.Compared(comparison))
        assertEquals(comparison, session.comparison)

        // Level cannot change while waiting; the check made by `Turn on` may set a failure without leaving READY.
        session = (startAiAsk(session, AiEvent.AskPressed("{}", 7_000L)) as AiAskStart.Send).session
        assertEquals(
            session,
            reduceAiSession(session, AiEvent.LevelChosen(DesignLevel.BRACKET_ONLY))
        )
        val interrupted = reduceAiSession(session, AiEvent.Interrupted)
        val serviceChecked = reduceAiSession(
            interrupted.copy(serviceCheckPending = true),
            AiEvent.ServiceChecked(AiFailure.QuotaDay)
        )
        assertEquals(AiPhase.READY, serviceChecked.phase)
        assertEquals(AiFailure.QuotaDay, serviceChecked.failure)
        val cleared = reduceAiSession(interrupted.copy(serviceCheckPending = true), AiEvent.ServiceChecked(null))
        assertEquals(AiPhase.READY, cleared.phase)
        assertNull(cleared.failure)

        // Turning off clears transient data and returns to OFF.
        val off = reduceAiSession(serviceChecked, AiEvent.TurnedOff)
        assertEquals(AiPhase.OFF, off.phase)
        assertNull(off.failure)
        assertNull(off.exchange)
        assertNull(off.comparison)
        assertEquals(DesignLevel.ALLOW_REDESIGN, off.level)

        // Recorded replay works while off, keeping OFF phase and setting the exchange.
        val recorded = reduceAiSession(off, AiEvent.RecordedChosen(exchange()))
        assertEquals(AiPhase.OFF, recorded.phase)
        assertEquals(exchange(), recorded.exchange)
        assertNull(recorded.failure)
    }

    @Test
    fun aLateServiceCheckNeverReplacesWhatCameAfterIt() {
        val on = reduceAiSession(AiSession(phase = AiPhase.ASKING_CONSENT), AiEvent.ConsentGiven)
        val waiting = reduceAiSession(on, AiEvent.AskPressed("{}", 1_000L))
        val moments = mapOf(
            "cancelled" to reduceAiSession(waiting, AiEvent.Interrupted),
            "refused" to reduceAiSession(waiting, AiEvent.Failed(waiting.attempt, AiFailure.RateLimited(120))),
            "answered" to reduceAiSession(waiting, AiEvent.Answered(waiting.attempt, exchange())),
            "judge code saved" to reduceAiSession(on, AiEvent.JudgeCodeSaved("team-code"))
        )
        for ((moment, session) in moments) {
            for (late in listOf(null, AiFailure.ServiceUnreachable, AiFailure.QuotaDay)) {
                assertEquals("$moment, late check: $late", session, reduceAiSession(session, AiEvent.ServiceChecked(late)))
            }
        }

        // Nothing was asked or saved since `Turn on`: the check says what it found.
        assertEquals(AiFailure.QuotaDay, reduceAiSession(on, AiEvent.ServiceChecked(AiFailure.QuotaDay)).failure)
    }

    @Test
    fun aComparisonThatEndsOnceGeminiIsOffWritesNothing() {
        val comparison = OfflineComparison(offlineLines = listOf("Geometry changed: no"))
        val on = AiSession(phase = AiPhase.READY)
        assertEquals(comparison, reduceAiSession(on, AiEvent.Compared(comparison)).comparison)
        val off = reduceAiSession(on, AiEvent.TurnedOff)
        assertEquals(off, reduceAiSession(off, AiEvent.Compared(comparison)))
        val asking = reduceAiSession(off, AiEvent.TurnOnPressed)
        assertEquals(asking, reduceAiSession(asking, AiEvent.Compared(comparison)))
    }

    // GPT's review of 26 December, point 8.
    @Test
    fun cancellingANewQuestionDoesNotRestoreAnOldComparison() {
        val ready = AiSession(phase = AiPhase.READY, comparison = OfflineComparison(geminiLines = listOf("VERIFIED")))
        val waiting = reduceAiSession(ready, AiEvent.AskPressed("{}", 1L))
        val cancelled = reduceAiSession(waiting, AiEvent.Interrupted)
        assertNull(cancelled.comparison)
    }
}
