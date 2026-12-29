package com.yannabadie.spatialspeccopilot.copilot

import com.yannabadie.spatialspeccopilot.model.ClearanceRuleSpec
import com.yannabadie.spatialspeccopilot.model.ComputedDiagnosis
import com.yannabadie.spatialspeccopilot.model.ComputedFinding
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec
import com.yannabadie.spatialspeccopilot.model.GeometryDiagnosisEngineConstants
import com.yannabadie.spatialspeccopilot.model.MitigationOption
import com.yannabadie.spatialspeccopilot.model.PartBoxSpec
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.Vec3
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs

/**
 * Deterministic, offline, pure-Kotlin constraint diagnosis engine.
 * Formula: signed AABB gap along the rule axis, required clearance in mm, margin = measured - required.
 */
object GeometryDiagnosisEngine {

    fun measureRule(caseSpec: GeometryCaseSpec, rule: ClearanceRuleSpec): ComputedFinding {
        val partA = caseSpec.part(rule.partA)
        val partB = caseSpec.part(rule.partB)
        val axis = rule.axis
        val aCenter = partA.centerOn(axis)
        val bCenter = partB.centerOn(axis)
        val faceA: Float
        val faceB: Float
        val gapMeters: Float
        if (bCenter >= aCenter) {
            faceA = partA.maxOn(axis)
            faceB = partB.minOn(axis)
            gapMeters = faceB - faceA
        } else {
            faceA = partA.minOn(axis)
            faceB = partB.maxOn(axis)
            gapMeters = faceA - faceB
        }
        val measuredMm = gapMeters * 1000f
        val marginMm = measuredMm - rule.requiredMm
        val status = if (marginMm >= -GeometryDiagnosisEngineConstants.CLEARANCE_TOLERANCE_MM) {
            ConstraintStatus.PASS
        } else {
            ConstraintStatus.WARNING
        }
        val interfaceCoord = (faceA + faceB) * 0.5f
        val sectionDepth = ((interfaceCoord + GeometryDiagnosisEngineConstants.SECTION_HALF_SPAN_METERS) /
            GeometryDiagnosisEngineConstants.SECTION_SPAN_METERS).coerceIn(0f, 1f)
        val evidence = String.format(
            Locale.US,
            "%s: gap=(%+.4f - %+.4f) m = %.2f mm; required=%.2f mm; margin=%+.2f mm; " +
                "interface=%+.4f m; sectionDepth=%.4f",
            rule.axis.name,
            if (bCenter >= aCenter) faceB else faceA,
            if (bCenter >= aCenter) faceA else faceB,
            measuredMm,
            rule.requiredMm,
            marginMm,
            interfaceCoord,
            sectionDepth
        )
        return ComputedFinding(
            ruleId = rule.id,
            label = rule.label,
            partA = rule.partA,
            partB = rule.partB,
            axis = rule.axis,
            measuredGapMm = measuredMm,
            requiredMm = rule.requiredMm,
            marginMm = marginMm,
            status = status,
            interfaceCoordMeters = interfaceCoord,
            sectionDepth = sectionDepth,
            evidence = evidence
        )
    }

    fun evaluate(caseSpec: GeometryCaseSpec): ComputedDiagnosis {
        val findings = caseSpec.rules.map { rule -> measureRule(caseSpec, rule) }
        require(findings.isNotEmpty()) { "Geometry case ${caseSpec.caseId} has no clearance rules" }
        val worst = findings.minBy { it.marginMm }
        return ComputedDiagnosis(
            caseId = caseSpec.caseId,
            findings = findings,
            worstFinding = worst,
            totalPass = findings.count { it.status == ConstraintStatus.PASS },
            totalWarn = findings.count { it.status == ConstraintStatus.WARNING },
            inputHash = computeInputHash(caseSpec)
        )
    }

    fun propose(
        caseSpec: GeometryCaseSpec,
        userPrompt: String = "",
        overrides: Map<String, Float> = emptyMap()
    ): DiagnosisProposal {
        val target = caseSpec.targetMarginMm
        return if (target != null) {
            solveTarget(caseSpec, target, userPrompt, overrides)
        } else {
            val diagnosis = evaluate(caseSpec)
            val worst = diagnosis.worstFinding
            val actions = deriveActions(worst)
            val headline = String.format(
                Locale.US,
                "Computed offline diagnosis · %s · %d advisory (%s worst %+.1f mm)",
                caseSpec.caseId,
                diagnosis.totalWarn,
                worst.partA.plainName,
                worst.marginMm
            )
            val rationale = buildString {
                append("Rule-based AABB calculation (no network, no key). ")
                append(caseSpec.description).append(" ")
                diagnosis.findings.forEach { finding ->
                    append(String.format(
                        Locale.US,
                        "%s: measured %.2f mm vs required %.2f mm -> margin %+.2f mm (%s). ",
                        finding.ruleId,
                        finding.measuredGapMm,
                        finding.requiredMm,
                        finding.marginMm,
                        finding.status.name
                    ))
                }
                append("Formula: margin = (B.min - A.max along axis) * 1000 - requiredMm.")
            }
            DiagnosisProposal(
                status = DiagnosisStatus.CANDIDATE,
                actions = actions,
                headline = headline,
                rationale = rationale,
                findings = diagnosis.findings,
                infeasibleReason = null,
                bestAchievableMarginMm = null,
                targetMarginMm = null,
                shortfallMm = null,
                limitingRule = worst.ruleId,
                caseId = caseSpec.caseId,
                caseSpec = caseSpec,
                inputHash = diagnosis.inputHash,
                intentId = "INT-RULE-${caseSpec.caseId}-${diagnosis.inputHash.take(8).uppercase(Locale.US)}",
                providerId = GeometryDiagnosisEngineConstants.PROVIDER_ID,
                userPrompt = userPrompt,
                diagnosis = diagnosis,
                overrides = overrides.toMap()
            )
        }
    }

    fun solveTarget(
        caseSpec: GeometryCaseSpec,
        targetMarginMm: Float,
        userPrompt: String = "",
        overrides: Map<String, Float> = emptyMap()
    ): DiagnosisProposal {
        val options = caseSpec.mitigations
        val combinations = 1 shl options.size
        var bestFindingsCase = caseSpec
        var bestOptions = emptyList<MitigationOption>()
        var bestDiagnosis = evaluate(caseSpec)
        var bestWorstMargin = bestDiagnosis.worstFinding.marginMm
        var bestCount = 0
        for (mask in 0 until combinations) {
            val selected = options.filterIndexed { index, _ -> (mask and (1 shl index)) != 0 }
            val deltaByPart = HashMap<com.yannabadie.spatialspeccopilot.model.PartId, Vec3>()
            selected.forEach { option ->
                val bounded = option.boundedDelta()
                val existing = deltaByPart[option.partId] ?: Vec3(0f, 0f, 0f)
                deltaByPart[option.partId] = existing + bounded
            }
            val parts = caseSpec.parts.map { part ->
                val delta = deltaByPart[part.partId]
                if (delta != null) part.copy(centerMeters = part.centerMeters + delta) else part
            }
            val candidateCase = caseSpec.copy(parts = parts, targetMarginMm = null)
            val candidateDiagnosis = evaluate(candidateCase)
            val candidateWorst = candidateDiagnosis.worstFinding.marginMm
            val candidateCount = selected.size
            val better = candidateWorst > bestWorstMargin + 0.0001f ||
                (abs(candidateWorst - bestWorstMargin) <= 0.0001f && candidateCount < bestCount)
            if (better) {
                bestWorstMargin = candidateWorst
                bestCount = candidateCount
                bestDiagnosis = candidateDiagnosis
                bestFindingsCase = candidateCase
                bestOptions = selected
            }
        }
        val feasible = bestWorstMargin >= targetMarginMm - 0.0001f
        val worst = bestDiagnosis.worstFinding
        val hash = computeInputHash(caseSpec)
        val targetText = String.format(Locale.US, "%+.1f mm", targetMarginMm)
        val bestText = String.format(Locale.US, "%+.1f mm", bestWorstMargin)
        val intentId = "INT-RULE-${caseSpec.caseId}-TARGET-${hash.take(8).uppercase(Locale.US)}"
        return if (feasible) {
            val moves = if (bestOptions.isEmpty()) "" else bestOptions.joinToString(", ", prefix = " Moves: ", postfix = ".") { option ->
                val step = option.boundedDelta()
                val alongAxis = when (option.axis) {
                    SectionAxis.X_LATERAL -> step.x
                    SectionAxis.Y_AXIAL -> step.y
                    SectionAxis.Z_FORE_AFT -> step.z
                }
                String.format(Locale.US, "%s %s %+.1f mm", option.partId.name, option.axis.name.first(), alongAxis * 1000f)
            }
            DiagnosisProposal(
                status = DiagnosisStatus.FEASIBLE,
                actions = deriveActions(worst),
                headline = "Computed offline diagnosis · ${caseSpec.caseId} target $targetText FEASIBLE",
                rationale = String.format(
                    Locale.US,
                    "Rule-based bounded solve over %d mitigation combinations: best worst-case margin %s " +
                        "meets target %s (limiting %s).",
                    combinations,
                    bestText,
                    targetText,
                    worst.ruleId
                ) + moves,
                findings = bestDiagnosis.findings,
                infeasibleReason = null,
                bestAchievableMarginMm = bestWorstMargin,
                targetMarginMm = targetMarginMm,
                shortfallMm = 0f,
                limitingRule = worst.ruleId,
                caseId = caseSpec.caseId,
                // The parts that were measured, not those the search started from: this is what « Apply plan » puts on the table.
                caseSpec = bestFindingsCase.copy(description = caseSpec.description + moves, targetMarginMm = targetMarginMm),
                inputHash = hash,
                intentId = intentId,
                providerId = GeometryDiagnosisEngineConstants.PROVIDER_ID,
                userPrompt = userPrompt,
                diagnosis = bestDiagnosis,
                overrides = overrides.toMap()
            )
        } else {
            val shortfall = targetMarginMm - bestWorstMargin
            val reason = String.format(
                Locale.US,
                "INFEASIBLE: target margin %s on %s cannot be reached with bounded mitigations " +
                    "(AVN outboard max 12 mm, OPT riser max 8 mm). Best achievable margin %s " +
                    "limited by %s (%s); shortfall %.1f mm. No mutation proposed.",
                targetText,
                caseSpec.caseId,
                bestText,
                worst.ruleId,
                worst.partA.plainName,
                shortfall
            )
            DiagnosisProposal(
                status = DiagnosisStatus.INFEASIBLE,
                actions = emptyList(),
                headline = "Computed offline diagnosis · ${caseSpec.caseId} target $targetText INFEASIBLE",
                rationale = reason,
                findings = bestDiagnosis.findings,
                infeasibleReason = reason,
                bestAchievableMarginMm = bestWorstMargin,
                targetMarginMm = targetMarginMm,
                shortfallMm = shortfall,
                limitingRule = worst.ruleId,
                caseId = caseSpec.caseId,
                caseSpec = caseSpec,
                inputHash = hash,
                intentId = intentId,
                providerId = GeometryDiagnosisEngineConstants.PROVIDER_ID,
                userPrompt = userPrompt,
                diagnosis = bestDiagnosis,
                overrides = overrides.toMap()
            )
        }
    }

    fun deriveActions(worst: ComputedFinding): List<SpatialAction> {
        val explode = (0.35f + 0.45f * (abs(worst.marginMm) / 50f).coerceIn(0f, 1f))
            .coerceIn(0.35f, 0.80f)
        val yaw = when (worst.axis) {
            SectionAxis.X_LATERAL -> -24f
            SectionAxis.Y_AXIAL -> -32f
            SectionAxis.Z_FORE_AFT -> -40f
        }
        return listOf(
            SpatialAction.SelectPart(worst.worstPartId),
            SpatialAction.SetExplodeFactor(explode),
            SpatialAction.SetSectionCut(
                enabled = true,
                axis = worst.axis,
                depth = worst.sectionDepth
            ),
            SpatialAction.SetClearanceZones(true),
            SpatialAction.SetMeasurementPins(true),
            SpatialAction.SetTurntableYaw(yaw)
        )
    }

    fun computeInputHash(caseSpec: GeometryCaseSpec): String {
        val canonical = buildString {
            append("engine=").append(GeometryDiagnosisEngineConstants.ENGINE_VERSION).append('|')
            append("case=").append(caseSpec.caseId).append('|')
            append("target=").append(caseSpec.targetMarginMm ?: "none").append('|')
            caseSpec.parts.forEach { part ->
                append(part.partId.name).append(':')
                append(fmt(part.centerMeters.x)).append(',')
                append(fmt(part.centerMeters.y)).append(',')
                append(fmt(part.centerMeters.z)).append(',')
                append(fmt(part.sizeMeters.x)).append(',')
                append(fmt(part.sizeMeters.y)).append(',')
                append(fmt(part.sizeMeters.z)).append('|')
            }
            caseSpec.rules.forEach { rule ->
                append(rule.id).append(':').append(rule.partA.name).append(':')
                append(rule.partB.name).append(':').append(rule.axis.name).append(':')
                append(fmt(rule.requiredMm)).append('|')
            }
            caseSpec.mitigations.forEach { option ->
                append(option.id).append(':').append(option.partId.name).append(':')
                append(fmt(option.deltaMeters.x)).append(',')
                append(fmt(option.deltaMeters.y)).append(',')
                append(fmt(option.deltaMeters.z)).append(':')
                append(fmt(option.maxTravelMeters)).append('|')
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun fmt(value: Float): String = String.format(Locale.US, "%.6f", value)

    @Suppress("unused")
    private fun PartBoxSpec.describe(): String =
        "${partId.name}@(${fmt(centerMeters.x)},${fmt(centerMeters.y)},${fmt(centerMeters.z)})"
}
