package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonArray
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonString
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonValue
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRequestSerializer
import com.yannabadie.spatialspeccopilot.copilot.ai.CanaryMatcher
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRequestCanaryTest {

    private fun contractsDir(): File {
        val candidates = listOf(
            File("../contracts/change-request-v1"),
            File("contracts/change-request-v1")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Missing contracts/change-request-v1 from ${File(".").absolutePath}")
    }

    private fun keyPaths(value: JsonValue, prefix: String = ""): Set<String> {
        val paths = mutableSetOf<String>()
        when (value) {
            is JsonObject -> for ((key, child) in value.fields) {
                val path = if (prefix.isEmpty()) key else "$prefix.$key"
                paths += path
                paths += keyPaths(child, path)
            }
            is JsonArray -> value.items.forEach { item ->
                paths += keyPaths(item, "$prefix[]")
            }
            else -> Unit
        }
        return paths
    }

    private fun numbers(value: JsonValue): List<Double> = when (value) {
        is PureKotlinJson.JsonNumber -> listOf(value.value)
        is JsonObject -> value.fields.values.flatMap { numbers(it) }
        is JsonArray -> value.items.flatMap { numbers(it) }
        else -> emptyList()
    }

    private fun mm(meters: Float): Double = Math.round(meters * 1000.0 * 1000.0).toDouble() / 1000.0

    private fun catalogNumbersMm(): Set<Double> {
        val allowed = mutableSetOf<Double>()
        for (part in GeometryBaseCatalog.baseParts) {
            allowed += mm(part.centerMeters.x)
            allowed += mm(part.centerMeters.y)
            allowed += mm(part.centerMeters.z)
            allowed += mm(part.sizeMeters.x)
            allowed += mm(part.sizeMeters.y)
            allowed += mm(part.sizeMeters.z)
        }
        for (rule in GeometryBaseCatalog.baseRules) {
            allowed += Math.round(rule.requiredMm * 1000.0).toDouble() / 1000.0
        }
        return allowed
    }

    private fun assertCanary(level: DesignLevel, tableWidthM: Float?, tableDepthM: Float?) {
        val serialized = AiRequestSerializer.serialize("x", level, tableWidthM, tableDepthM)
        val root = PureKotlinJson.parse(serialized).asObjectOrThrow("request")
        val expectedPaths = mutableSetOf(
            "schema", "design_level", "parts", "parts[].id", "parts[].center_mm", "parts[].size_mm",
            "rules", "rules[].id", "rules[].part_a", "rules[].part_b", "rules[].axis", "rules[].min_gap_mm",
            "table_mm", "sentence"
        )
        if (tableWidthM != null && tableDepthM != null) {
            expectedPaths += setOf("table_mm.width", "table_mm.depth")
        }
        assertEquals(expectedPaths, keyPaths(root))

        // Every geometry number is a catalog value; table dimensions are the only extra numbers.
        val tableNumbers = setOfNotNull(
            tableWidthM?.let { mm(it) },
            tableDepthM?.let { mm(it) }
        )
        val designLevel = (root.fields["design_level"] as PureKotlinJson.JsonNumber).value
        assertEquals(level.wire.toDouble(), designLevel, 0.0)
        val allowed = catalogNumbersMm() + tableNumbers
        for (number in numbers(root)) {
            if (number == designLevel) continue
            assertTrue("Unexpected number $number in $serialized", number in allowed)
        }

        val canary = PureKotlinJson.parse(File(contractsDir(), "canary_v1.json").readText())
            .asObjectOrThrow("canary")
        val words = canary.requireArray("words").map { (it as JsonString).value }
        assertEquals(11, words.size)
        for (word in words) {
            assertFalse("Forbidden canary word '$word' in $serialized", CanaryMatcher.containsWord(serialized, word))
        }
    }

    @Test
    fun requestCarriesNoComputedValueForLevelOneAndTwoWithAndWithoutTable() {
        for (level in DesignLevel.entries) {
            assertCanary(level, 1.56f, 0.93f)
            assertCanary(level, null, null)
        }
    }

    @Test
    fun requestNeverContainsASolverValueAsAWholeNumber() {
        val canary = PureKotlinJson.parse(File(contractsDir(), "canary_v1.json").readText())
            .asObjectOrThrow("canary")
        val numbers = canary.requireArray("numbers").map { (it as JsonString).value }
        for (level in DesignLevel.entries) {
            for ((width, depth) in listOf(1.56f to 0.93f, null to null)) {
                val serialized = AiRequestSerializer.serialize("x", level, width, depth)
                for (value in numbers) {
                    assertFalse(
                        "Computed value $value leaked in $serialized",
                        CanaryMatcher.containsNumber(serialized, value)
                    )
                }
            }
        }
    }

    @Test
    fun heliumCanaryWordRegressionCases() {
        val root = PureKotlinJson.parse(AiTestFixtures.testResource("helium_regression_cases.json").readText())
            .asObjectOrThrow("helium regression cases")
        val cases = root.requireArray("canary")
        assertEquals(8, cases.size)
        for (value in cases) {
            val case = value as JsonObject
            val id = case.requireString("id")
            val text = case.requireString("text")
            val word = case.requireString("word")
            val expected = (case.fields.getValue("match") as PureKotlinJson.JsonBool).value
            assertEquals("$id", expected, CanaryMatcher.containsWord(text, word))
        }
    }

    @Test
    fun canaryWordMatchingRequiresWholeWordsAndExactCase() {
        assertFalse(CanaryMatcher.containsWord("clearance", "CLEAR"))
        assertFalse(CanaryMatcher.containsWord("CLEARANCE", "CLEAR"))
        assertFalse(CanaryMatcher.containsWord("clear", "CLEAR"))
        assertTrue(CanaryMatcher.containsWord("CLEAR", "CLEAR"))
        assertTrue(CanaryMatcher.containsWord("x CLEAR y", "CLEAR"))
        assertTrue(CanaryMatcher.containsWord("(CLEAR)", "CLEAR"))
        assertFalse(CanaryMatcher.containsWord("CLEARED", "CLEAR"))
        assertTrue(CanaryMatcher.containsWord("BLOCKED", "BLOCKED"))
        assertFalse(CanaryMatcher.containsWord("BLOCKEDLY", "BLOCKED"))
    }

    @Test
    fun frozenPromptAndExampleFilesContainNoCanaryWordUnderStrictBoundaries() {
        val canary = PureKotlinJson.parse(File(contractsDir(), "canary_v1.json").readText())
            .asObjectOrThrow("canary")
        val words = canary.requireArray("words").map { (it as JsonString).value }
        for (name in listOf(
            "system_v1.txt",
            "user_v1.txt",
            "response_schema_v1.json",
            "user_example_l2.txt",
            "user_example_l1_no_table.txt"
        )) {
            val text = File(contractsDir(), name).readText()
            for (word in words) {
                assertFalse("$name matched canary word '$word'", CanaryMatcher.containsWord(text, word))
            }
        }
    }

    @Test
    fun canaryNumberMatchingRequiresACompleteNumber() {
        assertTrue(CanaryMatcher.containsNumber("margin -12.0 mm", "-12.0"))
        assertFalse(CanaryMatcher.containsNumber("margin -12.05 mm", "-12.0"))
        assertFalse(CanaryMatcher.containsNumber("center -12 mm", "-12.0"))
        assertTrue(CanaryMatcher.containsNumber("best 83.0 mm", "83.0"))
        assertFalse(CanaryMatcher.containsNumber("best 83.05 mm", "83.0"))
    }
}
