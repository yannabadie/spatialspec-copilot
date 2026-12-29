package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.model.AiProvenance
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.PartId
import java.util.Locale
import kotlin.math.abs

/**
 * The three requests ready on the card. None of them has a number: a person says what must be possible, and the AI has to say how much room that
 * takes. One press sends the sentence as it is written, or replays the answer kept under [recordedId].
 */
enum class ReadyRequest(val recordedId: String, val sentence: String) {
    GLOVE("ASK-1", "A gloved hand must fit between the black box and the blue column."),
    LID("ASK-2", "Someone must be able to lift the lid of the box."),
    LAUNCH("ASK-3", "Everything shakes at launch. Give both gaps some margin.");

    companion object {
        fun of(sentence: String): ReadyRequest? = entries.firstOrNull { it.sentence == sentence }
    }
}

/** What the AI took for granted: the lengths of its own rules that the sentence does not give. Read from the rules that the app checks, never from its words. */
object AssumedLengths {
    /** « The AI assumed 100 mm for a gloved hand. » Null when every length comes from the sentence. */
    fun line(sentence: String, ai: AiProvenance): String? {
        val rules = assumed(sentence, ai).ifEmpty { return null }
        val first = millimetres(rules.first().minGapMm)
        val ready = ReadyRequest.of(sentence)
        val extra = extraOnBothGaps(rules)
        return when {
            ready == ReadyRequest.LAUNCH && extra != null -> "The AI assumed ${millimetres(extra)} mm more for each gap."
            rules.size > 1 -> "The AI assumed ${rules.joinToString(" and ") { millimetres(it.minGapMm) }} mm."
            ready == ReadyRequest.GLOVE -> "The AI assumed $first mm for a gloved hand."
            ready == ReadyRequest.LID -> "The AI assumed $first mm to lift the lid."
            else -> "The AI assumed $first mm between ${name(rules.first().partA)} and ${name(rules.first().partB)}."
        }
    }

    /** The request written out with the lengths that the AI assumed: the person changes a number and sends it. Null when there is nothing to correct. */
    fun corrected(sentence: String, ai: AiProvenance): String? {
        val rules = assumed(sentence, ai).ifEmpty { return null }
        val first = millimetres(rules.first().minGapMm)
        val cable = rules.firstOrNull { isGap(it, GeometryBaseCatalog.RULE_AVN_CORE_ID) }
        val lidar = rules.firstOrNull { isGap(it, GeometryBaseCatalog.RULE_OPT_AVN_ID) }
        return when (ReadyRequest.of(sentence)) {
            ReadyRequest.GLOVE -> "A gloved hand needs $first mm between the black box and the blue column."
            ReadyRequest.LID -> "The lid of the box needs $first mm above it to open."
            ReadyRequest.LAUNCH -> if (cable == null || lidar == null) sentence else {
                "Everything shakes at launch. Leave ${millimetres(cable.minGapMm)} mm between the box and the column, and ${millimetres(lidar.minGapMm)} mm between the box and the LiDAR."
            }
            null -> if (rules.size > 1) sentence else "${sentence.trimEnd('.', ' ')}. At least $first mm."
        }
    }

    /** The first number of [text], for the keyboard to replace. */
    fun numberIn(text: String): IntRange? = Regex("[0-9]+(?:\\.[0-9]+)?").find(text)?.range

    fun name(part: PartId): String = when (part) {
        PartId.AVIONICS_BAY -> "the box"
        PartId.CORE_MANIFOLD -> "the column"
        PartId.LIDAR_DOME -> "the LiDAR"
        PartId.THERMAL_RADIATOR -> "the radiator"
        PartId.BASE_RING -> "the foot"
    }

    fun millimetres(value: Double): String = String.format(Locale.US, "%.1f", value).removeSuffix(".0")

    private fun assumed(sentence: String, ai: AiProvenance): List<AiRule> {
        val written = (SentenceLengths.parse(sentence) as? LengthParse.Ok)?.lengths.orEmpty().map { it.mm }
        return ai.rules.filter { rule -> written.none { abs(it - rule.minGapMm) < 0.001 } }
    }

    private fun isGap(rule: AiRule, id: String): Boolean = GeometryBaseCatalog.baseRules.first { it.id == id }.let { base ->
        rule.axis == base.axis && setOf(rule.partA, rule.partB) == setOf(base.partA, base.partB)
    }

    /** The same length added to what each of the two gaps needs already. */
    private fun extraOnBothGaps(rules: List<AiRule>): Double? {
        val extras = GeometryBaseCatalog.baseRules.map { base -> (rules.firstOrNull { isGap(it, base.id) } ?: return null).minGapMm - base.requiredMm }
        return extras.first().takeIf { first -> rules.size == extras.size && first > 0.0 && extras.all { abs(it - first) < 0.001 } }
    }
}
