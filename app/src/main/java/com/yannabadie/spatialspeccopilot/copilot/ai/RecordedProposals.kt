package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonNumber
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.model.AiExchange
import com.yannabadie.spatialspeccopilot.model.AiRelayEnvelope
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import java.io.InputStream

data class RecordedProposal(
    val id: String,
    val label: String,
    val capturedAtUtc: String,
    val promptId: String,
    val sentence: String,
    val level: DesignLevel,
    val requestJson: String,
    val envelope: AiRelayEnvelope,
    val expectedVerdict: AiVerdict
) {
    fun exchange(): AiExchange = AiExchange(
        source = AiSource.RECORDED,
        sentence = sentence,
        level = level,
        requestJson = requestJson,
        envelope = envelope,
        capturedAtUtc = capturedAtUtc
    )

    /** Replays the captured answer through the same parser, verifier and builder as LIVE. */
    fun replay(state: SpatialSpecState): SpatialAction.ProposeCopilotPlan? {
        if (state.designVariant != DesignVariant.REV_A_BASELINE) return null
        val parsed = ChangeRequestParser.parse(envelope.modelOutput)
        val request = when (parsed) {
            is ChangeRequestParse.Ok -> parsed.value
            is ChangeRequestParse.Invalid -> return null
        }
        val verification = ProposalVerifier.verify(sentence, level, request)
        return AiProposalBuilder.build(state, exchange(), request, verification)
    }
}

/** Loads the real Gemini answers replayed offline (prompt_id frozen). */
object RecordedProposals {
    const val SCHEMA = "spatialspec.recorded-proposals/1"
    const val PROMPT_ID = "eafd01b1923c39c5"
    const val ASSET_PATH = "ai/recorded-proposals-v1.json"

    /** The answers to the three requests ready on the card ([ReadyRequest]), kept on 28 December 2026. */
    const val READY_ANSWERS_PATH = "ai/recorded-answers-v12.json"
    const val REQUEST_SCHEMA = "spatialspec.propose.request/1"
    const val RESPONSE_SCHEMA = "spatialspec.propose.response/1"

    fun load(input: InputStream): List<RecordedProposal> =
        parse(input.readBytes().toString(Charsets.UTF_8))

    fun parse(raw: String): List<RecordedProposal> {
        val root = PureKotlinJson.parse(raw, strict = true)
            .asObjectOrThrow("recorded proposals must be an object")
        require(root.requireString("schema") == SCHEMA) { "Unsupported recorded proposals schema" }
        val rootPromptId = root.requireString("prompt_id")
        require(rootPromptId == PROMPT_ID) { "Recorded proposals prompt_id mismatch: $rootPromptId" }
        require(root.requireString("model") == "gemini-4-neon") { "Unsupported recorded model" }
        return root.requireArray("entries").map { value ->
            val entry = value as? JsonObject ?: error("Recorded entry must be an object")
            parseEntry(entry, rootPromptId)
        }
    }

    private fun parseEntry(entry: JsonObject, rootPromptId: String): RecordedProposal {
        val id = entry.requireString("id")
        val label = entry.requireString("label")
        val capturedAtUtc = entry.requireString("captured_at_utc")
        val promptId = entry.requireString("prompt_id")
        require(promptId == rootPromptId) { "Recorded entry $id prompt_id mismatch" }
        val expectedVerdict = AiVerdict.entries.firstOrNull { it.name == entry.requireString("expected_verdict") }
            ?: error("Recorded entry $id has an unknown expected_verdict")
        val request = entry.fields["request"] as? JsonObject
            ?: error("Recorded entry $id request must be an object")
        require(request.requireString("schema") == REQUEST_SCHEMA) { "Recorded entry $id request schema mismatch" }
        val designLevel = (request.fields["design_level"] as? JsonNumber)?.value?.toInt()
        val level = DesignLevel.entries.firstOrNull { it.wire == designLevel }
            ?: error("Recorded entry $id has an unknown design_level")
        val sentence = request.requireString("sentence")
        val table = request.fields["table_mm"]
        val (widthM, depthM) = if (table is JsonObject) {
            val width = (table.fields["width"] as? JsonNumber)?.value
                ?: error("Recorded entry $id table width missing")
            val depth = (table.fields["depth"] as? JsonNumber)?.value
                ?: error("Recorded entry $id table depth missing")
            (width / 1000.0).toFloat() to (depth / 1000.0).toFloat()
        } else {
            null to null
        }
        val requestJson = AiRequestSerializer.serialize(sentence, level, widthM, depthM)
        val response = entry.fields["response"] as? JsonObject
            ?: error("Recorded entry $id response must be an object")
        val envelope = parseEnvelope(id, response)
        require(envelope.promptId == promptId) { "Recorded entry $id response prompt_id mismatch" }
        require(envelope.finishReason == "STOP") { "Recorded entry $id response is not complete" }
        return RecordedProposal(
            id = id,
            label = label,
            capturedAtUtc = capturedAtUtc,
            promptId = promptId,
            sentence = sentence,
            level = level,
            requestJson = requestJson,
            envelope = envelope,
            expectedVerdict = expectedVerdict
        )
    }

    private fun parseEnvelope(id: String, response: JsonObject): AiRelayEnvelope {
        require(response.requireString("schema") == RESPONSE_SCHEMA) {
            "Recorded entry $id response schema mismatch"
        }
        val model = response.requireObject("model")
        val usage = response.requireObject("usage")
        return AiRelayEnvelope(
            schema = RESPONSE_SCHEMA,
            requestId = response.requireString("request_id"),
            promptId = response.requireString("prompt_id"),
            modelRequested = model.requireString("requested"),
            modelVersion = model.requireString("version"),
            thinkingLevel = model.requireString("thinking_level"),
            location = model.requireString("location"),
            latencyMs = (response.fields.getValue("latency_ms") as JsonNumber).value.toInt(),
            promptTokens = (usage.fields.getValue("prompt_tokens") as JsonNumber).value.toInt(),
            outputTokens = (usage.fields.getValue("output_tokens") as JsonNumber).value.toInt(),
            thoughtsTokens = (usage.fields.getValue("thoughts_tokens") as JsonNumber).value.toInt(),
            costMicroUsd = (usage.fields.getValue("cost_micro_usd") as JsonNumber).value.toLong(),
            finishReason = response.requireString("finish_reason"),
            modelInput = response.requireString("model_input"),
            modelOutput = response.requireString("model_output")
        )
    }
}
