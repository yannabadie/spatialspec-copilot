package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.copilot.GeometryDiagnosisEngine
import java.util.Locale

data class LiveClearanceReading(
    val ruleId: String,
    val measuredGapMm: Float,
    val requiredMm: Float,
    val marginMm: Float,
    val status: ConstraintStatus
) {
    fun formattedMarch(): String =
        String.format(Locale.US, "gap %.1f mm · margin %+.1f mm (req %.0f)", measuredGapMm, marginMm, requiredMm)
}

data class LiveClearancePair(
    val avnCore: LiveClearanceReading,
    val optAvn: LiveClearanceReading
)

/**
 * Live USDZ-AABB clearance for the two modelled rules, including variant offsets, active
 * computed-case overrides, and manual avionics displacement. Updates while the user drags AVN.
 */
object LiveClearanceEvaluator {
    fun evaluate(state: SpatialSpecState): LiveClearancePair {
        val caseSpec = EffectiveGeometry.caseForState(state)
        val r1Rule = caseSpec.rules.firstOrNull { it.id == GeometryBaseCatalog.RULE_AVN_CORE_ID }
            ?: GeometryBaseCatalog.baseRules[0]
        val r2Rule = caseSpec.rules.firstOrNull { it.id == GeometryBaseCatalog.RULE_OPT_AVN_ID }
            ?: GeometryBaseCatalog.baseRules[1]
        val r1 = GeometryDiagnosisEngine.measureRule(caseSpec, r1Rule)
        val r2 = GeometryDiagnosisEngine.measureRule(caseSpec, r2Rule)

        return LiveClearancePair(
            avnCore = LiveClearanceReading(
                ruleId = GeometryBaseCatalog.RULE_AVN_CORE_ID,
                measuredGapMm = r1.measuredGapMm,
                requiredMm = r1.requiredMm,
                marginMm = r1.marginMm,
                status = r1.status
            ),
            optAvn = LiveClearanceReading(
                ruleId = GeometryBaseCatalog.RULE_OPT_AVN_ID,
                measuredGapMm = r2.measuredGapMm,
                requiredMm = r2.requiredMm,
                marginMm = r2.marginMm,
                status = r2.status
            )
        )
    }
}
