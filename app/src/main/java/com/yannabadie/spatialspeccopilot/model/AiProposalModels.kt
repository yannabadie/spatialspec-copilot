package com.yannabadie.spatialspeccopilot.model

import kotlin.math.abs

enum class DesignLevel(val wire: Int) { BRACKET_ONLY(1), ALLOW_REDESIGN(2) }

enum class AiView { NONE, EXPLODE, SECTION, ISOLATE }

enum class AiVerdict { VERIFIED, PARTIAL, REJECTED }

enum class AiRefusal {
    OUT_OF_RANGE,
    MODEL_DECLINED,
    DEGRADED_RULE,
    TARGET_NOT_MET,
    UNCOVERED_REQUIREMENT,
    ROOM_OVERFLOW,
    /** It fits on this table as asked, but not where the model stands. */
    NOT_HERE
}

enum class AiSource(
    val wire: String,
    val badge: String,
    val providerId: String,
    val caseToken: String
) {
    LIVE("LIVE", "LIVE · gemini-4-neon", "gemini-4-neon@vertex-relay", "LIVE"),
    RECORDED("RECORDED", "RECORDED · gemini-4-neon", "gemini-4-neon@recorded", "REC")
}

data class AiMove(val partId: PartId, val dxMm: Double, val dyMm: Double, val dzMm: Double) {
    val isZero: Boolean
        get() = abs(dxMm) <= 1e-6 && abs(dyMm) <= 1e-6 && abs(dzMm) <= 1e-6

    fun on(axis: SectionAxis): Double = when (axis) {
        SectionAxis.X_LATERAL -> dxMm
        SectionAxis.Y_AXIAL -> dyMm
        SectionAxis.Z_FORE_AFT -> dzMm
    }
}

data class AiRule(
    val partA: PartId,
    val partB: PartId,
    val axis: SectionAxis,
    val minGapMm: Double,
    val description: String
)

data class ChangeRequest(
    val moves: List<AiMove>,
    val rules: List<AiRule>,
    val view: AiView,
    val assumptions: List<String>,
    val feasibleClaim: Boolean,
    val explanation: String
)

data class AiProvenance(
    val source: AiSource,
    val requestId: String,
    val promptId: String,
    val modelRequested: String,
    val modelVersion: String,
    val latencyMs: Int,
    val capturedAtUtc: String,
    val designLevel: Int,
    val verdict: AiVerdict,
    val refusals: List<AiRefusal>,
    val moves: List<AiMove>,
    val rules: List<AiRule>,
    val view: AiView,
    val viewClampedByRoom: Boolean,
    val assumptions: List<String>,
    val feasibleClaim: Boolean,
    val explanation: String
)

/** Fields of the relay 200 response, without retouching `model_input` or `model_output`. */
data class AiRelayEnvelope(
    val schema: String,
    val requestId: String,
    val promptId: String,
    val modelRequested: String,
    val modelVersion: String,
    val thinkingLevel: String,
    val location: String,
    val latencyMs: Int,
    val promptTokens: Int,
    val outputTokens: Int,
    val thoughtsTokens: Int,
    val costMicroUsd: Long,
    val finishReason: String,
    val modelInput: String,
    val modelOutput: String
)

data class AiExchange(
    val source: AiSource,
    val sentence: String,
    val level: DesignLevel,
    val requestJson: String,
    val envelope: AiRelayEnvelope,
    val capturedAtUtc: String
)

/** Execution mode and journal source for one proposal, read from its provenance only. */
data class AiLogSource(
    val executionMode: CopilotExecutionMode,
    val source: String
)

fun aiLogSource(ai: AiProvenance?): AiLogSource = when (ai?.source) {
    null -> AiLogSource(CopilotExecutionMode.OFFLINE_COMPUTED, "RULE_BASED_OFFLINE")
    AiSource.LIVE -> AiLogSource(CopilotExecutionMode.LIVE_GEMINI, "GEMINI_LIVE")
    AiSource.RECORDED -> AiLogSource(CopilotExecutionMode.OFFLINE_COMPUTED, "GEMINI_RECORDED")
}
