package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.model.AiExchange
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec
import com.yannabadie.spatialspeccopilot.model.ProposalContext
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode

/** The eleven relay/client failures of the card. Each has one exact user-facing message. */
sealed interface AiFailure {
    data object NoNetwork : AiFailure
    data object ServiceUnreachable : AiFailure
    /** Service unreachable because the TLS certificate date does not match the device clock. */
    data object ServiceUnreachableDate : AiFailure
    data object QuotaDay : AiFailure
    data object QuotaTotal : AiFailure
    data object TimedOutServer : AiFailure
    data object TimedOutClient : AiFailure
    data object InvalidProposal : AiFailure
    data object Cancelled : AiFailure
    data class RateLimited(val seconds: Int) : AiFailure
    data object BadJudgeCode : AiFailure
}

val AiFailure.message: String
    get() = when (this) {
        AiFailure.NoNetwork -> "Gemini unavailable — no network. Nothing was changed."
        AiFailure.ServiceUnreachable -> "Gemini unavailable — service unreachable."
        AiFailure.ServiceUnreachableDate ->
            "Gemini unavailable — service unreachable.\nCheck the date and time of this device."
        AiFailure.QuotaDay -> "Gemini unavailable — today's demo quota is used up."
        AiFailure.QuotaTotal -> "Gemini unavailable — the demo quota is used up."
        AiFailure.TimedOutServer -> "Gemini unavailable — timed out after 35 s."
        AiFailure.TimedOutClient -> "Gemini unavailable — timed out after ${HttpsAiRelayTransport.TOTAL_TIMEOUT_MS / 1_000L} s."
        AiFailure.InvalidProposal -> "Gemini proposal failed validation — discarded."
        AiFailure.Cancelled -> "Gemini request cancelled. Nothing was changed."
        is AiFailure.RateLimited -> "Too many requests — try again in ${rateLimitMinutes(seconds)} min."
        AiFailure.BadJudgeCode -> "Judge code not recognised. Clear it to use the public quota."
    }

private fun rateLimitMinutes(seconds: Int): Int {
    val safeSeconds = seconds.coerceAtLeast(1)
    return (safeSeconds + 59) / 60
}

enum class AiPhase { OFF, ASKING_CONSENT, READY, WAITING }

/**
 * What was compared: a sentence, on the plan that was on the table, with the proposal of Gemini that was open, if any. An answer of the offline
 * planner also depends on the table, the place, the view, and where a snap would place the module right now.
 */
data class ComparedQuestion(
    val sentence: String,
    val requestId: String?,
    val plan: GeometryCaseSpec,
    val context: ProposalContext,
    val snapOutcome: SurfacePlacementMode = SurfacePlacementMode.REFERENCE_FALLBACK
)

/** Two columns shown by "Same sentence offline". */
data class OfflineComparison(
    val offlineLines: List<String> = emptyList(),
    val geminiLines: List<String> = emptyList(),
    val about: ComparedQuestion? = null
)

data class AiSession(
    val phase: AiPhase = AiPhase.OFF,
    val level: DesignLevel = DesignLevel.BRACKET_ONLY,
    val judgeCode: String? = null,
    val attempt: Int = 0,
    val startedAtMs: Long = 0L,
    val failure: AiFailure? = null,
    val exchange: AiExchange? = null,
    val comparison: OfflineComparison? = null,
    /** `Same sentence offline` was pressed: the next answers are compared too, until a proposal is closed. */
    val wantsComparison: Boolean = false,
    /** The check made by `Turn on` is on its way, and nothing was asked or saved since. Only then may its answer be shown. */
    val serviceCheckPending: Boolean = false
)

/** Turned on, and not turned off since: the consent text was accepted and a press on `Ask the AI` may send a request. */
val AiSession.geminiIsOn: Boolean get() = phase == AiPhase.READY || phase == AiPhase.WAITING

/** The offline planner takes a sentence: nothing is being computed, and Gemini is not answering. The panel greys what cannot act meanwhile. */
fun AiSession.takesSentences(isPlanning: Boolean): Boolean = !isPlanning && phase != AiPhase.WAITING

sealed interface AiEvent {
    data object TurnOnPressed : AiEvent
    data object ConsentGiven : AiEvent
    data object ConsentDeclined : AiEvent
    data object TurnedOff : AiEvent
    data class ServiceChecked(val failure: AiFailure?) : AiEvent
    data class LevelChosen(val level: DesignLevel) : AiEvent
    data class JudgeCodeSaved(val code: String?) : AiEvent
    data class AskPressed(val requestJson: String, val nowMs: Long) : AiEvent
    data class Answered(val attempt: Int, val exchange: AiExchange) : AiEvent
    data class Failed(val attempt: Int, val failure: AiFailure) : AiEvent
    data object Interrupted : AiEvent
    data class RecordedChosen(val exchange: AiExchange) : AiEvent
    data class Compared(val comparison: OfflineComparison) : AiEvent
    data object ProposalClosed : AiEvent
}

fun reduceAiSession(session: AiSession, event: AiEvent): AiSession = when (event) {
    AiEvent.TurnOnPressed -> when (session.phase) {
        AiPhase.OFF -> session.copy(phase = AiPhase.ASKING_CONSENT, failure = null)
        AiPhase.ASKING_CONSENT, AiPhase.READY, AiPhase.WAITING -> session
    }

    AiEvent.ConsentGiven -> when (session.phase) {
        AiPhase.ASKING_CONSENT -> session.copy(phase = AiPhase.READY, failure = null, serviceCheckPending = true)
        AiPhase.OFF, AiPhase.READY, AiPhase.WAITING -> session
    }

    AiEvent.ConsentDeclined -> when (session.phase) {
        AiPhase.ASKING_CONSENT -> session.copy(phase = AiPhase.OFF, failure = null)
        AiPhase.OFF, AiPhase.READY, AiPhase.WAITING -> session
    }

    AiEvent.TurnedOff -> session.copy(
        phase = AiPhase.OFF,
        failure = null,
        exchange = null,
        comparison = null,
        wantsComparison = false,
        startedAtMs = 0L,
        serviceCheckPending = false
    )

    is AiEvent.ServiceChecked -> if (session.phase == AiPhase.READY && session.serviceCheckPending) {
        session.copy(failure = event.failure, serviceCheckPending = false)
    } else {
        session
    }

    is AiEvent.LevelChosen -> when (session.phase) {
        AiPhase.WAITING -> session
        AiPhase.OFF, AiPhase.ASKING_CONSENT, AiPhase.READY -> session.copy(level = event.level)
    }

    is AiEvent.JudgeCodeSaved -> session.copy(
        judgeCode = event.code?.trim()?.takeIf { it.isNotEmpty() },
        serviceCheckPending = false
    )

    is AiEvent.AskPressed -> when (session.phase) {
        AiPhase.READY -> session.copy(
            phase = AiPhase.WAITING,
            attempt = session.attempt + 1,
            startedAtMs = event.nowMs,
            failure = null,
            exchange = null,
            comparison = null,
            serviceCheckPending = false
        )
        AiPhase.OFF, AiPhase.ASKING_CONSENT, AiPhase.WAITING -> session
    }

    is AiEvent.Answered -> if (
        session.phase != AiPhase.WAITING || event.attempt != session.attempt
    ) {
        session
    } else {
        session.copy(phase = AiPhase.READY, failure = null, exchange = event.exchange)
    }

    is AiEvent.Failed -> if (
        session.phase != AiPhase.WAITING || event.attempt != session.attempt
    ) {
        session
    } else {
        session.copy(phase = AiPhase.READY, failure = event.failure, exchange = null)
    }

    AiEvent.Interrupted -> when (session.phase) {
        AiPhase.WAITING -> session.copy(
            phase = AiPhase.READY,
            failure = AiFailure.Cancelled,
            exchange = null
        )
        AiPhase.OFF, AiPhase.ASKING_CONSENT, AiPhase.READY -> session
    }

    is AiEvent.RecordedChosen -> when (session.phase) {
        AiPhase.WAITING -> session
        AiPhase.OFF, AiPhase.ASKING_CONSENT, AiPhase.READY -> session.copy(
            failure = null,
            exchange = event.exchange,
            comparison = null
        )
    }

    is AiEvent.Compared -> if (session.geminiIsOn) session.copy(comparison = event.comparison, wantsComparison = true) else session

    AiEvent.ProposalClosed -> session.copy(exchange = null, comparison = null, wantsComparison = false)
}

/** Outcome of one press: only READY + AskPressed produces a request to send. */
sealed interface AiAskStart {
    data class Send(val session: AiSession, val requestJson: String) : AiAskStart
    data class NotSent(val session: AiSession) : AiAskStart
}

fun startAiAsk(session: AiSession, event: AiEvent.AskPressed): AiAskStart {
    val next = reduceAiSession(session, event)
    return if (session.phase == AiPhase.READY && next.phase == AiPhase.WAITING) {
        AiAskStart.Send(next, event.requestJson)
    } else {
        AiAskStart.NotSent(next)
    }
}

suspend fun sendAiAsk(
    send: AiAskStart.Send,
    transport: AiRelayTransport
): Pair<AiSession, AiRelayResult> {
    val result = transport.propose(send.requestJson, send.session.judgeCode)
    return send.session to result
}
