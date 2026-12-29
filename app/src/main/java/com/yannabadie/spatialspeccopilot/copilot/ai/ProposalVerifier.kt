package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.copilot.GeometryDiagnosisEngine
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.ClearanceRuleSpec
import com.yannabadie.spatialspeccopilot.model.ComputedFinding
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.Vec3

data class BestGap(val inL1Mm: Float, val inL2Mm: Float)

data class AiVerification(
    val verdict: AiVerdict,
    val refusals: List<AiRefusal>,
    val moved: GeometryCaseSpec?,          // null only for OUT_OF_RANGE
    val before: List<ComputedFinding>,     // R1, R2
    val after: List<ComputedFinding>,      // R1, R2, then G1, G2
    val uncovered: List<AskedLength>,
    val best: Map<String, BestGap>         // one entry per requested rule that fails
)

object ProposalVerifier {
    fun verify(sentence: String, level: DesignLevel, request: ChangeRequest): AiVerification {
        // Always the original Rev A layout. R1 and R2 never change; the requested rules are added as G1 and G2.
        val nominal = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        val before = nominal.rules.map { GeometryDiagnosisEngine.measureRule(nominal, it) }

        // 1. Outside the limits: the proposed geometry makes no sense, stop here.
        if (request.moves.any { !AiDesignEnvelope.contains(level, it) }) {
            return AiVerification(AiVerdict.REJECTED, listOf(AiRefusal.OUT_OF_RANGE), null, before, emptyList(), emptyList(), emptyMap())
        }
        // 2. No move and no rule.
        if (request.moves.all { it.isZero } && request.rules.isEmpty()) {
            return AiVerification(AiVerdict.REJECTED, listOf(AiRefusal.MODEL_DECLINED), nominal, before, before, emptyList(), emptyMap())
        }

        // 3. Moved geometry, measured by the existing solver.
        val moved = nominal.withMoves(request.moves).copy(rules = nominal.rules + request.rules.toSpecs())
        val after = moved.rules.map { GeometryDiagnosisEngine.measureRule(moved, it) }
        val base = after.take(before.size)
        val asked = after.drop(before.size)
        val refusals = mutableListOf<AiRefusal>()

        // 4. An existing rule that fails, with a smaller gap than before.
        val degraded = base.indices.any {
            base[it].status == ConstraintStatus.WARNING && base[it].measuredGapMm < before[it].measuredGapMm - 0.001f
        }
        if (degraded) refusals += AiRefusal.DEGRADED_RULE

        // 5. Is the request met? Without a requested rule, one failing rule must start to pass.
        val met = if (asked.isNotEmpty()) asked.all { it.status == ConstraintStatus.PASS } else base.indices.any {
            before[it].status == ConstraintStatus.WARNING && base[it].status == ConstraintStatus.PASS &&
                base[it].measuredGapMm > before[it].measuredGapMm + 0.001f
        }
        if (!met) refusals += AiRefusal.TARGET_NOT_MET

        // 6. Is every length of the sentence answered?
        val uncovered = SentenceLengths.uncovered(sentence, request)
        if (uncovered.isNotEmpty()) refusals += AiRefusal.UNCOVERED_REQUIREMENT

        val verdict = when {
            refusals.isNotEmpty() -> AiVerdict.REJECTED
            after.all { it.status == ConstraintStatus.PASS } -> AiVerdict.VERIFIED
            else -> AiVerdict.PARTIAL
        }
        val best = asked.filter { it.status != ConstraintStatus.PASS }.associate { failed ->
            val rule = moved.rules.first { it.id == failed.ruleId }
            failed.ruleId to BestGap(
                inL1Mm = bestGap(nominal, rule, DesignLevel.BRACKET_ONLY),
                inL2Mm = bestGap(nominal, rule, DesignLevel.ALLOW_REDESIGN)
            )
        }
        return AiVerification(verdict, refusals, moved, before, after, uncovered, best)
    }

    /** Largest gap in millimetres that the limits allow for this rule alone, and the moves that give it: it is always reached at a corner. */
    fun largest(rule: AiRule, level: DesignLevel): Pair<Float, List<AiMove>> =
        largest(EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE), listOf(rule).toSpecs().single(), level)

    private fun bestGap(nominal: GeometryCaseSpec, rule: ClearanceRuleSpec, level: DesignLevel): Float = largest(nominal, rule, level).first

    private fun largest(nominal: GeometryCaseSpec, rule: ClearanceRuleSpec, level: DesignLevel): Pair<Float, List<AiMove>> {
        val a = AiDesignEnvelope.range(level, rule.partA, rule.axis)
        val b = AiDesignEnvelope.range(level, rule.partB, rule.axis)
        return listOf(a.start, a.endInclusive).flatMap { moveA ->
            listOf(b.start, b.endInclusive).map { moveB ->
                val corner = listOf(along(rule.partA, rule.axis, moveA), along(rule.partB, rule.axis, moveB))
                GeometryDiagnosisEngine.measureRule(nominal.withMoves(corner), rule).measuredGapMm to corner
            }
        }.maxBy { it.first }
    }

    private fun along(part: PartId, axis: SectionAxis, mm: Double): AiMove = when (axis) {
        SectionAxis.X_LATERAL -> AiMove(part, mm, 0.0, 0.0)
        SectionAxis.Y_AXIAL -> AiMove(part, 0.0, mm, 0.0)
        SectionAxis.Z_FORE_AFT -> AiMove(part, 0.0, 0.0, mm)
    }

    private fun GeometryCaseSpec.withMoves(moves: List<AiMove>): GeometryCaseSpec {
        val byPart = moves.associateBy { it.partId }
        return copy(parts = parts.map { part ->
            val move = byPart[part.partId] ?: return@map part
            val delta = Vec3((move.dxMm / 1000.0).toFloat(), (move.dyMm / 1000.0).toFloat(), (move.dzMm / 1000.0).toFloat())
            part.copy(centerMeters = part.centerMeters + delta)
        })
    }

    // The label never repeats the model's own words: they are only shown as a quote.
    private fun List<AiRule>.toSpecs(): List<ClearanceRuleSpec> = mapIndexed { index, rule ->
        ClearanceRuleSpec("G${index + 1}", "Requested gap ${index + 1}", rule.partA, rule.partB, rule.axis, rule.minGapMm.toFloat())
    }
}
