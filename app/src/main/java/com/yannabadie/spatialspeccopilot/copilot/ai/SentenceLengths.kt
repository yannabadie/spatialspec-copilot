package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import java.util.Locale
import kotlin.math.abs

enum class LengthKind { CLEARANCE, MOVE }
enum class LengthStop { NUMBER_FORMAT, NUMBER_WORD, RANGE, UPPER_BOUND, TOO_MANY }
data class AskedLength(val text: String, val mm: Double, val kind: LengthKind)

sealed interface LengthParse {
    data class Ok(val lengths: List<AskedLength>) : LengthParse
    data class Stopped(val reason: LengthStop) : LengthParse
}

object SentenceLengths {
    private const val NUM = """[0-9]+(?:\.[0-9]+)?"""
    private const val START = """(?<![a-z0-9.])"""
    private const val WORD_START = """(?<![a-z0-9])"""
    private const val END = """(?![a-z0-9])"""
    private const val LONG_UNIT =
        """mm|millimet(?:er|re)s?|cm|centimet(?:er|re)s?|met(?:er|re)s?|inch(?:es)?"""
    private const val UNIT = """(?:${LONG_UNIT}|m|")"""
    private const val NUMBER_WORD =
        """(?:zero|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred|half|quarter|dozen)"""
    private const val AT_LEAST =
        """(?:(?:at least|no less than|not less than|a minimum of|minimum of|minimum|min\.?|(?<!not )(?<!no )(?:greater|more)\s+than\s+or\s+equal\s+to|more than|(?<!not )(?<!no )greater\s+than|over|exactly)(?![a-z])|>=|≥|>(?!=))"""
    private const val NOT_LENGTH =
        """(?:%|°|deg|x${END}|×|times|percent|parts?${END}|rules?${END}|boxes${END})"""
    private const val UNKNOWN_UNIT =
        """(?:millimetrs|centimetrs|microns|micron|cms|mms|inchs|ins|metrs|feet|foot|ft|yards|yard|yds|yd|kms|km|mils|mil|nm|um|µm|μm|in\.)"""
    private const val MOVE_VERB_WORDS =
        """(?:move|moving|shift|shifting|push|pull|raise|raising|lower|lowering|lift|drop|slide|translate|offset)"""
    private const val PART_NAME =
        """(?:(?:the\s+)?(?:lidar(?:\s+dome)?|dome|turret|optical\s+sensor|optical\s+baffle|thermal\s+radiator|radiator|heat[-\s]?pipe|avionics(?:\s+bay)?|bay|core(?:\s+manifold)?|manifold|base\s+ring|berthing\s+collar|collar|base))"""
    private const val COVER_TOLERANCE_MM = 1e-3

    private val stops = listOf(
        LengthStop.NUMBER_FORMAT to Regex(
            """[0-9]\s*[,/]\s*[0-9]|(?<![0-9])\.[0-9]|[0-9]e[+-]?[0-9]|[㎜㎝]"""
        ),
        LengthStop.NUMBER_FORMAT to Regex(
            """${START}${NUM}\s*-?\s*${UNKNOWN_UNIT}${END}|${START}${NUM}\s*-?\s*'"""
        ),
        LengthStop.NUMBER_FORMAT to Regex(
            """${START}${NUM}\s*,\s*(?:and\s+|or\s+|then\s+)?${NUM}\s*-?\s*${UNIT}${END}"""
        ),
        LengthStop.NUMBER_FORMAT to Regex(
            """${START}${NUM}\s+(?:or|then)\s+${NUM}\s*-?\s*${UNIT}${END}"""
        ),
        LengthStop.NUMBER_FORMAT to Regex(
            """${START}${NUM}\s*-?\s*${UNIT}${END}[^.;]*?(?:,\s*(?:and\s+|or\s+|then\s+)?|\s+(?:and|or|then)\s+)${NUM}\s+(?:above|below|under|over|from|to|toward|between|across|beyond|near|inside|outside)${END}"""
        ),
        LengthStop.NUMBER_FORMAT to Regex(
            """${AT_LEAST}\s*[:=]?\s*${NUM}\s*-?\s*in${END}"""
        ),
        LengthStop.NUMBER_FORMAT to Regex(
            """${START}${NUM}\s*-?\s*in\s+(?:above|below|under|over|between|from|of|beside)${END}"""
        ),
        LengthStop.NUMBER_FORMAT to Regex(
            """=>|${START}${NUM}\s*\+|${START}${NUM}\s+or\s+more${END}|${START}${NUM}\s+minimum${END}"""
        ),
        LengthStop.NUMBER_WORD to Regex(
            """${WORD_START}${NUMBER_WORD}${END}[\s-]+(?:(?:and|a|an|of|${NUMBER_WORD})[\s-]+){0,3}(?:${LONG_UNIT})${END}"""
        ),
        LengthStop.RANGE to Regex(
            """${START}${NUM}\s*(?:${UNIT}${END})?\s*(?:-|to)\s*${NUM}\s*-?\s*${UNIT}${END}|between\s+${NUM}\s*(?:${UNIT}${END})?\s*and\s+${NUM}\s*-?\s*${UNIT}${END}"""
        ),
        LengthStop.UPPER_BOUND to Regex(
            """${WORD_START}(?:at most|no more than|not more than|no greater than|not greater than|not above|not over|not exceeding|no larger than|smaller than|fewer than|(?<!no )(?<!not )(?:less|smaller|lower|fewer)\s+than\s+or\s+equal\s+to|(?<!no )(?<!not )less than|under|below|up to|within|must not exceed|max(?:imum)?\.?(?:\s+of)?)(?:\s*[:=]\s*|\s+)${NUM}(?![0-9]|\.[0-9])(?!\s*-?\s*${NOT_LENGTH})"""
        ),
        LengthStop.UPPER_BOUND to Regex(
            """${WORD_START}(?:must\s+)?not\s+be\s+(?:greater\s+than|>(?!=))\s*${NUM}(?![0-9]|\.[0-9])(?!\s*-?\s*${NOT_LENGTH})"""
        ),
        LengthStop.UPPER_BOUND to Regex(
            """(?:<=|≤|<)\s*${NUM}(?![0-9]|\.[0-9])(?!\s*-?\s*${NOT_LENGTH})"""
        ),
        LengthStop.UPPER_BOUND to Regex(
            """${START}${NUM}(?:\s*-?\s*${UNIT})?\s+(?:max(?:imum)?|at\s+most|or\s+(?:less|under|below))${END}"""
        )
    )
    private val numberList = Regex("""${START}(${NUM}(?:\s*(?:and|&)\s*${NUM})+)\s*-?\s*(${UNIT})${END}""")
    private val numberInGroup = Regex(NUM)
    private val length = Regex("""${START}(${NUM})\s*-?\s*(${UNIT})${END}""")
    private val bare = Regex(
        """${AT_LEAST}\s*[:=]?\s*(${NUM})(?![0-9]|\.[0-9])(?!\s*-?\s*(?:${UNIT}${END}|${NOT_LENGTH}|and\s+[0-9]))"""
    )
    private val moveVerb = Regex("""${WORD_START}${MOVE_VERB_WORDS}${END}""")
    private val endsWithMinimum = Regex("""${AT_LEAST}\s*(?:[:=]\s*)?$""")
    private val numberTypes = setOf(Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER)

    private val clauseDelimiter = Regex("""[.;,]|${WORD_START}and${END}""")
    private val strongDelimiter = Regex("""[.;]""")
    private val blockerWords = Regex(
        """${WORD_START}(?:until|leaving|so|for|with|gap|room|clearance|space|between|above|below|under|over|from)${END}"""
    )
    private val toBlocker = Regex(
        """${WORD_START}to\s+(?:(?:get|have|leave|keep|create|gain|obtain|reach|hit|clear|fix)${END}|(?:the\s+)?(?:core(?:\s+manifold)?|manifold|dome|lidar(?:\s+dome)?|turret|avionics(?:\s+bay)?|bay|thermal\s+radiator|radiator|base(?:\s+ring)?|ring|collar|sensor|gap|room|clearance|space)${END})"""
    )
    private val toBeforeNumber = Regex("""${WORD_START}to\s*$""")
    private val negationBeforeMove = Regex(
        """(?:${WORD_START}(?:don't|do\s+not|doesn't|does\s+not|never(?:,\s*ever)?|avoid|instead\s+of|without|cannot|can't|not|no)${END})[^,.;]*?${WORD_START}${MOVE_VERB_WORDS}${END}[^,.;]*$"""
    )
    private val afterSimpleDirection = Regex(
        """^(?:outboard|inboard|up|upward|upwards|down|downward|downwards|left|right|forward|backward|backwards|back|out|in|horizontally|vertically|laterally)\z"""
    )
    private val afterAxisDirection = Regex("""^(?:along|on)\s+(?:the\s+)?[xyz](?:\s+axis)?\z""")
    private val afterToSide = Regex("""^to\s+the\s+(?:left|right|front|back)\z""")
    private val afterToward = Regex("""^towards?\s+${PART_NAME}\z""")
    private val afterAway = Regex("""^away\s+from\s+${PART_NAME}\z""")
    private val axisX = Regex(
        """${WORD_START}(?:outboard|inboard|left|right|lateral(?:ly)?|horizontal(?:ly)?|x[- ]?axis|along\s+(?:the\s+)?x(?:\s+axis)?|on\s+(?:the\s+)?x(?:\s+axis)?)${END}"""
    )
    private val axisY = Regex(
        """${WORD_START}(?:up|upward|upwards|down|downward|downwards|vertical(?:ly)?|axial|raise|raising|raised|lift|lifting|lifted|lower|lowering|lowered|drop|dropping|dropped|higher|y[- ]?axis|along\s+(?:the\s+)?y(?:\s+axis)?|on\s+(?:the\s+)?y(?:\s+axis)?)${END}"""
    )
    private val axisZ = Regex(
        """${WORD_START}(?:forward|backward|backwards|back|fore|aft|z[- ]?axis|along\s+(?:the\s+)?z(?:\s+axis)?|on\s+(?:the\s+)?z(?:\s+axis)?)${END}"""
    )
    private val leftWord = Regex("""${WORD_START}left${END}""")
    private val rightWord = Regex("""${WORD_START}right${END}""")
    private val outboardWord = Regex("""${WORD_START}outboard${END}""")
    private val inboardWord = Regex("""${WORD_START}inboard${END}""")
    private val positiveY = Regex(
        """${WORD_START}(?:raise|raising|raised|lift|lifting|lifted|up|upward|upwards|higher)${END}"""
    )
    private val negativeY = Regex(
        """${WORD_START}(?:lower|lowering|lowered|down|downward|downwards|drop|dropping|dropped)${END}"""
    )
    private val towardPhrase = Regex("""${WORD_START}towards?\s+""")
    private val awayFromPhrase = Regex("""${WORD_START}away\s+from\s+""")
    private val partPatterns = listOf(
        Regex("""${WORD_START}(?:lidar(?:\s+dome)?|dome|turret|optical\s+sensor|optical\s+baffle)${END}""") to PartId.LIDAR_DOME,
        Regex("""${WORD_START}(?:thermal\s+radiator|radiator|heat[-\s]?pipe)${END}""") to PartId.THERMAL_RADIATOR,
        Regex("""${WORD_START}(?:avionics(?:\s+bay)?|bay)${END}""") to PartId.AVIONICS_BAY,
        Regex("""${WORD_START}(?:core(?:\s+manifold)?|manifold)${END}""") to PartId.CORE_MANIFOLD,
        Regex("""${WORD_START}(?:base\s+ring|berthing\s+collar|collar|base)${END}""") to PartId.BASE_RING
    )

    private data class FoundNumber(val text: String, val mm: Double, val endAt: Int)

    private data class RichLength(
        val asked: AskedLength,
        val start: Int,
        val targetPart: PartId?,
        val axis: SectionAxis?,
        val sign: Int?
    )

    private sealed interface DetailedParse {
        data class Ok(val lengths: List<RichLength>) : DetailedParse
        data class Stopped(val reason: LengthStop) : DetailedParse
    }

    private data class MoveComponent(
        val partId: PartId,
        val axis: SectionAxis,
        val value: Double
    )

    private data class MoveContext(
        val targetPart: PartId?,
        val axis: SectionAxis?,
        val sign: Int?
    )

    fun parse(sentence: String): LengthParse = when (val detailed = parseDetailed(sentence)) {
        is DetailedParse.Ok -> LengthParse.Ok(detailed.lengths.map { it.asked })
        is DetailedParse.Stopped -> LengthParse.Stopped(detailed.reason)
    }

    private fun parseDetailed(sentence: String): DetailedParse {
        val text = sentence.lowercase(Locale.ROOT)
            .replace('–', '-').replace('—', '-').replace('−', '-')
            .replace('“', '"').replace('”', '"').replace('″', '"')
            .replace('’', '\'').replace('‘', '\'')
        val strangeDigit = text.codePoints()
            .anyMatch { it !in 0x30..0x39 && Character.getType(it).toByte() in numberTypes }
        if (strangeDigit) return DetailedParse.Stopped(LengthStop.NUMBER_FORMAT)
        stops.firstOrNull { it.second.containsMatchIn(text) }?.let { return DetailedParse.Stopped(it.first) }

        // One length per start position: `length` overrides a number list; `bare` fills a free position.
        val found = sortedMapOf<Int, FoundNumber>()
        for (m in numberList.findAll(text)) {
            val groupStart = m.groups[1]!!.range.first
            val numbers = m.groupValues[1]
            val unit = m.groupValues[2]
            for (number in numberInGroup.findAll(numbers)) {
                val start = groupStart + number.range.first
                val endAt = groupStart + number.range.last + 1
                found[start] = FoundNumber("${number.value} $unit", number.value.toDouble() * factor(unit), endAt)
            }
        }
        for (m in length.findAll(text)) {
            val (number, unit) = m.destructured
            found[m.groups[1]!!.range.first] = FoundNumber(m.value, number.toDouble() * factor(unit), m.range.last + 1)
        }
        for (m in bare.findAll(text)) {
            val start = m.groups[1]!!.range.first
            found.putIfAbsent(
                start,
                FoundNumber(m.groupValues[1], m.groupValues[1].toDouble(), m.groups[1]!!.range.last + 1)
            )
        }
        for (start in found.keys) {
            val beforeSegment = text.substring(segmentStart(text, start), start)
            if (negationBeforeMove.containsMatchIn(beforeSegment)) {
                return DetailedParse.Stopped(LengthStop.NUMBER_FORMAT)
            }
        }
        if (found.size > 4) return DetailedParse.Stopped(LengthStop.TOO_MANY)
        return DetailedParse.Ok(found.map { (at, value) -> classify(text, at, value) })
    }

    private fun classify(text: String, at: Int, value: FoundNumber): RichLength {
        val start = clauseStart(text, at)
        val end = clauseEnd(text, value.endAt)
        val clauseText = text.substring(start, end)
        val relativeAt = at - start
        val clauseBefore = clauseText.substring(0, relativeAt)
        val afterClause = clauseText.substring(value.endAt - start).trim()
        val verb = moveVerb.findAll(clauseBefore).lastOrNull()
        if (verb != null && !endsWithMinimum.containsMatchIn(clauseBefore)) {
            val between = clauseBefore.substring(verb.range.last + 1)
            val blocked = blockerWords.containsMatchIn(between) || toBlocker.containsMatchIn(between) ||
                toBeforeNumber.containsMatchIn(between)
            if (!blocked && isRecognizedDirectionAfter(afterClause)) {
                val context = moveContext(
                    clauseText = clauseText,
                    relativeAt = relativeAt,
                    verbEndRelative = verb.range.last + 1,
                    clauseBefore = clauseBefore,
                    afterClause = afterClause
                )
                if (context.targetPart != null && context.axis != null && context.sign != null) {
                    return RichLength(
                        asked = AskedLength(value.text, value.mm, LengthKind.MOVE),
                        start = at,
                        targetPart = context.targetPart,
                        axis = context.axis,
                        sign = context.sign
                    )
                }
            }
        }
        return RichLength(
            asked = AskedLength(value.text, value.mm, LengthKind.CLEARANCE),
            start = at,
            targetPart = null,
            axis = null,
            sign = null
        )
    }

    private fun isRecognizedDirectionAfter(after: String): Boolean {
        if (after.isEmpty()) return true
        return afterSimpleDirection.matches(after) ||
            afterAxisDirection.matches(after) ||
            afterToSide.matches(after) ||
            afterToward.matches(after) ||
            afterAway.matches(after)
    }

    private fun moveContext(
        clauseText: String,
        relativeAt: Int,
        verbEndRelative: Int,
        clauseBefore: String,
        afterClause: String
    ): MoveContext {
        val targetPart = movingPart(clauseText, relativeAt, verbEndRelative)
        val local = "$clauseBefore $afterClause"
        val axes = mutableSetOf<SectionAxis>()
        if (axisX.containsMatchIn(local)) axes += SectionAxis.X_LATERAL
        if (axisY.containsMatchIn(local)) axes += SectionAxis.Y_AXIAL
        if (axisZ.containsMatchIn(local)) axes += SectionAxis.Z_FORE_AFT
        val directionalHints = mutableListOf<Pair<SectionAxis, Int>>()
        for (match in towardPhrase.findAll(clauseText)) {
            val target = firstPartMention(clauseText.substring(match.range.last + 1))
            if (target != null && targetPart != null) {
                directionBetween(targetPart, target, toward = true)?.let { directionalHints += it }
            }
        }
        for (match in awayFromPhrase.findAll(clauseText)) {
            val target = firstPartMention(clauseText.substring(match.range.last + 1))
            if (target != null && targetPart != null) {
                directionBetween(targetPart, target, toward = false)?.let { directionalHints += it }
            }
        }
        for ((hintAxis, _) in directionalHints) axes += hintAxis
        val axis = axes.singleOrNull()
        val signs = mutableSetOf<Int>()
        explicitSign(clauseBefore)?.let { signs += it }
        for ((hintAxis, hintSign) in directionalHints) {
            if (axis == hintAxis) signs += hintSign
        }
        when (axis) {
            SectionAxis.X_LATERAL -> {
                if (leftWord.containsMatchIn(local)) signs += -1
                if (rightWord.containsMatchIn(local)) signs += 1
                if (outboardWord.containsMatchIn(local)) {
                    outboardSign(targetPart)?.let { signs += it }
                }
                if (inboardWord.containsMatchIn(local)) {
                    outboardSign(targetPart)?.let { signs += -it }
                }
            }
            SectionAxis.Y_AXIAL -> {
                if (positiveY.containsMatchIn(local)) signs += 1
                if (negativeY.containsMatchIn(local)) signs += -1
            }
            SectionAxis.Z_FORE_AFT, null -> Unit
        }
        return MoveContext(targetPart, axis, signs.singleOrNull())
    }

    private fun movingPart(clauseText: String, relativeAt: Int, verbEndRelative: Int): PartId? {
        val mentions = mutableListOf<Pair<Int, PartId>>()
        for ((regex, partId) in partPatterns) {
            for (match in regex.findAll(clauseText)) {
                mentions += match.range.first to partId
            }
        }
        val afterVerb = mentions.filter { it.first >= verbEndRelative }
        if (afterVerb.isNotEmpty()) return afterVerb.minByOrNull { it.first }?.second
        val before = mentions.filter { it.first < relativeAt }.maxByOrNull { it.first }
        if (before != null) return before.second
        return mentions.filter { it.first > relativeAt }.minByOrNull { it.first }?.second
    }

    private fun firstPartMention(text: String): PartId? {
        var best: Pair<Int, PartId>? = null
        for ((regex, partId) in partPatterns) {
            val match = regex.find(text) ?: continue
            val candidate = match.range.first to partId
            if (best == null || candidate.first < best!!.first) best = candidate
        }
        return best?.second
    }

    private fun explicitSign(clauseBefore: String): Int? {
        var index = clauseBefore.length - 1
        while (index >= 0 && clauseBefore[index].isWhitespace()) index--
        if (index < 0) return null
        return when (clauseBefore[index]) {
            '+' -> 1
            '-' -> -1
            else -> null
        }
    }

    private fun outboardSign(part: PartId?): Int? = when (part) {
        PartId.AVIONICS_BAY -> -1
        PartId.THERMAL_RADIATOR -> 1
        else -> null
    }

    private fun directionBetween(mover: PartId, target: PartId, toward: Boolean): Pair<SectionAxis, Int>? {
        if (mover == target) return null
        val moverPart = GeometryBaseCatalog.baseParts.firstOrNull { it.partId == mover } ?: return null
        val targetPart = GeometryBaseCatalog.baseParts.firstOrNull { it.partId == target } ?: return null
        val rule = GeometryBaseCatalog.baseRules.firstOrNull {
            (it.partA == mover && it.partB == target) || (it.partA == target && it.partB == mover)
        }
        val axis = rule?.axis ?: run {
            val dx = abs(targetPart.centerMeters.x - moverPart.centerMeters.x)
            val dy = abs(targetPart.centerMeters.y - moverPart.centerMeters.y)
            val dz = abs(targetPart.centerMeters.z - moverPart.centerMeters.z)
            when {
                dx >= dy && dx >= dz -> SectionAxis.X_LATERAL
                dy >= dx && dy >= dz -> SectionAxis.Y_AXIAL
                else -> SectionAxis.Z_FORE_AFT
            }
        }
        val delta = when (axis) {
            SectionAxis.X_LATERAL -> targetPart.centerMeters.x - moverPart.centerMeters.x
            SectionAxis.Y_AXIAL -> targetPart.centerMeters.y - moverPart.centerMeters.y
            SectionAxis.Z_FORE_AFT -> targetPart.centerMeters.z - moverPart.centerMeters.z
        }
        if (abs(delta) <= 1e-6f) return null
        val sign = if (delta > 0f) 1 else -1
        return axis to (if (toward) sign else -sign)
    }

    private fun clauseStart(text: String, at: Int): Int {
        val match = clauseDelimiter.findAll(text).filter { it.range.last < at }.lastOrNull()
        return match?.range?.last?.plus(1) ?: 0
    }

    private fun clauseEnd(text: String, from: Int): Int {
        val match = clauseDelimiter.findAll(text).firstOrNull { it.range.first >= from }
        return match?.range?.first ?: text.length
    }

    private fun segmentStart(text: String, at: Int): Int {
        val match = strongDelimiter.findAll(text).filter { it.range.last < at }.lastOrNull()
        return match?.range?.last?.plus(1) ?: 0
    }

    /** Lengths the answer leaves without support. Empty means everything is covered. */
    fun uncovered(sentence: String, request: ChangeRequest): List<AskedLength> {
        val asked = when (val detailed = parseDetailed(sentence)) {
            // Largest first: a 40 mm rule answers "at least 40 mm", not "the 22 mm cable".
            is DetailedParse.Ok -> detailed.lengths.sortedByDescending { it.asked.mm }
            // Never sent, so never reached. Refuse anyway.
            is DetailedParse.Stopped -> return listOf(AskedLength(sentence, 0.0, LengthKind.CLEARANCE))
        }
        val gaps = request.rules.map { it.minGapMm }
        val moves = request.moves.flatMap { move ->
            listOf(
                MoveComponent(move.partId, SectionAxis.X_LATERAL, move.dxMm),
                MoveComponent(move.partId, SectionAxis.Y_AXIAL, move.dyMm),
                MoveComponent(move.partId, SectionAxis.Z_FORE_AFT, move.dzMm)
            )
        }.filter { abs(it.value) > 1e-6 }
        fun covers(support: Int, length: RichLength): Boolean =
            if (support < gaps.size) {
                length.asked.kind != LengthKind.MOVE && gaps[support] >= length.asked.mm - COVER_TOLERANCE_MM
            } else {
                val component = moves[support - gaps.size]
                length.asked.kind == LengthKind.MOVE &&
                    abs(abs(component.value) - length.asked.mm) <= COVER_TOLERANCE_MM &&
                    (length.targetPart == null || component.partId == length.targetPart) &&
                    (length.axis == null || component.axis == length.axis) &&
                    (length.sign == null || (if (component.value > 0) 1 else -1) == length.sign)
            }

        fun fewestLeft(index: Int, used: Set<Int>): List<RichLength> {
            if (index == asked.size) return emptyList()
            val choices = (0 until gaps.size + moves.size)
                .filter { it !in used && covers(it, asked[index]) }
                .map { fewestLeft(index + 1, used + it) }
                .toMutableList()
            choices.add(listOf(asked[index]) + fewestLeft(index + 1, used))
            return choices.minBy { it.size }
        }
        return fewestLeft(0, emptySet()).map { it.asked }
    }

    private fun factor(unit: String): Double = when {
        unit == "\"" || unit.startsWith("inch") -> 25.4
        unit == "mm" || unit.startsWith("milli") -> 1.0
        unit == "cm" || unit.startsWith("centi") -> 10.0
        else -> 1000.0
    }
}
