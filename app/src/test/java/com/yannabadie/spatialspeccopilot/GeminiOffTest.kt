package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardEvent
import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.content.GeminiSwitch
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiAskStart
import com.yannabadie.spatialspeccopilot.copilot.ai.AiEvent
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRelayResult
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRelayTransport
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.ConsentGate
import com.yannabadie.spatialspeccopilot.copilot.ai.LengthKind
import com.yannabadie.spatialspeccopilot.copilot.ai.LengthParse
import com.yannabadie.spatialspeccopilot.copilot.ai.OfflineComparison
import com.yannabadie.spatialspeccopilot.copilot.ai.SentenceLengths
import com.yannabadie.spatialspeccopilot.copilot.ai.geminiIsOn
import com.yannabadie.spatialspeccopilot.copilot.ai.message
import com.yannabadie.spatialspeccopilot.copilot.ai.reduceAiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.runHealthCheck
import com.yannabadie.spatialspeccopilot.copilot.ai.sendAiAsk
import com.yannabadie.spatialspeccopilot.copilot.ai.startAiAsk
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gemini is turned off where it was turned on, in one press, at any moment, and nothing leaves the headset afterwards. */
class GeminiOffTest {

    /** The relay as seen from the headset: everything that reaches it has left the headset. */
    private class Outside : AiRelayTransport {
        val left = mutableListOf<String>()

        override suspend fun propose(requestJson: String, judgeCode: String?): AiRelayResult {
            left += "question $requestJson"
            return AiRelayResult.Answer(AiTestFixtures.case("REC-1").exchange.envelope)
        }

        override suspend fun health(): AiFailure? {
            left += "check"
            return null
        }
    }

    private val turnOff = GeminiSwitch("GEMINI ON", "Turn off the AI", AiCardEvent.TurnedOff)

    @Test
    fun turnOffStandsWhereTurnOnStood() {
        assertEquals(
            GeminiSwitch("OFFLINE · computed on device", "Turn on the AI", AiCardEvent.TurnOnPressed),
            AiCardText.geminiSwitch(AiSession(phase = AiPhase.OFF), liveAvailable = true)
        )
        assertEquals(turnOff, AiCardText.geminiSwitch(AiSession(phase = AiPhase.READY), liveAvailable = true))
        assertEquals(
            turnOff.copy(label = "LIVE · gemini-4-neon"),
            AiCardText.geminiSwitch(AiSession(phase = AiPhase.WAITING), liveAvailable = true)
        )

        // A build without a relay has nothing to turn on, and the consent text has its own two buttons.
        assertEquals(
            GeminiSwitch("OFFLINE · computed on device", null, null),
            AiCardText.geminiSwitch(AiSession(phase = AiPhase.OFF), liveAvailable = false)
        )
        assertNull(AiCardText.geminiSwitch(AiSession(phase = AiPhase.ASKING_CONSENT), liveAvailable = true))
    }

    /** « GEMINI ON » stood above « Gemini unavailable — no network ». */
    @Test
    fun theBadgesAgreeWithTheReasonWrittenUnderThem() {
        val state = AiTestFixtures.seatedState()
        val failures = listOf(
            AiFailure.NoNetwork, AiFailure.ServiceUnreachable, AiFailure.ServiceUnreachableDate, AiFailure.QuotaDay, AiFailure.QuotaTotal,
            AiFailure.TimedOutServer, AiFailure.TimedOutClient, AiFailure.InvalidProposal, AiFailure.Cancelled, AiFailure.RateLimited(60),
            AiFailure.BadJudgeCode
        )
        for (failure in failures) {
            val session = AiSession(phase = AiPhase.READY, failure = failure)
            val expected = when {
                failure == AiFailure.NoNetwork -> "NO NETWORK"
                failure.message.startsWith("Gemini unavailable") -> "GEMINI UNAVAILABLE"
                else -> "GEMINI ON"
            }
            assertEquals("$failure", turnOff.copy(label = expected), AiCardText.geminiSwitch(session, liveAvailable = true))
            assertEquals("$failure", expected, AiCardText.modeBadge(session, sourceBadge = null, isPlanning = false, state = state))
        }
        // The plan of an earlier answer is on the table, the last question got no answer.
        val cut = AiSession(phase = AiPhase.READY, failure = AiFailure.NoNetwork)
        assertEquals("NO NETWORK", AiCardText.modeBadge(cut, "LIVE · gemini-4-neon", isPlanning = false, state = state))
        // An open proposal says who made it.
        val replayed = SpatialSpecReducer.reduce(state, AiTestFixtures.recorded("REC-1").replay(state)!!)
        assertEquals("RECORDED · gemini-4-neon", AiCardText.modeBadge(cut, "RECORDED · gemini-4-neon", isPlanning = false, state = replayed))
        // A new question, or Gemini turned off, ends the message and the badge with it.
        assertEquals("LIVE · gemini-4-neon", AiCardText.geminiSwitch(reduceAiSession(cut, AiEvent.AskPressed("{}", 1L)), true)!!.label)
        assertEquals("OFFLINE · computed on device", AiCardText.geminiSwitch(reduceAiSession(cut, AiEvent.TurnedOff), true)!!.label)
    }

    @Test
    fun turnOffIsThereAtAnyMoment() {
        // An open proposal takes the place of the questions, never of the way to turn Gemini off.
        for (phase in listOf(AiPhase.READY, AiPhase.WAITING)) {
            assertTrue("$phase", AiCardText.showsCard(phase, proposalOpen = false))
            assertTrue("$phase", AiCardText.showsCard(phase, proposalOpen = true))
        }
        assertTrue(AiCardText.showsCard(AiPhase.OFF, proposalOpen = false))
        assertFalse(AiCardText.showsCard(AiPhase.OFF, proposalOpen = true))
    }

    /**
     * A sentence typed while Gemini is on is meant for Gemini. The button beside the field said `Ask offline`: pressing it, a judge got the
     * answer of the offline planner and believed that Gemini was not used.
     */
    @Test
    fun onceGeminiIsOnTheButtonBesideTheFieldAsksIt() {
        for (phase in listOf(AiPhase.OFF, AiPhase.ASKING_CONSENT)) {
            assertEquals("$phase", "Ask", AiCardText.promptField(phase).button)
            assertFalse("$phase", AiCardText.promptField(phase).asksGemini)
            assertTrue("$phase", AiCardText.promptField(phase).keyboardSends)
        }
        for (phase in listOf(AiPhase.READY, AiPhase.WAITING)) {
            assertEquals("$phase", "Ask the AI", AiCardText.promptField(phase).button)
            assertTrue("$phase", AiCardText.promptField(phase).asksGemini)
            assertFalse("$phase: the key of the keyboard sends nothing", AiCardText.promptField(phase).keyboardSends)
        }
    }

    /**
     * The empty field proposed « Slice Y 60% on LiDAR » to Gemini, who has no cut to give: the answer was refused, and the refusal sent the
     * person to a button that cuts nothing. Typed as it is written, each example does what its button says.
     */
    @Test
    fun theExampleInTheFieldWorksForWhoeverAnswers() {
        val state = SpatialSpecState()
        val off = AiCardText.promptField(AiPhase.OFF)
        val planned = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(state, off.example))
        val cut = SpatialSpecReducer.reduce(state, planned.toExecutableAction())
        assertFalse(planned.unrecognized)
        assertEquals(listOf(true, SectionAxis.Y_AXIAL, 60), listOf(cut.sectionCutEnabled, cut.sectionAxis, cut.sectionPercent))

        val on = AiCardText.promptField(AiPhase.READY)
        assertEquals(on, AiCardText.promptField(AiPhase.WAITING))
        val asked = SentenceLengths.parse(on.example)
        assertEquals("$asked", listOf(30.0 to LengthKind.CLEARANCE), (asked as LengthParse.Ok).lengths.map { it.mm to it.kind })
        val session = AiSession(phase = AiPhase.READY)
        assertTrue(AiCardText.askReadiness(state, session, on.example, isPlanning = false, liveAvailable = true).enabled)
        // The same request was recorded at the level chosen at the start: it is not refused.
        val recorded = AiTestFixtures.recorded("REC-2")
        val ai = SpatialSpecReducer.reduce(state, recorded.replay(state)!!).pendingProposal!!.ai!!
        assertEquals(session.level.wire, ai.designLevel)
        assertEquals(AiVerdict.PARTIAL, ai.verdict)
        assertEquals(listOf(30.0), ai.rules.map { it.minGapMm })
        for (field in listOf(off, on)) {
            assertTrue(field.hint, field.example in field.hint)
            assertTrue("${field.hint} is cut in the field", field.hint.length <= 45)
        }
    }

    /** One rule for the button and for « What will be sent »: active, it sends exactly the request that is on the card. */
    @Test
    fun theButtonBesideTheFieldIsGreyWhenItCanDoNothing() {
        val revA = SpatialSpecState()
        val sentence = "Give the avionics bay at least 45 mm of lateral clearance."
        val gemini = SpatialSpecReducer.reduce(revA, AiTestFixtures.recorded("REC-1").replay(revA)!!)
        val refused = SpatialSpecReducer.reduce(revA, AiTestFixtures.recorded("REC-3").replay(revA)!!)
        fun active(phase: AiPhase, state: SpatialSpecState = revA, draft: String = sentence, isPlanning: Boolean = false): Boolean {
            val session = AiSession(phase = phase)
            val readiness = AiCardText.askReadiness(state, session, draft, isPlanning, liveAvailable = true)
            val active = AiCardText.fieldButtonIsActive(session, draft, isPlanning, readiness)
            if (active && AiCardText.promptField(phase).asksGemini) assertTrue("nothing to send", readiness.requestJson != null)
            return active
        }
        assertTrue(active(AiPhase.READY))
        assertFalse("an answer is on its way", active(AiPhase.WAITING))
        assertFalse("nothing typed", active(AiPhase.READY, draft = "  "))
        assertFalse("too long", active(AiPhase.READY, draft = "x".repeat(201)))
        assertFalse("no single minimum", active(AiPhase.READY, draft = "Get at least 45 to 50 mm between the bay and the core."))
        assertFalse("Gemini starts from Rev A", active(AiPhase.READY, SpatialSpecReducer.reduce(revA, SpatialAction.ToggleDesignVariant)))
        assertFalse("the offline planner is busy", active(AiPhase.READY, isPlanning = true))
        // An open answer hides what a new press would send: it is closed first.
        for (open in listOf(gemini, refused)) assertFalse("${open.pendingProposal?.caseId}", active(AiPhase.READY, open))
        // So is a plan computed offline: the answer would have taken its place without a word.
        for (words in listOf("diagnose case ALPHA", "diagnose case BETA", "diagnose case ALPHA target +5 mm")) {
            val answer = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(revA, words))
            val open = SpatialSpecReducer.reduce(revA, answer.toProposalAction()!!)
            assertFalse(words, active(AiPhase.READY, open))
            assertTrue("$words, closed", active(AiPhase.READY, SpatialSpecReducer.reduce(open, SpatialAction.DismissCopilotProposal)))
        }
        assertTrue("closed", active(AiPhase.READY, SpatialSpecReducer.reduce(refused, SpatialAction.DismissCopilotProposal)))

        // Gemini off: the offline planner takes any sentence, in Rev B and with a recorded answer open too.
        for (phase in listOf(AiPhase.OFF, AiPhase.ASKING_CONSENT)) {
            assertTrue("$phase", active(phase, gemini) && active(phase, SpatialSpecReducer.reduce(revA, SpatialAction.ToggleDesignVariant)) && active(phase, draft = "x".repeat(201)))
            assertFalse("$phase", active(phase, draft = "") || active(phase, isPlanning = true))
        }
    }

    @Test
    fun onePressIsEnough() {
        val exchange = AiTestFixtures.case("REC-1").exchange
        val on = AiSession(phase = AiPhase.READY, judgeCode = "team-code", comparison = OfflineComparison(listOf("a"), listOf("b")))
        val waiting = reduceAiSession(on, AiEvent.AskPressed("{}", 1_000L))
        val moments = listOf(
            on,
            on.copy(failure = AiFailure.NoNetwork),
            waiting,
            reduceAiSession(waiting, AiEvent.Answered(waiting.attempt, exchange)),
            reduceAiSession(waiting, AiEvent.Failed(waiting.attempt, AiFailure.TimedOutServer))
        )
        for (moment in moments) {
            assertTrue("$moment", moment.geminiIsOn)
            val off = reduceAiSession(moment, AiEvent.TurnedOff)
            assertFalse("$moment", off.geminiIsOn)
            assertEquals("$moment", AiPhase.OFF, off.phase)
            assertNull("$moment", off.exchange)
            assertNull("$moment", off.comparison)
            assertNull("$moment", off.failure)
            // An answer that was on its way changes nothing any more.
            assertEquals("$moment", off, reduceAiSession(off, AiEvent.Answered(off.attempt, exchange)))
        }
    }

    @Test
    fun nothingLeavesOnceGeminiIsOff() = runBlocking {
        val outside = Outside()
        var session = AiSession()
        val relay = ConsentGate(outside) { session.geminiIsOn }

        suspend fun press(json: String) {
            val start = startAiAsk(session, AiEvent.AskPressed(json, 1_000L))
            session = if (start is AiAskStart.Send) start.session else (start as AiAskStart.NotSent).session
            if (start is AiAskStart.Send) sendAiAsk(start, relay)
        }

        // Off, then the consent text on screen: nothing, whatever asks.
        for (event in listOf(null, AiEvent.TurnOnPressed)) {
            event?.let { session = reduceAiSession(session, it) }
            press("{\"n\":0}")
            relay.propose("{\"n\":0}", null)
            runHealthCheck(relay, judgeCodePresent = false, timeoutMs = 1_000L)
        }
        assertEquals(emptyList<String>(), outside.left)

        // On: one check without content, then one request for each press.
        session = reduceAiSession(session, AiEvent.ConsentGiven)
        assertNull(runHealthCheck(relay, judgeCodePresent = false, timeoutMs = 1_000L))
        press("{\"n\":1}")
        assertEquals(listOf("check", "question {\"n\":1}"), outside.left)

        // Off again: a press, a direct call and a late check all stay on the headset.
        session = reduceAiSession(session, AiEvent.TurnedOff)
        press("{\"n\":2}")
        assertEquals(AiRelayResult.Failure(AiFailure.Cancelled), relay.propose("{\"n\":2}", "team-code"))
        assertEquals(AiFailure.Cancelled, runHealthCheck(relay, judgeCodePresent = true, timeoutMs = 1_000L))
        assertEquals(listOf("check", "question {\"n\":1}"), outside.left)
    }

    @Test
    fun aRequestOnItsWayIsCut() = runBlocking {
        val sent = CompletableDeferred<Unit>()
        val cut = CompletableDeferred<Boolean>()
        val slow = object : AiRelayTransport {
            override suspend fun propose(requestJson: String, judgeCode: String?): AiRelayResult = try {
                sent.complete(Unit)
                awaitCancellation()
            } finally {
                cut.complete(true)
            }

            override suspend fun health(): AiFailure? = null
        }
        val request = launch { ConsentGate(slow) { true }.propose("{}", null) }
        sent.await()
        request.cancelAndJoin()
        assertTrue(cut.await())
    }
}
