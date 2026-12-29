package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.ai.ChangeRequestParse
import com.yannabadie.spatialspeccopilot.copilot.ai.ChangeRequestParser
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangeRequestParserTest {

    private val referenceAnswer = """
        {
          "moves": [
            {"part_id": "AVIONICS_BAY", "dx_mm": -26, "dy_mm": -18, "dz_mm": 0},
            {"part_id": "LIDAR_DOME", "dx_mm": 0, "dy_mm": 8, "dz_mm": 0}
          ],
          "rules": [
            {"part_a": "AVIONICS_BAY", "part_b": "CORE_MANIFOLD", "axis": "X", "min_gap_mm": 45, "description": "Lateral clearance to the core"},
            {"part_a": "LIDAR_DOME", "part_b": "AVIONICS_BAY", "axis": "Y", "min_gap_mm": 30, "description": "Vertical clearance below the dome"}
          ],
          "view": "NONE",
          "assumptions": [],
          "feasible_claim": true,
          "explanation": "The avionics bay moves outboard and down, and the dome uses its full riser travel."
        }
    """.trimIndent()

    private fun valid(
        moves: String = "[]",
        rules: String = "[]",
        view: String = "\"NONE\"",
        assumptions: String = "[]",
        feasibleClaim: String = "false",
        explanation: String = "\"ok\""
    ): String =
        "{\"moves\":$moves,\"rules\":$rules,\"view\":$view,\"assumptions\":$assumptions,\"feasible_claim\":$feasibleClaim,\"explanation\":$explanation}"

    private fun invalidCode(raw: String): String {
        val parsed = ChangeRequestParser.parse(raw)
        assertTrue("expected Invalid for $raw but got $parsed", parsed is ChangeRequestParse.Invalid)
        return (parsed as ChangeRequestParse.Invalid).code.name
    }

    @Test
    fun acceptsTheReferenceAnswer() {
        val parsed = ChangeRequestParser.parse(referenceAnswer)
        assertTrue(parsed is ChangeRequestParse.Ok)
        val value = (parsed as ChangeRequestParse.Ok).value
        assertEquals(2, value.moves.size)
        val bay = value.moves[0]
        assertEquals(PartId.AVIONICS_BAY, bay.partId)
        assertEquals(-26.0, bay.dxMm, 0.0)
        assertEquals(-18.0, bay.dyMm, 0.0)
        assertEquals(0.0, bay.dzMm, 0.0)
        val dome = value.moves[1]
        assertEquals(PartId.LIDAR_DOME, dome.partId)
        assertEquals(8.0, dome.dyMm, 0.0)
        assertEquals(
            listOf(
                AiRule(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD, SectionAxis.X_LATERAL, 45.0, "Lateral clearance to the core"),
                AiRule(PartId.LIDAR_DOME, PartId.AVIONICS_BAY, SectionAxis.Y_AXIAL, 30.0, "Vertical clearance below the dome")
            ),
            value.rules
        )
        assertEquals(AiView.NONE, value.view)
        assertEquals(emptyList<String>(), value.assumptions)
        assertEquals(true, value.feasibleClaim)
        assertEquals("The avionics bay moves outboard and down, and the dome uses its full riser travel.", value.explanation)
    }

    @Test
    fun acceptsMinimalAnswerAndMapsEveryViewAndAxis() {
        val parsed = ChangeRequestParser.parse(valid())
        assertTrue(parsed is ChangeRequestParse.Ok)
        val value = (parsed as ChangeRequestParse.Ok).value
        assertTrue(value.moves.isEmpty())
        assertTrue(value.rules.isEmpty())
        assertEquals(AiView.NONE, value.view)
        assertEquals(false, value.feasibleClaim)

        for (view in listOf("EXPLODE", "SECTION", "ISOLATE", "NONE")) {
            val ok = ChangeRequestParser.parse(valid(view = "\"$view\""))
            assertTrue(ok is ChangeRequestParse.Ok)
            assertEquals(view, (ok as ChangeRequestParse.Ok).value.view.name)
        }
        val axes = ChangeRequestParser.parse(
            valid(
                rules = "[" +
                    "{\"part_a\":\"BASE_RING\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":10,\"description\":\"a\"}," +
                    "{\"part_a\":\"THERMAL_RADIATOR\",\"part_b\":\"LIDAR_DOME\",\"axis\":\"Z\",\"min_gap_mm\":20,\"description\":\"b\"}" +
                    "]"
            )
        )
        assertTrue(axes is ChangeRequestParse.Ok)
        assertEquals(
            listOf(SectionAxis.X_LATERAL, SectionAxis.Z_FORE_AFT),
            (axes as ChangeRequestParse.Ok).value.rules.map { it.axis }
        )
    }

    @Test
    fun rejectsMarkdownFences() {
        val fenced = "```json\n$referenceAnswer\n```"
        assertEquals("NOT_JSON", invalidCode(fenced))
    }

    @Test
    fun rejectsTruncatedJson() {
        val truncated = referenceAnswer.dropLast(10)
        assertEquals("NOT_JSON", invalidCode(truncated))
    }

    @Test
    fun rejectsNotJsonTrailingAndTooLargePayloads() {
        assertEquals("NOT_JSON", invalidCode(""))
        assertEquals("NOT_JSON", invalidCode("not json"))
        assertEquals("BAD_VALUE", invalidCode("null"))
        assertEquals("NOT_JSON", invalidCode(referenceAnswer + " trailing"))
        assertEquals("NOT_JSON", invalidCode("prefix " + referenceAnswer))
        assertEquals("NOT_JSON", invalidCode("{\"moves\":[],}"))
        assertEquals("NOT_JSON", invalidCode(valid().replace("false", "NaN")))
        val padded = " ".repeat(8200) + valid()
        assertTrue(padded.toByteArray(Charsets.UTF_8).size > 8192)
        assertEquals("NOT_JSON", invalidCode(padded))
    }

    @Test
    fun rejectsUnknownPartKeyAndNumber() {
        assertEquals("BAD_KEYS", invalidCode(valid().dropLast(1) + ",\"unknown\":1}"))
        assertEquals("BAD_KEYS", invalidCode(valid(moves = "[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":0,\"dy_mm\":0,\"dz_mm\":0,\"key\":1}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(moves = "[{\"part_id\":\"WING\",\"dx_mm\":0,\"dy_mm\":0,\"dz_mm\":0}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(moves = "[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":\"-26\",\"dy_mm\":0,\"dz_mm\":0}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(moves = "[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":1e999,\"dy_mm\":0,\"dz_mm\":0}]")))
    }

    @Test
    fun rejectsUnknownMissingAndDuplicateKeys() {
        assertEquals("BAD_KEYS", invalidCode(valid().dropLast(1) + ",\"extra\":1}"))
        assertEquals("BAD_KEYS", invalidCode("{\"moves\":[],\"rules\":[],\"view\":\"NONE\",\"assumptions\":[]}"))
        assertEquals(
            "BAD_KEYS",
            invalidCode("{\"moves\":[],\"moves\":[],\"rules\":[],\"view\":\"NONE\",\"assumptions\":[],\"feasible_claim\":false,\"explanation\":\"ok\"}")
        )
        assertEquals(
            "BAD_KEYS",
            invalidCode(valid(moves = "[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":0,\"dy_mm\":0,\"dz_mm\":0,\"extra\":1}]"))
        )
        assertEquals(
            "BAD_KEYS",
            invalidCode(valid(moves = "[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":0,\"dy_mm\":0}]"))
        )
        assertEquals(
            "BAD_KEYS",
            invalidCode(
                valid(
                    rules = "[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":30}]"
                )
            )
        )
        assertEquals(
            "BAD_KEYS",
            invalidCode(
                valid(
                    rules = "[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":30,\"description\":\"a\",\"x\":1}]"
                )
            )
        )
    }

    @Test
    fun rejectsWrongTypesAndValuesOutsideSchemaLimits() {
        assertEquals("BAD_VALUE", invalidCode("[]"))
        assertEquals("BAD_VALUE", invalidCode(valid(moves = "\"none\"")))
        assertEquals("BAD_VALUE", invalidCode(valid(moves = "[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":\"-1\",\"dy_mm\":0,\"dz_mm\":0}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(moves = "[{\"part_id\":\"WING\",\"dx_mm\":0,\"dy_mm\":0,\"dz_mm\":0}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(moves = "[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":10000.1,\"dy_mm\":0,\"dz_mm\":0}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(moves = "[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":-10000.1,\"dy_mm\":0,\"dz_mm\":0}]")))
        assertEquals(
            "BAD_VALUE",
            invalidCode(valid(moves = (1..6).joinToString(",", "[", "]") { "{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":0,\"dy_mm\":0,\"dz_mm\":0}" }))
        )
        assertEquals("BAD_VALUE", invalidCode(valid(view = "\"ROTATE\"")))
        assertEquals("BAD_VALUE", invalidCode(valid(feasibleClaim = "\"true\"")))
        assertEquals("BAD_VALUE", invalidCode(valid(feasibleClaim = "1")))
        assertEquals("BAD_VALUE", invalidCode(valid(assumptions = "\"none\"")))
        assertEquals("BAD_VALUE", invalidCode(valid(assumptions = "\"x\",\"x\",\"x\",\"x\",\"x\",\"x\"".let { "[" + it + "]" })))
        assertEquals("BAD_VALUE", invalidCode(valid(assumptions = "[\"${"a".repeat(241)}\"]")))
        assertEquals("BAD_VALUE", invalidCode(valid(explanation = "\"${"a".repeat(601)}\"")))
        assertEquals("BAD_VALUE", invalidCode(valid(rules = (1..3).joinToString(",", "[", "]") { i ->
            "{\"part_a\":\"BASE_RING\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":${i + 10},\"description\":\"d$i\"}"
        })))
        assertEquals("BAD_VALUE", invalidCode(valid(rules = "[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"W\",\"min_gap_mm\":30,\"description\":\"a\"}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(rules = "[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":0,\"description\":\"a\"}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(rules = "[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":-5,\"description\":\"a\"}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(rules = "[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":10001,\"description\":\"a\"}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(rules = "[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":true,\"description\":\"a\"}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(rules = "[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":1e999,\"description\":\"a\"}]")))
        assertEquals("BAD_VALUE", invalidCode(valid(rules = "[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":30,\"description\":\"${"a".repeat(161)}\"}]")))
    }

    @Test
    fun rejectsDuplicatedMovesForOnePart() {
        val moves = "[" +
            "{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":-1,\"dy_mm\":0,\"dz_mm\":0}," +
            "{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":-2,\"dy_mm\":0,\"dz_mm\":0}" +
            "]"
        assertEquals("DUPLICATE_PART", invalidCode(valid(moves = moves)))
    }

    @Test
    fun rejectsBadRules() {
        val samePart = "[{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"AVIONICS_BAY\",\"axis\":\"X\",\"min_gap_mm\":30,\"description\":\"a\"}]"
        assertEquals("BAD_RULE", invalidCode(valid(rules = samePart)))
        val duplicatePair = "[" +
            "{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":30,\"description\":\"a\"}," +
            "{\"part_a\":\"CORE_MANIFOLD\",\"part_b\":\"AVIONICS_BAY\",\"axis\":\"X\",\"min_gap_mm\":40,\"description\":\"b\"}" +
            "]"
        assertEquals("BAD_RULE", invalidCode(valid(rules = duplicatePair)))
        val samePairOtherAxis = "[" +
            "{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"X\",\"min_gap_mm\":30,\"description\":\"a\"}," +
            "{\"part_a\":\"AVIONICS_BAY\",\"part_b\":\"CORE_MANIFOLD\",\"axis\":\"Y\",\"min_gap_mm\":40,\"description\":\"b\"}" +
            "]"
        assertTrue(ChangeRequestParser.parse(valid(rules = samePairOtherAxis)) is ChangeRequestParse.Ok)
    }

    @Test
    fun truncatedJsonNeverThrows() {
        val full = valid(moves = "[{\"part_id\":\"AVIONICS_BAY\",\"dx_mm\":-26,\"dy_mm\":-18,\"dz_mm\":0}]")
        for (cut in 0 until full.length) {
            val result = ChangeRequestParser.parse(full.substring(0, cut))
            assertTrue(result is ChangeRequestParse.Invalid)
        }
    }

    @Test
    fun heliumParserRegressionCases() {
        val root = PureKotlinJson.parse(AiTestFixtures.testResource("helium_regression_cases.json").readText())
            .asObjectOrThrow("helium regression cases")
        val cases = root.requireArray("parser")
        assertTrue(cases.isNotEmpty())
        for (value in cases) {
            val case = value as PureKotlinJson.JsonObject
            val id = case.requireString("id")
            val raw = case.requireString("raw")
            val expectedCode = case.requireString("code")
            val parsed = ChangeRequestParser.parse(raw)
            assertTrue("$id expected Invalid", parsed is ChangeRequestParse.Invalid)
            assertEquals("$id code", expectedCode, (parsed as ChangeRequestParse.Invalid).code.name)
        }
    }
}
