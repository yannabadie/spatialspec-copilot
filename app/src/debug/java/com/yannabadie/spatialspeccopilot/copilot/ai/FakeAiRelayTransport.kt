package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.model.AiRelayEnvelope
import kotlinx.coroutines.delay

/**
 * DEBUG-only fake relay used by emulator trials. The sentence chooses the answer:
 * `fake ok`, `fake partial`, `fake rejected`, `fake invalid`, `fake quota`, `fake 504`,
 * `fake offline`, `fake slow` (45 s).
 */
class FakeAiRelayTransport : AiRelayTransport {

    override suspend fun propose(requestJson: String, judgeCode: String?): AiRelayResult {
        val sentence = runCatching {
            PureKotlinJson.parse(requestJson).asObjectOrThrow("request").requireString("sentence")
        }.getOrDefault("")
        val lower = sentence.lowercase()
        if (lower.contains("fake slow")) {
            delay(45_000L)
            return AiRelayResult.Failure(AiFailure.TimedOutServer)
        }
        if (lower.contains("fake offline")) return AiRelayResult.Failure(AiFailure.NoNetwork)
        if (lower.contains("fake quota")) return AiRelayResult.Failure(AiFailure.QuotaDay)
        if (lower.contains("fake 504")) return AiRelayResult.Failure(AiFailure.TimedOutServer)
        val output = when {
            lower.contains("fake invalid") -> "{\"moves\":[not-json"
            lower.contains("fake partial") -> PARTIAL_OUTPUT
            lower.contains("fake rejected") -> REJECTED_OUTPUT
            else -> OK_OUTPUT
        }
        return AiRelayResult.Answer(envelope(output))
    }

    override suspend fun health(): AiFailure? = null

    private fun envelope(output: String): AiRelayEnvelope = AiRelayEnvelope(
        schema = "spatialspec.propose.response/1",
        requestId = "fake0000fake0000fake0000fake0000",
        promptId = "fake-relay-debug",
        modelRequested = "gemini-4-neon",
        modelVersion = "fake-relay",
        thinkingLevel = "LOW",
        location = "local",
        latencyMs = 120,
        promptTokens = 0,
        outputTokens = 0,
        thoughtsTokens = 0,
        costMicroUsd = 0L,
        finishReason = "STOP",
        modelInput = "FAKE RELAY · debug build",
        modelOutput = output
    )

    private companion object {
        const val OK_OUTPUT =
            "{\"moves\":[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":-25.5,\"dy_mm\":-25,\"dz_mm\":0}]," +
                "\"rules\":[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\"," +
                "\"min_gap_mm\":45,\"description\":\"Lateral clearance\"}," +
                "{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"LIDAR_DOME\",\"axis\":\"Y\"," +
                "\"min_gap_mm\":30,\"description\":\"Vertical clearance\"}]," +
                "\"view\":\"NONE\",\"assumptions\":[],\"feasible_claim\":true," +
                "\"explanation\":\"Fake relay verified proposal.\"}"
        const val PARTIAL_OUTPUT =
            "{\"moves\":[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":-10.5,\"dy_mm\":0,\"dz_mm\":0}]," +
                "\"rules\":[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\"," +
                "\"min_gap_mm\":30,\"description\":\"Bend room\"}]," +
                "\"view\":\"NONE\",\"assumptions\":[],\"feasible_claim\":true," +
                "\"explanation\":\"Fake relay partial proposal.\"}"
        const val REJECTED_OUTPUT =
            "{\"moves\":[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":-10.5,\"dy_mm\":-70,\"dz_mm\":0}," +
                "{\"part_id\":\"LIDAR_DOME\",\"dx_mm\":0,\"dy_mm\":8,\"dz_mm\":0}]," +
                "\"rules\":[{\"part_a\":\"LIDAR_DOME\",\"part_b\":\"AVIONICS_BAY\",\"axis\":\"Y\"," +
                "\"min_gap_mm\":110,\"description\":\"LiDAR clearance\"}]," +
                "\"view\":\"NONE\",\"assumptions\":[],\"feasible_claim\":false," +
                "\"explanation\":\"Fake relay cannot reach that gap.\"}"
    }
}
