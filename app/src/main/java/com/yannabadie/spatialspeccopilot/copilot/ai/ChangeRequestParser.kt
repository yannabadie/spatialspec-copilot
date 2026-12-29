package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonArray
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonBool
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonNumber
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonString
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonValue
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis

enum class ChangeRequestError {
    NOT_JSON,
    BAD_KEYS,
    BAD_VALUE,
    DUPLICATE_PART,
    BAD_RULE
}

sealed interface ChangeRequestParse {
    data class Ok(val value: ChangeRequest) : ChangeRequestParse
    data class Invalid(val code: ChangeRequestError, val path: String) : ChangeRequestParse
}

/** Strict reader for the model answer; never repairs, strips fences or retries. */
object ChangeRequestParser {
    private const val MAX_BYTES = 8192
    private const val MAX_MOVES = 5
    private const val MAX_RULES = 2
    private const val MAX_ASSUMPTIONS = 5
    private const val MAX_RULE_DESCRIPTION = 160
    private const val MAX_ASSUMPTION = 240
    private const val MAX_EXPLANATION = 600
    private const val MAX_OFFSET_MM = 10000.0
    private const val MAX_RULE_GAP_MM = 10000.0

    private val TOP_KEYS = setOf("moves", "rules", "view", "assumptions", "feasible_claim", "explanation")
    private val MOVE_KEYS = setOf("part_id", "dx_mm", "dy_mm", "dz_mm")
    private val RULE_KEYS = setOf("part_a", "part_b", "axis", "min_gap_mm", "description")

    private class Fail(val code: ChangeRequestError, val path: String) : RuntimeException()

    fun parse(raw: String): ChangeRequestParse {
        if (raw.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return ChangeRequestParse.Invalid(ChangeRequestError.NOT_JSON, "$")
        }
        val root = try {
            PureKotlinJson.parse(raw, strict = true)
        } catch (duplicate: PureKotlinJson.DuplicateKeyException) {
            return ChangeRequestParse.Invalid(ChangeRequestError.BAD_KEYS, "$.${duplicate.key}")
        } catch (nonFinite: PureKotlinJson.NonFiniteNumberException) {
            return ChangeRequestParse.Invalid(ChangeRequestError.BAD_VALUE, "$")
        } catch (error: IllegalArgumentException) {
            return ChangeRequestParse.Invalid(ChangeRequestError.NOT_JSON, "$")
        }
        return try {
            ChangeRequestParse.Ok(parseRoot(root))
        } catch (fail: Fail) {
            ChangeRequestParse.Invalid(fail.code, fail.path)
        }
    }

    private fun parseRoot(root: JsonValue): ChangeRequest {
        val obj = exactObject(root, TOP_KEYS, "$")
        val movesArray = requireArray(obj.fields.getValue("moves"), "$.moves")
        if (movesArray.items.size > MAX_MOVES) fail(ChangeRequestError.BAD_VALUE, "$.moves")
        val seenParts = mutableSetOf<PartId>()
        val moves = movesArray.items.mapIndexed { index, item ->
            val path = "$.moves[$index]"
            val moveObj = exactObject(item, MOVE_KEYS, path)
            val partId = parsePartId(moveObj.fields.getValue("part_id"), "$path.part_id")
            if (!seenParts.add(partId)) fail(ChangeRequestError.DUPLICATE_PART, "$path.part_id")
            AiMove(
                partId = partId,
                dxMm = parseNumber(
                    moveObj.fields.getValue("dx_mm"),
                    "$path.dx_mm",
                    min = -MAX_OFFSET_MM,
                    max = MAX_OFFSET_MM
                ),
                dyMm = parseNumber(
                    moveObj.fields.getValue("dy_mm"),
                    "$path.dy_mm",
                    min = -MAX_OFFSET_MM,
                    max = MAX_OFFSET_MM
                ),
                dzMm = parseNumber(
                    moveObj.fields.getValue("dz_mm"),
                    "$path.dz_mm",
                    min = -MAX_OFFSET_MM,
                    max = MAX_OFFSET_MM
                )
            )
        }

        val rulesArray = requireArray(obj.fields.getValue("rules"), "$.rules")
        if (rulesArray.items.size > MAX_RULES) fail(ChangeRequestError.BAD_VALUE, "$.rules")
        val seenRules = mutableSetOf<Triple<PartId, PartId, SectionAxis>>()
        val rules = rulesArray.items.mapIndexed { index, item ->
            val path = "$.rules[$index]"
            val ruleObj = exactObject(item, RULE_KEYS, path)
            val partA = parsePartId(ruleObj.fields.getValue("part_a"), "$path.part_a")
            val partB = parsePartId(ruleObj.fields.getValue("part_b"), "$path.part_b")
            val axis = parseAxis(ruleObj.fields.getValue("axis"), "$path.axis")
            val minGap = parseNumber(
                ruleObj.fields.getValue("min_gap_mm"),
                "$path.min_gap_mm",
                min = 0.0,
                max = MAX_RULE_GAP_MM,
                exclusiveMin = true
            )
            val description = parseString(
                ruleObj.fields.getValue("description"),
                "$path.description",
                MAX_RULE_DESCRIPTION
            )
            if (partA == partB) fail(ChangeRequestError.BAD_RULE, path)
            val pair = if (partA.ordinal <= partB.ordinal) Triple(partA, partB, axis) else Triple(partB, partA, axis)
            if (!seenRules.add(pair)) fail(ChangeRequestError.BAD_RULE, path)
            AiRule(partA, partB, axis, minGap, description)
        }

        val view = parseView(obj.fields.getValue("view"), "$.view")

        val assumptionsArray = requireArray(obj.fields.getValue("assumptions"), "$.assumptions")
        if (assumptionsArray.items.size > MAX_ASSUMPTIONS) {
            fail(ChangeRequestError.BAD_VALUE, "$.assumptions")
        }
        val assumptions = assumptionsArray.items.mapIndexed { index, item ->
            parseString(item, "$.assumptions[$index]", MAX_ASSUMPTION)
        }

        val feasibleClaimValue = obj.fields.getValue("feasible_claim")
        if (feasibleClaimValue !is JsonBool) fail(ChangeRequestError.BAD_VALUE, "$.feasible_claim")
        val explanation = parseString(
            obj.fields.getValue("explanation"),
            "$.explanation",
            MAX_EXPLANATION
        )

        return ChangeRequest(
            moves = moves,
            rules = rules,
            view = view,
            assumptions = assumptions,
            feasibleClaim = feasibleClaimValue.value,
            explanation = explanation
        )
    }

    private fun exactObject(value: JsonValue, keys: Set<String>, path: String): JsonObject {
        if (value !is JsonObject) fail(ChangeRequestError.BAD_VALUE, path)
        val unknown = value.fields.keys.firstOrNull { it !in keys }
        if (unknown != null) fail(ChangeRequestError.BAD_KEYS, "$path.$unknown")
        val missing = keys.firstOrNull { it !in value.fields }
        if (missing != null) fail(ChangeRequestError.BAD_KEYS, "$path.$missing")
        return value
    }

    private fun requireArray(value: JsonValue, path: String): JsonArray {
        if (value !is JsonArray) fail(ChangeRequestError.BAD_VALUE, path)
        return value
    }

    private fun parsePartId(value: JsonValue, path: String): PartId {
        if (value !is JsonString) fail(ChangeRequestError.BAD_VALUE, path)
        return PartId.entries.firstOrNull { it.name == value.value }
            ?: fail(ChangeRequestError.BAD_VALUE, path)
    }

    private fun parseAxis(value: JsonValue, path: String): SectionAxis {
        if (value !is JsonString) fail(ChangeRequestError.BAD_VALUE, path)
        return when (value.value) {
            "X" -> SectionAxis.X_LATERAL
            "Y" -> SectionAxis.Y_AXIAL
            "Z" -> SectionAxis.Z_FORE_AFT
            else -> fail(ChangeRequestError.BAD_VALUE, path)
        }
    }

    private fun parseView(value: JsonValue, path: String): AiView {
        if (value !is JsonString) fail(ChangeRequestError.BAD_VALUE, path)
        return AiView.entries.firstOrNull { it.name == value.value }
            ?: fail(ChangeRequestError.BAD_VALUE, path)
    }

    private fun parseString(value: JsonValue, path: String, maxLength: Int): String {
        if (value !is JsonString) fail(ChangeRequestError.BAD_VALUE, path)
        if (value.value.codePointCount(0, value.value.length) > maxLength) {
            fail(ChangeRequestError.BAD_VALUE, path)
        }
        return value.value
    }

    private fun parseNumber(
        value: JsonValue,
        path: String,
        min: Double,
        max: Double,
        exclusiveMin: Boolean = false
    ): Double {
        if (value !is JsonNumber) fail(ChangeRequestError.BAD_VALUE, path)
        val number = value.value
        if (!number.isFinite()) fail(ChangeRequestError.BAD_VALUE, path)
        if (number < min || number > max) fail(ChangeRequestError.BAD_VALUE, path)
        if (exclusiveMin && number <= min) fail(ChangeRequestError.BAD_VALUE, path)
        return number
    }

    private fun fail(code: ChangeRequestError, path: String): Nothing = throw Fail(code, path)
}
