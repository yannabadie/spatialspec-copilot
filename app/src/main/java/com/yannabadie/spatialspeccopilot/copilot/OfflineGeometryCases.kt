package com.yannabadie.spatialspeccopilot.copilot

import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.Vec3

/**
 * Pure-Kotlin fixtures for the offline computed diagnosis engine.
 * The case values are fixed inputs and were verified analytically.
 */
object OfflineGeometryCases {
    const val CASE_ALPHA: String = "ALPHA"
    const val CASE_BETA: String = "BETA"
    const val CASE_INFEASIBLE: String = "INFEASIBLE"
    const val CASE_CUSTOM: String = "CUSTOM"

    const val KEY_AVN_CENTER_X_MM: String = "avn_dx_mm"
    const val KEY_AVN_CENTER_Y_MM: String = "avn_dy_mm"
    const val KEY_OPT_CENTER_X_MM: String = "opt_x_mm"
    const val KEY_OPT_CENTER_Y_MM: String = "opt_y_mm"
    const val KEY_TARGET_MARGIN_MM: String = "target_margin_mm"
    const val KEY_REQUIRED_R1_MM: String = "required_r1_mm"
    const val KEY_REQUIRED_R2_MM: String = "required_r2_mm"

    data class OverrideParseResult(
        val values: Map<String, Float>,
        val rejected: List<String>
    )

    val OVERRIDE_BOUNDS: Map<String, ClosedFloatingPointRange<Float>> = mapOf(
        KEY_AVN_CENTER_X_MM to -500f..500f,
        KEY_AVN_CENTER_Y_MM to -500f..500f,
        KEY_OPT_CENTER_X_MM to -500f..500f,
        KEY_OPT_CENTER_Y_MM to -500f..500f,
        KEY_TARGET_MARGIN_MM to -500f..500f,
        KEY_REQUIRED_R1_MM to 0f..200f,
        KEY_REQUIRED_R2_MM to 0f..200f
    )

    fun validateOverrideValue(key: String, value: Float): String? {
        val range = OVERRIDE_BOUNDS[key] ?: return "unknown override key"
        if (!value.isFinite()) return "not finite"
        if (value < range.start || value > range.endInclusive) {
            return String.format(
                java.util.Locale.US,
                "outside %.0f..%.0f",
                range.start,
                range.endInclusive
            )
        }
        return null
    }

    val ALPHA: GeometryCaseSpec = baseCaseWithCenters(
        caseId = CASE_ALPHA,
        title = "ALPHA — crowded harness & lowered optical baffle",
        description = "AVN shifted +20 mm inboard (X=-0.140 m), OPT lowered to Y=0.155 m.",
        avnCenter = Vec3(-0.140f, 0.01f, 0.02f),
        optCenter = Vec3(0.0f, 0.155f, 0.0f)
    )

    val BETA: GeometryCaseSpec = baseCaseWithCenters(
        caseId = CASE_BETA,
        title = "BETA — outboard avionics & lowered LiDAR",
        description = "AVN moved -15 mm outboard (X=-0.175 m), OPT lowered to Y=0.142 m.",
        avnCenter = Vec3(-0.175f, 0.01f, 0.02f),
        optCenter = Vec3(0.0f, 0.142f, 0.0f)
    )

    val ALPHA_TARGET_INFEASIBLE: GeometryCaseSpec = ALPHA.copy(
        title = "ALPHA — target margin >= +5.0 mm (bounded mitigations)",
        description = ALPHA.description + " Target +5.0 mm with AVN outboard <=12 mm and OPT riser <=8 mm.",
        targetMarginMm = 5.0f
    )

    fun forCaseName(
        rawName: String?,
        overrides: Map<String, Float> = emptyMap()
    ): GeometryCaseSpec {
        val normalized = rawName?.trim()?.uppercase()
        val hasOverrides = overrides.isNotEmpty()
        if (hasOverrides && (normalized.isNullOrEmpty() || normalized == CASE_CUSTOM || normalized == CASE_ALPHA || normalized == CASE_BETA)) {
            return fromOverrides(overrides, baseCase = when (normalized) {
                CASE_BETA -> BETA
                else -> ALPHA
            })
        }
        return when (normalized) {
            CASE_BETA -> BETA
            CASE_INFEASIBLE -> ALPHA_TARGET_INFEASIBLE
            CASE_CUSTOM -> fromOverrides(overrides)
            CASE_ALPHA, null, "" -> ALPHA
            else -> error("Unknown geometry case: $rawName")
        }
    }

    fun fromOverrides(
        overrides: Map<String, Float>,
        baseCase: GeometryCaseSpec = ALPHA
    ): GeometryCaseSpec {
        val baseAvn = baseCase.part(PartId.AVIONICS_BAY).centerMeters
        val baseOpt = baseCase.part(PartId.LIDAR_DOME).centerMeters
        val avnCenter = Vec3(
            x = overrides[KEY_AVN_CENTER_X_MM]?.takeIf { validateOverrideValue(KEY_AVN_CENTER_X_MM, it) == null }
                ?.let { it / 1000f } ?: baseAvn.x,
            y = overrides[KEY_AVN_CENTER_Y_MM]?.takeIf { validateOverrideValue(KEY_AVN_CENTER_Y_MM, it) == null }
                ?.let { it / 1000f } ?: baseAvn.y,
            z = baseAvn.z
        )
        val optCenter = Vec3(
            x = overrides[KEY_OPT_CENTER_X_MM]?.takeIf { validateOverrideValue(KEY_OPT_CENTER_X_MM, it) == null }
                ?.let { it / 1000f } ?: baseOpt.x,
            y = overrides[KEY_OPT_CENTER_Y_MM]?.takeIf { validateOverrideValue(KEY_OPT_CENTER_Y_MM, it) == null }
                ?.let { it / 1000f } ?: baseOpt.y,
            z = baseOpt.z
        )
        val parts = GeometryBaseCatalog.baseParts.map { part ->
            when (part.partId) {
                PartId.AVIONICS_BAY -> part.copy(centerMeters = avnCenter)
                PartId.LIDAR_DOME -> part.copy(centerMeters = optCenter)
                else -> part
            }
        }
        val rules = GeometryBaseCatalog.baseRules.map { rule ->
            when (rule.id) {
                GeometryBaseCatalog.RULE_AVN_CORE_ID ->
                    overrides[KEY_REQUIRED_R1_MM]
                        ?.takeIf { validateOverrideValue(KEY_REQUIRED_R1_MM, it) == null }
                        ?.let { rule.copy(requiredMm = it) } ?: rule
                GeometryBaseCatalog.RULE_OPT_AVN_ID ->
                    overrides[KEY_REQUIRED_R2_MM]
                        ?.takeIf { validateOverrideValue(KEY_REQUIRED_R2_MM, it) == null }
                        ?.let { rule.copy(requiredMm = it) } ?: rule
                else -> rule
            }
        }
        return GeometryCaseSpec(
            caseId = CASE_CUSTOM,
            title = "CUSTOM — runtime geometry overrides",
            description = "Runtime part-center overrides in millimetres: " +
                "AVN=(%.1f, %.1f) mm, OPT=(%.1f, %.1f) mm".format(
                    java.util.Locale.US,
                    avnCenter.x * 1000f,
                    avnCenter.y * 1000f,
                    optCenter.x * 1000f,
                    optCenter.y * 1000f
                ),
            parts = parts,
            rules = rules,
            mitigations = GeometryBaseCatalog.baseMitigations,
            targetMarginMm = overrides[KEY_TARGET_MARGIN_MM]
                ?.takeIf { validateOverrideValue(KEY_TARGET_MARGIN_MM, it) == null },
            isCustom = true
        )
    }

    /**
     * The same plan as typed values, so that the next question starts from where the parts are. A target is a question, not a part of the
     * plan: left in, it would be solved again at each step of 1 mm.
     */
    fun overridesOf(plan: GeometryCaseSpec): Map<String, Float> {
        val bay = plan.part(PartId.AVIONICS_BAY).centerMeters
        val optics = plan.part(PartId.LIDAR_DOME).centerMeters
        fun required(ruleId: String) = plan.rules.first { it.id == ruleId }.requiredMm
        return mapOf(
            KEY_AVN_CENTER_X_MM to bay.x * 1000f,
            KEY_AVN_CENTER_Y_MM to bay.y * 1000f,
            KEY_OPT_CENTER_X_MM to optics.x * 1000f,
            KEY_OPT_CENTER_Y_MM to optics.y * 1000f,
            KEY_REQUIRED_R1_MM to required(GeometryBaseCatalog.RULE_AVN_CORE_ID),
            KEY_REQUIRED_R2_MM to required(GeometryBaseCatalog.RULE_OPT_AVN_ID)
        ).mapValues { (key, value) -> value.coerceIn(OVERRIDE_BOUNDS.getValue(key)) }
    }

    fun parseOverrideTokens(raw: String?): Map<String, Float> {
        return parseOverrideTokensDetailed(raw).values
    }

    fun parseOverrideTokensDetailed(raw: String?): OverrideParseResult {
        if (raw.isNullOrBlank()) return OverrideParseResult(emptyMap(), emptyList())
        val result = LinkedHashMap<String, Float>()
        val rejected = mutableListOf<String>()
        val tokenRegex = Regex("""([A-Za-z_][A-Za-z0-9_]*)\s*=\s*([-+]?\d+(?:\.\d+)?(?:[eE][-+]?\d+)?)""")
        tokenRegex.findAll(raw).forEach { match ->
            val key = match.groupValues[1]
            if (key !in OVERRIDE_BOUNDS) return@forEach
            val rawValue = match.groupValues[2]
            val value = rawValue.toFloatOrNull()
            if (value == null) {
                rejected += "$key=$rawValue (invalid number)"
                return@forEach
            }
            val reason = validateOverrideValue(key, value)
            if (reason != null) {
                rejected += "$key=$rawValue ($reason)"
            } else {
                result[key] = value
            }
        }
        return OverrideParseResult(result, rejected)
    }

    private fun baseCaseWithCenters(
        caseId: String,
        title: String,
        description: String,
        avnCenter: Vec3,
        optCenter: Vec3
    ): GeometryCaseSpec {
        val parts = GeometryBaseCatalog.baseParts.map { part ->
            when (part.partId) {
                PartId.AVIONICS_BAY -> part.copy(centerMeters = avnCenter)
                PartId.LIDAR_DOME -> part.copy(centerMeters = optCenter)
                else -> part
            }
        }
        return GeometryCaseSpec(
            caseId = caseId,
            title = title,
            description = description,
            parts = parts,
            rules = GeometryBaseCatalog.baseRules,
            mitigations = GeometryBaseCatalog.baseMitigations
        )
    }
}
