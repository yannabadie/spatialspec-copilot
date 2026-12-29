package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.copilot.ai.AskedLength
import com.yannabadie.spatialspeccopilot.copilot.ai.LengthKind
import com.yannabadie.spatialspeccopilot.copilot.ai.LengthParse
import com.yannabadie.spatialspeccopilot.copilot.ai.LengthStop
import com.yannabadie.spatialspeccopilot.copilot.ai.SentenceLengths
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceLengthsTest {

    private fun contractsDir(): File {
        val candidates = listOf(
            File("../contracts/change-request-v1"),
            File("contracts/change-request-v1")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Missing contracts/change-request-v1 from ${File(".").absolutePath}")
    }

    private fun request(
        moves: List<AiMove> = emptyList(),
        rules: List<AiRule> = emptyList()
    ): ChangeRequest = ChangeRequest(
        moves = moves,
        rules = rules,
        view = AiView.NONE,
        assumptions = emptyList(),
        feasibleClaim = true,
        explanation = ""
    )

    @Test
    fun everyContractLengthCaseMatches() {
        val root = PureKotlinJson.parse(File(contractsDir(), "length_cases.json").readText())
            .asObjectOrThrow("length cases")
        assertEquals("spatialspec.length-cases/1", root.requireString("schema"))
        val cases = root.requireArray("cases")
        assertEquals(62, cases.size)
        var index = 0
        for (value in cases) {
            val case = value as JsonObject
            val text = case.requireString("text")
            val parsed = SentenceLengths.parse(text)
            if (case.containsKey("stop")) {
                val expected = LengthStop.valueOf(case.requireString("stop"))
                assertTrue("case $index '$text' expected $expected but was $parsed", parsed is LengthParse.Stopped)
                assertEquals("case $index '$text'", expected, (parsed as LengthParse.Stopped).reason)
            } else {
                assertTrue("case $index '$text' expected Ok but was $parsed", parsed is LengthParse.Ok)
                val expected = case.requireArray("lengths").map { entry ->
                    val parts = entry as PureKotlinJson.JsonArray
                    AskedLength(
                        text = (parts.items[0] as PureKotlinJson.JsonString).value,
                        mm = (parts.items[1] as PureKotlinJson.JsonNumber).value,
                        kind = LengthKind.valueOf((parts.items[2] as PureKotlinJson.JsonString).value)
                    )
                }
                val actual = (parsed as LengthParse.Ok).lengths
                assertEquals("case $index '$text' size", expected.size, actual.size)
                for (i in expected.indices) {
                    assertEquals("case $index '$text' text $i", expected[i].text, actual[i].text)
                    assertEquals("case $index '$text' mm $i", expected[i].mm, actual[i].mm, 1e-9)
                    assertEquals("case $index '$text' kind $i", expected[i].kind, actual[i].kind)
                }
            }
            index++
        }
    }

    @Test
    fun uncoveredRequiresOneSupportPerLengthAndNeverUsesExistingRules() {
        val sentence = "Give the avionics bay at least 45 mm of lateral clearance from the core and at least 30 mm of vertical clearance below the LiDAR dome."
        val twoRules = request(
            rules = listOf(
                AiRule(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD, SectionAxis.X_LATERAL, 45.0, "a"),
                AiRule(PartId.LIDAR_DOME, PartId.AVIONICS_BAY, SectionAxis.Y_AXIAL, 30.0, "b")
            )
        )
        assertEquals(emptyList<AskedLength>(), SentenceLengths.uncovered(sentence, twoRules))
        val oneRule = request(rules = listOf(twoRules.rules[0]))
        assertEquals(listOf("30 mm"), SentenceLengths.uncovered(sentence, oneRule).map { it.text })
        val noRules = request()
        assertEquals(listOf("45 mm", "30 mm"), SentenceLengths.uncovered(sentence, noRules).map { it.text })
        val slightlyLow = request(rules = listOf(twoRules.rules[0].copy(minGapMm = 44.94)))
        assertEquals(listOf("45 mm"), SentenceLengths.uncovered(sentence, slightlyLow).map { it.text })
        val belowOldTolerance = request(rules = listOf(twoRules.rules[0].copy(minGapMm = 44.95)))
        assertEquals(listOf("45 mm"), SentenceLengths.uncovered("at least 45 mm", belowOldTolerance).map { it.text })
        val withinTolerance = request(rules = listOf(twoRules.rules[0].copy(minGapMm = 44.9995)))
        assertEquals(emptyList<AskedLength>(), SentenceLengths.uncovered("at least 45 mm", withinTolerance))
    }

    @Test
    fun moveLengthsNeedAMatchingMoveComponent() {
        val sentence = "Move the bay 12 mm outboard"
        assertEquals(
            emptyList<AskedLength>(),
            SentenceLengths.uncovered(sentence, request(moves = listOf(AiMove(PartId.AVIONICS_BAY, -12.0, 0.0, 0.0))))
        )
        assertEquals(
            listOf("12 mm"),
            SentenceLengths.uncovered(sentence, request(moves = listOf(AiMove(PartId.AVIONICS_BAY, -30.0, 0.0, 0.0)))).map { it.text }
        )
        assertEquals(
            listOf("12 mm"),
            SentenceLengths.uncovered(sentence, request()).map { it.text }
        )
        val clearanceOnly = request(
            rules = listOf(AiRule(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD, SectionAxis.X_LATERAL, 30.0, "r"))
        )
        assertEquals(listOf("12 mm"), SentenceLengths.uncovered(sentence, clearanceOnly).map { it.text })
        assertEquals(
            listOf("12 mm"),
            SentenceLengths.uncovered(
                sentence,
                request(moves = listOf(AiMove(PartId.AVIONICS_BAY, 12.0, 0.0, 0.0)))
            ).map { it.text }
        )
    }

    @Test
    fun stoppedParseLeavesEveryLengthUncovered() {
        val uncovered = SentenceLengths.uncovered("thirty millimetres", request())
        assertEquals(1, uncovered.size)
        assertEquals(LengthKind.CLEARANCE, uncovered[0].kind)
    }

    @Test
    fun longSentenceWithFiveLengthsStopsWithTooMany() {
        assertEquals(
            LengthParse.Stopped(LengthStop.TOO_MANY),
            SentenceLengths.parse("1 mm 2 mm 3 mm 4 mm 5 mm")
        )
    }

    @Test
    fun heliumLengthRegressionCases() {
        val root = PureKotlinJson.parse(AiTestFixtures.testResource("helium_regression_cases.json").readText())
            .asObjectOrThrow("helium regression cases")
        val cases = root.requireArray("lengths")
        assertEquals(30, cases.size)
        for (value in cases) {
            val case = value as JsonObject
            val id = case.requireString("id")
            val text = case.requireString("text")
            val parsed = SentenceLengths.parse(text)
            if (case.containsKey("stop")) {
                val expected = LengthStop.valueOf(case.requireString("stop"))
                assertTrue("$id expected $expected but was $parsed", parsed is LengthParse.Stopped)
                assertEquals(id, expected, (parsed as LengthParse.Stopped).reason)
            } else {
                assertTrue("$id expected Ok but was $parsed", parsed is LengthParse.Ok)
                val expected = case.requireArray("lengths").map { entry ->
                    val parts = entry as PureKotlinJson.JsonArray
                    AskedLength(
                        text = (parts.items[0] as PureKotlinJson.JsonString).value,
                        mm = (parts.items[1] as PureKotlinJson.JsonNumber).value,
                        kind = LengthKind.valueOf((parts.items[2] as PureKotlinJson.JsonString).value)
                    )
                }
                val actual = (parsed as LengthParse.Ok).lengths
                assertEquals("$id size", expected.size, actual.size)
                for (i in expected.indices) {
                    assertEquals("$id text $i", expected[i].text, actual[i].text)
                    assertEquals("$id mm $i", expected[i].mm, actual[i].mm, 1e-9)
                    assertEquals("$id kind $i", expected[i].kind, actual[i].kind)
                }
            }
        }
    }

    @Test
    fun fableGaLengthRegressionCases() {
        val root = PureKotlinJson.parse(AiTestFixtures.testResource("fable_ga_regression_cases.json").readText())
            .asObjectOrThrow("fable regression cases")
        val cases = root.requireArray("lengths")
        assertEquals(154, cases.size)
        for (value in cases) {
            val case = value as JsonObject
            val id = case.requireString("id")
            val text = case.requireString("text")
            val parsed = SentenceLengths.parse(text)
            if (case.containsKey("stop")) {
                val expected = LengthStop.valueOf(case.requireString("stop"))
                assertTrue("$id expected $expected but was $parsed", parsed is LengthParse.Stopped)
                assertEquals(id, expected, (parsed as LengthParse.Stopped).reason)
            } else {
                assertTrue("$id expected Ok but was $parsed", parsed is LengthParse.Ok)
                val expected = case.requireArray("lengths").map { entry ->
                    val parts = entry as PureKotlinJson.JsonArray
                    AskedLength(
                        text = (parts.items[0] as PureKotlinJson.JsonString).value,
                        mm = (parts.items[1] as PureKotlinJson.JsonNumber).value,
                        kind = LengthKind.valueOf((parts.items[2] as PureKotlinJson.JsonString).value)
                    )
                }
                val actual = (parsed as LengthParse.Ok).lengths
                assertEquals("$id size", expected.size, actual.size)
                for (i in expected.indices) {
                    assertEquals("$id text $i", expected[i].text, actual[i].text)
                    assertEquals("$id mm $i", expected[i].mm, actual[i].mm, 1e-9)
                    assertEquals("$id kind $i", expected[i].kind, actual[i].kind)
                }
            }
        }
    }

    @Test
    fun movePartGuardRejectsSameAxisAndSignOnWrongPart() {
        val sentence = "Raise the LiDAR dome 8 mm."
        val wrongPart = request(moves = listOf(AiMove(PartId.AVIONICS_BAY, 0.0, 8.0, 0.0)))
        assertEquals(listOf("8 mm"), SentenceLengths.uncovered(sentence, wrongPart).map { it.text })
        val rightPart = request(moves = listOf(AiMove(PartId.LIDAR_DOME, 0.0, 8.0, 0.0)))
        assertEquals(emptyList<AskedLength>(), SentenceLengths.uncovered(sentence, rightPart))
    }

    @Test
    fun purposeBeforeNumberGuardFallsBackToClearance() {
        val sentence = "Move the bay until 12 mm outboard."
        assertEquals(
            LengthParse.Ok(listOf(AskedLength("12 mm", 12.0, LengthKind.CLEARANCE))),
            SentenceLengths.parse(sentence)
        )
        val moved = request(moves = listOf(AiMove(PartId.AVIONICS_BAY, -12.0, 0.0, 0.0)))
        assertEquals(listOf("12 mm"), SentenceLengths.uncovered(sentence, moved).map { it.text })
    }

    @Test
    fun afterDirectionMustBeRecognizedAndKnown() {
        assertEquals(
            LengthParse.Ok(listOf(AskedLength("12 mm", 12.0, LengthKind.CLEARANCE))),
            SentenceLengths.parse("Move the bay 12 mm toward the lamp.")
        )
        assertEquals(
            LengthParse.Ok(listOf(AskedLength("12 mm", 12.0, LengthKind.CLEARANCE))),
            SentenceLengths.parse("Move the bay 12 mm along X.")
        )
        assertEquals(
            LengthParse.Ok(listOf(AskedLength("12 mm", 12.0, LengthKind.MOVE))),
            SentenceLengths.parse("Move the bay 12 mm outboard.")
        )
    }

    @Test
    fun negativeMovePhrasesStopWithNumberFormat() {
        for (sentence in listOf(
            "Don\u2019t move the avionics bay 12 mm; leave R1 alone.",
            "Do not move the avionics bay 12 mm; leave R1 alone.",
            "Never, ever move the avionics bay 12 mm.",
            "Avoid moving the avionics bay 12 mm.",
            "Instead of moving the avionics bay 12 mm, keep it.",
            "without moving the avionics bay 12 mm"
        )) {
            assertEquals(sentence, LengthParse.Stopped(LengthStop.NUMBER_FORMAT), SentenceLengths.parse(sentence))
        }
        assertEquals(
            LengthParse.Ok(listOf(AskedLength("12 mm", 12.0, LengthKind.MOVE))),
            SentenceLengths.parse("Move the bay 12 mm outboard; leave R1 alone, don't move the dome.")
        )
    }
}
