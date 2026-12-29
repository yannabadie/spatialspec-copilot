package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import java.text.Normalizer
import java.util.Locale
import kotlin.math.round

/** Builds the frozen `spatialspec.propose.request/1` payload from catalog geometry only. */
object AiRequestSerializer {
    const val MAX_SENTENCE_CODE_POINTS: Int = 200
    private val multipleSpaces = Regex(" +")
    private val trimSpaces = Regex("^ +| +$")

    fun cleanSentence(raw: String): String {
        val spaced = StringBuilder(raw.length)
        for (ch in raw) {
            spaced.append(if (isUnicodeSpace(ch)) ' ' else ch)
        }
        val kept = StringBuilder(spaced.length)
        var index = 0
        while (index < spaced.length) {
            val codePoint = spaced.codePointAt(index)
            val type = Character.getType(codePoint).toByte()
            val dropped = type == Character.CONTROL || type == Character.FORMAT ||
                type == Character.SURROGATE || type == Character.PRIVATE_USE
            if (!dropped) kept.appendCodePoint(codePoint)
            index += Character.charCount(codePoint)
        }
        val collapsed = kept.toString().replace(trimSpaces, "").replace(multipleSpaces, " ")
        return Normalizer.normalize(collapsed, Normalizer.Form.NFC)
    }

    fun serialize(
        sentence: String,
        level: DesignLevel,
        tableWidthM: Float?,
        tableDepthM: Float?
    ): String {
        val cleaned = cleanSentence(sentence)
        require(cleaned.isNotEmpty()) { "Sentence must not be empty after cleaning" }
        require(cleaned.codePointCount(0, cleaned.length) <= MAX_SENTENCE_CODE_POINTS) {
            "Sentence exceeds $MAX_SENTENCE_CODE_POINTS code points"
        }
        val tableJson = if (tableWidthM != null && tableDepthM != null) {
            require(tableWidthM.isFinite() && tableDepthM.isFinite()) {
                "Table dimensions must be finite"
            }
            "{\"width\":${formatNumber(tableWidthM * 1000.0)},\"depth\":${formatNumber(tableDepthM * 1000.0)}}"
        } else {
            "null"
        }
        return buildString {
            append("{\"schema\":\"spatialspec.propose.request/1\",\"design_level\":")
            append(level.wire)
            append(",\"parts\":[")
            GeometryBaseCatalog.baseParts.forEachIndexed { index, part ->
                if (index > 0) append(',')
                append("{\"id\":\"${part.partId.name}\",\"center_mm\":[")
                append(formatNumber(part.centerMeters.x * 1000.0))
                append(',')
                append(formatNumber(part.centerMeters.y * 1000.0))
                append(',')
                append(formatNumber(part.centerMeters.z * 1000.0))
                append("],\"size_mm\":[")
                append(formatNumber(part.sizeMeters.x * 1000.0))
                append(',')
                append(formatNumber(part.sizeMeters.y * 1000.0))
                append(',')
                append(formatNumber(part.sizeMeters.z * 1000.0))
                append("]}")
            }
            append("],\"rules\":[")
            GeometryBaseCatalog.baseRules.forEachIndexed { index, rule ->
                if (index > 0) append(',')
                append("{\"id\":")
                append(PureKotlinJson.quote(rule.id))
                append(",\"part_a\":\"${rule.partA.name}\",\"part_b\":\"${rule.partB.name}\",\"axis\":\"")
                append(axisWire(rule.axis))
                append("\",\"min_gap_mm\":")
                append(formatNumber(rule.requiredMm.toDouble()))
                append('}')
            }
            append("],\"table_mm\":")
            append(tableJson)
            append(",\"sentence\":")
            append(PureKotlinJson.quote(cleaned))
            append('}')
        }
    }

    private fun isUnicodeSpace(ch: Char): Boolean = when (ch.code) {
        in 0x0009..0x000D,
        0x0020,
        0x0085,
        0x00A0,
        0x1680,
        in 0x2000..0x200A,
        0x2028,
        0x2029,
        0x202F,
        0x205F,
        0x3000 -> true
        else -> false
    }

    private fun axisWire(axis: SectionAxis): String = when (axis) {
        SectionAxis.X_LATERAL -> "X"
        SectionAxis.Y_AXIAL -> "Y"
        SectionAxis.Z_FORE_AFT -> "Z"
    }

    private fun formatNumber(value: Double): String {
        val rounded = round(value * 1000.0) / 1000.0
        if (rounded == 0.0) return "0"
        val text = String.format(Locale.US, "%.3f", rounded).trimEnd('0').trimEnd('.')
        return if (text == "-0") "0" else text
    }
}
