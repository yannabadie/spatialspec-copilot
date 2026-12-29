package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.GeometryDiagnosisEngine
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonArray
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonNumber
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonString
import com.yannabadie.spatialspeccopilot.copilot.ai.AiDesignEnvelope
import com.yannabadie.spatialspeccopilot.copilot.ai.AiVerification
import com.yannabadie.spatialspeccopilot.copilot.ai.ProposalVerifier
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.PartBoxSpec
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.Vec3
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProposalVerifierTest {

    private fun contractsDir(): File {
        val candidates = listOf(
            File("../contracts/change-request-v1"),
            File("contracts/change-request-v1")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Missing contracts/change-request-v1 from ${File(".").absolutePath}")
    }

    private fun axis(code: String): SectionAxis = when (code) {
        "X" -> SectionAxis.X_LATERAL
        "Y" -> SectionAxis.Y_AXIAL
        "Z" -> SectionAxis.Z_FORE_AFT
        else -> error("Unknown axis $code")
    }

    private fun request(moves: List<AiMove> = emptyList(), rules: List<AiRule> = emptyList()): ChangeRequest =
        ChangeRequest(
            moves = moves,
            rules = rules,
            view = AiView.NONE,
            assumptions = emptyList(),
            feasibleClaim = true,
            explanation = ""
        )

    private fun casesRoot(): JsonObject =
        PureKotlinJson.parse(File(contractsDir(), "verifier_cases.json").readText())
            .asObjectOrThrow("verifier cases")

    @Test
    fun everyReferenceCaseMatchesContract() {
        val root = casesRoot()
        assertEquals("spatialspec.verifier-cases/1", root.requireString("schema"))
        val sentences = root.requireObject("sentences")
        val cases = root.requireArray("cases")
        assertEquals(22, cases.size)
        for (value in cases) {
            val case = value as JsonObject
            val id = case.requireString("id")
            val sentence = sentences.requireString(case.requireString("sentence"))
            val level = DesignLevel.entries.first { it.wire == (case.fields.getValue("level") as JsonNumber).value.toInt() }
            val moves = case.requireObject("moves")
            val rules = case.requireArray("rules")
            val parsedMoves = moves.fields.map { (part, moveValue) ->
                val vector = (moveValue as JsonArray).items.map { (it as JsonNumber).value }
                AiMove(PartId.valueOf(part), vector[0], vector[1], vector[2])
            }
            val parsedRules = rules.map { item ->
                val values = (item as JsonArray).items
                AiRule(
                    partA = PartId.valueOf((values[0] as JsonString).value),
                    partB = PartId.valueOf((values[1] as JsonString).value),
                    axis = axis((values[2] as JsonString).value),
                    minGapMm = (values[3] as JsonNumber).value,
                    description = ""
                )
            }
            val result = ProposalVerifier.verify(sentence, level, request(parsedMoves, parsedRules))

            assertEquals("$id verdict", AiVerdict.valueOf(case.requireString("verdict")), result.verdict)
            val expectedRefusals = (case.fields["refusals"] as JsonArray).items
                .map { AiRefusal.valueOf((it as JsonString).value) }
            assertEquals("$id refusals", expectedRefusals, result.refusals)

            val expectedGaps = case.requireObject("gaps_mm").fields.mapValues { (it.value as JsonNumber).value }
            if (expectedGaps.isEmpty()) {
                assertTrue("$id after must be empty", result.after.isEmpty())
            } else {
                assertEquals("$id gap ids", expectedGaps.keys.toList(), result.after.map { it.ruleId })
                for ((ruleId, expectedGap) in expectedGaps) {
                    val actual = result.after.first { it.ruleId == ruleId }.measuredGapMm
                    assertEquals("$id $ruleId gap", expectedGap.toFloat(), actual, 0.01f)
                }
            }
            val expectedUncovered = (case.fields["uncovered"] as? JsonArray)?.items
                ?.map { (it as JsonString).value } ?: emptyList()
            assertEquals("$id uncovered", expectedUncovered, result.uncovered.map { it.text })
            val expectedBest = (case.fields["best_l1_l2_mm"] as? JsonObject)?.fields
                ?.mapValues { (it.value as JsonArray).items.map { item -> (item as JsonNumber).value.toFloat() } }
                ?: emptyMap()
            assertEquals("$id best ids", expectedBest.keys.toList(), result.best.keys.toList())
            for ((ruleId, expected) in expectedBest) {
                val best = result.best.getValue(ruleId)
                assertEquals("$id $ruleId best l1", expected[0], best.inL1Mm, 0.01f)
                assertEquals("$id $ruleId best l2", expected[1], best.inL2Mm, 0.01f)
            }
            assertEquals("$id before ids", listOf("R1", "R2"), result.before.map { it.ruleId })
            if (result.verdict == AiVerdict.REJECTED && result.refusals == listOf(AiRefusal.OUT_OF_RANGE)) {
                assertNull("$id moved must be null", result.moved)
            } else {
                assertNotNull("$id moved", result.moved)
            }
        }
    }

    @Test
    fun outOfRange() {
        val sentence = "move"
        for (level in DesignLevel.entries) {
            for (partId in PartId.entries) {
                for (axis in SectionAxis.entries) {
                    val range = AiDesignEnvelope.range(level, partId, axis)
                    fun moveTo(value: Double): AiMove = when (axis) {
                        SectionAxis.X_LATERAL -> AiMove(partId, value, 0.0, 0.0)
                        SectionAxis.Y_AXIAL -> AiMove(partId, 0.0, value, 0.0)
                        SectionAxis.Z_FORE_AFT -> AiMove(partId, 0.0, 0.0, value)
                    }
                    val below = ProposalVerifier.verify(sentence, level, request(moves = listOf(moveTo(range.start - 0.001))))
                    assertEquals("$level $partId $axis below", AiVerdict.REJECTED, below.verdict)
                    assertEquals(listOf(AiRefusal.OUT_OF_RANGE), below.refusals)
                    assertNull(below.moved)
                    assertTrue(below.after.isEmpty())
                    assertTrue(below.best.isEmpty())

                    val above = ProposalVerifier.verify(
                        sentence,
                        level,
                        request(moves = listOf(moveTo(range.endInclusive + 0.001)))
                    )
                    assertEquals("$level $partId $axis above", listOf(AiRefusal.OUT_OF_RANGE), above.refusals)
                    assertNull(above.moved)

                    val atStart = ProposalVerifier.verify(sentence, level, request(moves = listOf(moveTo(range.start))))
                    assertFalse("$level $partId $axis atStart", atStart.refusals.contains(AiRefusal.OUT_OF_RANGE))
                    assertNotNull(atStart.moved)
                    val atEnd = ProposalVerifier.verify(sentence, level, request(moves = listOf(moveTo(range.endInclusive))))
                    assertFalse("$level $partId $axis atEnd", atEnd.refusals.contains(AiRefusal.OUT_OF_RANGE))
                    assertNotNull(atEnd.moved)
                }
            }
        }
        val withinTolerance = AiDesignEnvelope.range(DesignLevel.ALLOW_REDESIGN, PartId.AVIONICS_BAY, SectionAxis.X_LATERAL)
        val tolerated = ProposalVerifier.verify(
            sentence,
            DesignLevel.ALLOW_REDESIGN,
            request(moves = listOf(AiMove(PartId.AVIONICS_BAY, withinTolerance.endInclusive + 0.0000005, 0.0, 0.0)))
        )
        assertFalse(tolerated.refusals.contains(AiRefusal.OUT_OF_RANGE))
        val beyondTolerance = ProposalVerifier.verify(
            sentence,
            DesignLevel.ALLOW_REDESIGN,
            request(moves = listOf(AiMove(PartId.AVIONICS_BAY, withinTolerance.endInclusive + 0.000002, 0.0, 0.0)))
        )
        assertEquals(listOf(AiRefusal.OUT_OF_RANGE), beyondTolerance.refusals)
    }

    @Test
    fun degradedRule() {
        val sentence = "Lower the avionics bay to free the LiDAR dome."
        val result = ProposalVerifier.verify(
            sentence,
            DesignLevel.ALLOW_REDESIGN,
            request(moves = listOf(AiMove(PartId.AVIONICS_BAY, 5.0, -25.0, 0.0)))
        )
        assertEquals(AiVerdict.REJECTED, result.verdict)
        assertEquals(listOf(AiRefusal.DEGRADED_RULE), result.refusals)
        assertEquals(14.5f, result.after.first { it.ruleId == "R1" }.measuredGapMm, 0.01f)
        assertEquals(30f, result.after.first { it.ruleId == "R2" }.measuredGapMm, 0.01f)
    }

    @Test
    fun uncovered() {
        val p05 = "Resolve both tight spots so the HV harness has at least 30 mm beside the core bulkhead and the optical baffle has at least 25 mm above the avionics bay; redesigning the mount is approved."
        val p05b = ProposalVerifier.verify(
            p05,
            DesignLevel.ALLOW_REDESIGN,
            request(moves = listOf(AiMove(PartId.AVIONICS_BAY, -11.0, -21.0, 0.0)))
        )
        assertEquals(listOf(AiRefusal.UNCOVERED_REQUIREMENT), p05b.refusals)
        assertEquals(listOf("30 mm", "25 mm"), p05b.uncovered.map { it.text })

        val p09 = "Our wide-angle LiDAR baffle needs 110 mm of vertical clearance above the avionics bay. Shift the bay down and raise the dome as far as needed to hit that number."
        val p09b = ProposalVerifier.verify(
            p09,
            DesignLevel.ALLOW_REDESIGN,
            request(
                moves = listOf(
                    AiMove(PartId.AVIONICS_BAY, 0.0, -70.0, 0.0),
                    AiMove(PartId.LIDAR_DOME, 0.0, 8.0, 0.0)
                ),
                rules = listOf(AiRule(PartId.LIDAR_DOME, PartId.AVIONICS_BAY, SectionAxis.Y_AXIAL, 83.0, "r"))
            )
        )
        assertEquals(listOf(AiRefusal.UNCOVERED_REQUIREMENT), p09b.refusals)
        assertEquals(listOf("110 mm"), p09b.uncovered.map { it.text })

        val t3 = "The 22 mm cable needs at least 40 mm between the bay and the core."
        val t3Result = ProposalVerifier.verify(
            t3,
            DesignLevel.ALLOW_REDESIGN,
            request(
                moves = listOf(AiMove(PartId.AVIONICS_BAY, -30.0, 0.0, 0.0)),
                rules = listOf(AiRule(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD, SectionAxis.X_LATERAL, 40.0, "r"))
            )
        )
        assertEquals(listOf(AiRefusal.UNCOVERED_REQUIREMENT), t3Result.refusals)
        assertEquals(listOf("22 mm"), t3Result.uncovered.map { it.text })
    }

    @Test
    fun gridNeverCreatesNewOverlapWhenNoExistingRuleDegrades() {
        val nominal = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        val beforeR1 = GeometryDiagnosisEngine.measureRule(nominal, nominal.rules.first { it.id == "R1" })
        val beforeR2 = GeometryDiagnosisEngine.measureRule(nominal, nominal.rules.first { it.id == "R2" })
        var tried = 0
        var withoutDegraded = 0

        fun movedCase(dx: Float, dy: Float, domeDy: Float): com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec {
            val parts = nominal.parts.map { part ->
                when (part.partId) {
                    PartId.AVIONICS_BAY -> part.copy(
                        centerMeters = part.centerMeters + Vec3(dx / 1000f, dy / 1000f, 0f)
                    )
                    PartId.LIDAR_DOME -> part.copy(
                        centerMeters = part.centerMeters + Vec3(0f, domeDy / 1000f, 0f)
                    )
                    else -> part
                }
            }
            return nominal.copy(parts = parts)
        }

        fun overlaps(a: PartBoxSpec, b: PartBoxSpec): Boolean = SectionAxis.entries.all { axis ->
            val aMin = a.minOn(axis)
            val aMax = a.maxOn(axis)
            val bMin = b.minOn(axis)
            val bMax = b.maxOn(axis)
            minOf(aMax, bMax) - maxOf(aMin, bMin) > 1e-6f
        }

        val overlappingAtNominal = mutableSetOf<Pair<PartId, PartId>>()
        for (i in nominal.parts.indices) {
            for (j in i + 1 until nominal.parts.size) {
                if (overlaps(nominal.parts[i], nominal.parts[j])) {
                    overlappingAtNominal += nominal.parts[i].partId to nominal.parts[j].partId
                }
            }
        }

        fun probe(dx: Float, dy: Float, domeDy: Float) {
            tried++
            val moved = movedCase(dx, dy, domeDy)
            val r1 = GeometryDiagnosisEngine.measureRule(moved, moved.rules.first { it.id == "R1" })
            val r2 = GeometryDiagnosisEngine.measureRule(moved, moved.rules.first { it.id == "R2" })
            val degraded =
                (r1.status == ConstraintStatus.WARNING && r1.measuredGapMm < beforeR1.measuredGapMm - 0.001f) ||
                    (r2.status == ConstraintStatus.WARNING && r2.measuredGapMm < beforeR2.measuredGapMm - 0.001f)
            if (degraded) return
            withoutDegraded++
            for (i in moved.parts.indices) {
                for (j in i + 1 until moved.parts.size) {
                    val pair = moved.parts[i].partId to moved.parts[j].partId
                    val isNewOverlap = pair !in overlappingAtNominal && overlaps(moved.parts[i], moved.parts[j])
                    assertFalse("new overlap $pair at dx=$dx dy=$dy domeDy=$domeDy", isNewOverlap)
                }
            }
        }

        // Level 1 grid.
        for (dx in -12..0) {
            for (domeDy in 0..8 step 2) {
                probe(dx.toFloat(), 0f, domeDy.toFloat())
            }
        }
        // Level 2 grid.
        for (dx in -90..90 step 4) {
            for (dy in -70..100 step 4) {
                for (domeDy in 0..8 step 4) {
                    probe(dx.toFloat(), dy.toFloat(), domeDy.toFloat())
                }
            }
        }
        assertTrue("tried=$tried", tried > 5000)
        assertTrue("withoutDegraded=$withoutDegraded", withoutDegraded > 500)
    }

    @Test
    fun heliumVerifierRegressionCases() {
        val root = PureKotlinJson.parse(AiTestFixtures.testResource("helium_regression_cases.json").readText())
            .asObjectOrThrow("helium regression cases")
        val cases = root.requireArray("verifier")
        assertEquals(15, cases.size)
        for (value in cases) {
            val case = value as JsonObject
            val id = case.requireString("id")
            val sentence = case.requireString("sentence")
            val level = DesignLevel.entries.first {
                it.wire == (case.fields.getValue("level") as JsonNumber).value.toInt()
            }
            val parsedMoves = case.requireObject("moves").fields.map { (part, moveValue) ->
                val vector = (moveValue as JsonArray).items.map { (it as JsonNumber).value }
                AiMove(PartId.valueOf(part), vector[0], vector[1], vector[2])
            }
            val parsedRules = case.requireArray("rules").map { item ->
                val values = (item as JsonArray).items
                AiRule(
                    partA = PartId.valueOf((values[0] as JsonString).value),
                    partB = PartId.valueOf((values[1] as JsonString).value),
                    axis = axis((values[2] as JsonString).value),
                    minGapMm = (values[3] as JsonNumber).value,
                    description = ""
                )
            }
            val result = ProposalVerifier.verify(sentence, level, request(parsedMoves, parsedRules))
            assertEquals("$id verdict", AiVerdict.valueOf(case.requireString("verdict")), result.verdict)
            val expectedRefusals = (case.fields["refusals"] as JsonArray).items
                .map { AiRefusal.valueOf((it as JsonString).value) }
            assertEquals("$id refusals", expectedRefusals, result.refusals)
            val expectedGaps = case.requireObject("gaps_mm").fields.mapValues { (it.value as JsonNumber).value }
            assertEquals("$id gap ids", expectedGaps.keys.toList(), result.after.map { it.ruleId })
            for ((ruleId, expectedGap) in expectedGaps) {
                val actual = result.after.first { it.ruleId == ruleId }.measuredGapMm
                assertEquals("$id $ruleId gap", expectedGap.toFloat(), actual, 0.01f)
            }
            if (case.containsKey("uncovered")) {
                val expectedUncovered = case.requireArray("uncovered").map { (it as JsonString).value }
                assertEquals("$id uncovered", expectedUncovered, result.uncovered.map { it.text })
            }
            if (case.containsKey("uncovered_nonempty")) {
                assertTrue("$id expected uncovered lengths", result.uncovered.isNotEmpty())
            }
        }
    }

    @Test
    fun fableGaVerifierRegressionCases() {
        val root = PureKotlinJson.parse(AiTestFixtures.testResource("fable_ga_regression_cases.json").readText())
            .asObjectOrThrow("fable regression cases")
        val cases = root.requireArray("verifier")
        assertEquals(35, cases.size)
        for (value in cases) {
            val case = value as JsonObject
            val id = case.requireString("id")
            val sentence = case.requireString("sentence")
            val level = DesignLevel.entries.first {
                it.wire == (case.fields.getValue("level") as JsonNumber).value.toInt()
            }
            val parsedMoves = case.requireObject("moves").fields.map { (part, moveValue) ->
                val vector = (moveValue as JsonArray).items.map { (it as JsonNumber).value }
                AiMove(PartId.valueOf(part), vector[0], vector[1], vector[2])
            }
            val parsedRules = case.requireArray("rules").map { item ->
                val values = (item as JsonArray).items
                AiRule(
                    partA = PartId.valueOf((values[0] as JsonString).value),
                    partB = PartId.valueOf((values[1] as JsonString).value),
                    axis = axis((values[2] as JsonString).value),
                    minGapMm = (values[3] as JsonNumber).value,
                    description = ""
                )
            }
            val result = ProposalVerifier.verify(sentence, level, request(parsedMoves, parsedRules))
            assertEquals("$id verdict", AiVerdict.valueOf(case.requireString("verdict")), result.verdict)
            val expectedRefusals = (case.fields["refusals"] as JsonArray).items
                .map { AiRefusal.valueOf((it as JsonString).value) }
            assertEquals("$id refusals", expectedRefusals, result.refusals)
            val expectedGaps = case.requireObject("gaps_mm").fields.mapValues { (it.value as JsonNumber).value }
            assertEquals("$id gap ids", expectedGaps.keys.toList(), result.after.map { it.ruleId })
            for ((ruleId, expectedGap) in expectedGaps) {
                val actual = result.after.first { it.ruleId == ruleId }.measuredGapMm
                assertEquals("$id $ruleId gap", expectedGap.toFloat(), actual, 0.01f)
            }
            if (case.containsKey("uncovered")) {
                val expectedUncovered = case.requireArray("uncovered").map { (it as JsonString).value }
                assertEquals("$id uncovered", expectedUncovered, result.uncovered.map { it.text })
            }
            if (case.containsKey("uncovered_nonempty")) {
                assertTrue("$id expected uncovered lengths", result.uncovered.isNotEmpty())
            }
        }
    }
}
