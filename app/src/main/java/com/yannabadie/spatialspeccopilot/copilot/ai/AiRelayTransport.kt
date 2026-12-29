package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.model.AiRelayEnvelope

/** Network boundary for the Gemini relay. No Android or HTTP dependency lives in this contract. */
interface AiRelayTransport {
    suspend fun propose(requestJson: String, judgeCode: String?): AiRelayResult

    /** Returns null when the relay is ready, or the failure to display when it is not. */
    suspend fun health(): AiFailure?
}

/**
 * The only way out of the headset: it lets a request through while Gemini is on, and nothing once it is off, whatever asks for it.
 */
class ConsentGate(private val relay: AiRelayTransport, private val isOn: () -> Boolean) : AiRelayTransport {
    override suspend fun propose(requestJson: String, judgeCode: String?): AiRelayResult =
        if (isOn()) relay.propose(requestJson, judgeCode) else AiRelayResult.Failure(AiFailure.Cancelled)

    override suspend fun health(): AiFailure? = if (isOn()) relay.health() else AiFailure.Cancelled
}

sealed interface AiRelayResult {
    data class Answer(val envelope: AiRelayEnvelope) : AiRelayResult
    data class Failure(val failure: AiFailure) : AiRelayResult
}
