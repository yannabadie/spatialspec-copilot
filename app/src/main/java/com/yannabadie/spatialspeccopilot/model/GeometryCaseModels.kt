package com.yannabadie.spatialspeccopilot.model

import java.util.Locale
import kotlin.math.sqrt

enum class DiagnosisStatus {
    CANDIDATE,
    FEASIBLE,
    INFEASIBLE
}

data class PartBoxSpec(
    val partId: PartId,
    val centerMeters: Vec3,
    val sizeMeters: Vec3
) {
    fun centerOn(axis: SectionAxis): Float = when (axis) {
        SectionAxis.X_LATERAL -> centerMeters.x
        SectionAxis.Y_AXIAL -> centerMeters.y
        SectionAxis.Z_FORE_AFT -> centerMeters.z
    }

    fun sizeOn(axis: SectionAxis): Float = when (axis) {
        SectionAxis.X_LATERAL -> sizeMeters.x
        SectionAxis.Y_AXIAL -> sizeMeters.y
        SectionAxis.Z_FORE_AFT -> sizeMeters.z
    }

    fun minOn(axis: SectionAxis): Float = centerOn(axis) - sizeOn(axis) * 0.5f

    fun maxOn(axis: SectionAxis): Float = centerOn(axis) + sizeOn(axis) * 0.5f
}

data class ClearanceRuleSpec(
    val id: String,
    val label: String,
    val partA: PartId,
    val partB: PartId,
    val axis: SectionAxis,
    val requiredMm: Float
)

data class MitigationOption(
    val id: String,
    val label: String,
    val partId: PartId,
    val axis: SectionAxis,
    val deltaMeters: Vec3,
    val maxTravelMeters: Float
) {
    val magnitudeMeters: Float
        get() = sqrt(
            deltaMeters.x * deltaMeters.x +
                deltaMeters.y * deltaMeters.y +
                deltaMeters.z * deltaMeters.z
        )

    fun boundedDelta(): Vec3 {
        val magnitude = magnitudeMeters
        if (!magnitude.isFinite() || magnitude <= maxTravelMeters || maxTravelMeters <= 0f) {
            return deltaMeters
        }
        val scale = maxTravelMeters / magnitude
        return deltaMeters * scale
    }
}

data class GeometryCaseSpec(
    val caseId: String,
    val title: String,
    val description: String,
    val parts: List<PartBoxSpec>,
    val rules: List<ClearanceRuleSpec>,
    val mitigations: List<MitigationOption> = emptyList(),
    val targetMarginMm: Float? = null,
    val isCustom: Boolean = false
) {
    fun part(partId: PartId): PartBoxSpec =
        parts.firstOrNull { it.partId == partId }
            ?: error("Geometry case ${caseId} is missing part ${partId.name}")
}

data class ComputedFinding(
    val ruleId: String,
    val label: String,
    val partA: PartId,
    val partB: PartId,
    val axis: SectionAxis,
    val measuredGapMm: Float,
    val requiredMm: Float,
    val marginMm: Float,
    val status: ConstraintStatus,
    val interfaceCoordMeters: Float,
    val sectionDepth: Float,
    val evidence: String
) {
    val worstPartId: PartId
        get() = partA

    fun formattedMargin(): String =
        String.format(Locale.US, "%+.1f mm", marginMm)
}

data class ComputedDiagnosis(
    val caseId: String,
    val findings: List<ComputedFinding>,
    val worstFinding: ComputedFinding,
    val totalPass: Int,
    val totalWarn: Int,
    val inputHash: String,
    val engineVersion: String = GeometryDiagnosisEngineConstants.ENGINE_VERSION
)

object GeometryDiagnosisEngineConstants {
    const val ENGINE_VERSION: String = "rule-based-geometry-v1"
    const val SECTION_SPAN_METERS: Float = 0.48f
    const val SECTION_HALF_SPAN_METERS: Float = 0.24f
    const val PROVIDER_ID: String = "offline-rule-diagnosis-v1"
}

data class DiagnosisProposal(
    val status: DiagnosisStatus,
    val actions: List<SpatialAction>,
    val headline: String,
    val rationale: String,
    val findings: List<ComputedFinding>,
    val infeasibleReason: String? = null,
    val bestAchievableMarginMm: Float? = null,
    val targetMarginMm: Float? = null,
    val shortfallMm: Float? = null,
    val limitingRule: String? = null,
    val caseId: String = "",
    val caseSpec: GeometryCaseSpec? = null,
    val inputHash: String = "",
    val intentId: String = "",
    val providerId: String = GeometryDiagnosisEngineConstants.PROVIDER_ID,
    val userPrompt: String = "",
    val diagnosis: ComputedDiagnosis? = null,
    val overrides: Map<String, Float> = emptyMap(),
    val roomPlan: RoomPlanSummary? = null
) {
    val isInfeasible: Boolean
        get() = status == DiagnosisStatus.INFEASIBLE
}

data class RoomPlanSummary(
    val available: Boolean,
    val tableId: String? = null,
    val tableWidthMeters: Float? = null,
    val tableDepthMeters: Float? = null,
    val contourAvailable: Boolean = false,
    val requestedScale: Float = 1f,
    val plannedScale: Float = 1f,
    val requestedExplodeFraction: Float = 0f,
    val plannedExplodeFraction: Float = 0f,
    val maxFittingScale: Float? = null,
    val maxFittingExplodeFraction: Float? = null,
    val overrunMeters: Float = 0f,
    val fits: Boolean = true,
    val refused: Boolean = false,
    val changedScale: Boolean = false,
    val changedExplode: Boolean = false,
    val summaryLine: String = ""
)

/**
 * Target-based INFEASIBLE lines (best achievable / shortfall / limiting rule). Returns null for a
 * room-overflow refusal, whose proposal has no target diagnosis and must not show "+0.0 mm".
 */
fun DiagnosisProposal.infeasibleSummaryLine(): String? {
    val hasTarget = targetMarginMm != null || bestAchievableMarginMm != null || shortfallMm != null
    if (!hasTarget) return null
    return String.format(
        java.util.Locale.US,
        "Target %+.1f mm · best achievable %+.1f mm · shortfall %.1f mm · limiting %s · actions: none (no mutation)",
        targetMarginMm ?: 0f,
        bestAchievableMarginMm ?: 0f,
        shortfallMm ?: 0f,
        limitingRule ?: "n/a"
    )
}

enum class RoomPlanContourTone { DEFAULT, AMBER, RED }

/** Contour feedback for the current room plan: amber when reduced, red when refused. */
fun RoomPlanSummary?.contourTone(): RoomPlanContourTone = when {
    this == null -> RoomPlanContourTone.DEFAULT
    this.refused -> RoomPlanContourTone.RED
    this.available && (this.changedScale || this.changedExplode) -> RoomPlanContourTone.AMBER
    else -> RoomPlanContourTone.DEFAULT
}

object GeometryBaseCatalog {
    const val RULE_AVN_CORE_ID: String = "R1"
    const val RULE_OPT_AVN_ID: String = "R2"

    /**
     * Single source of truth for clearance requirements and physical geometry.
     * Box sizes come from the authored USDZ models (metres, full extents, X/Y/Z after root rotation):
     *   CORE 0.140 x 0.226 x 0.140, AVN 0.141 x 0.120 x 0.113, OPT 0.130 x 0.170 x 0.130.
     * Requirements justify the existing inspection rules: 30 mm minimum HV harness bend radius
     * against the core bulkhead, 25 mm minimum optical FOV-cone keep-out above the avionics bus.
     */
    const val AVN_CORE_REQUIRED_MM: Float = 30.0f
    const val OPT_AVN_REQUIRED_MM: Float = 25.0f
    const val COLLAR_FOOT_BELOW_PIVOT_M: Float = 0.190f

    val baseParts: List<PartBoxSpec> = listOf(
        PartBoxSpec(PartId.BASE_RING, Vec3(0.0f, -0.16f, 0.0f), Vec3(0.20f, 0.045f, 0.20f)),
        PartBoxSpec(PartId.CORE_MANIFOLD, Vec3(0.0f, -0.01f, 0.0f), Vec3(0.140f, 0.226f, 0.140f)),
        PartBoxSpec(PartId.AVIONICS_BAY, Vec3(-0.16f, 0.01f, 0.02f), Vec3(0.141f, 0.120f, 0.113f)),
        PartBoxSpec(PartId.THERMAL_RADIATOR, Vec3(0.165f, 0.015f, -0.01f), Vec3(0.15f, 0.185f, 0.042f)),
        PartBoxSpec(PartId.LIDAR_DOME, Vec3(0.0f, 0.16f, 0.0f), Vec3(0.130f, 0.170f, 0.130f))
    )

    val baseRules: List<ClearanceRuleSpec> = listOf(
        ClearanceRuleSpec(
            id = RULE_AVN_CORE_ID,
            label = "AVN ↔ CORE lateral harness clearance (X)",
            partA = PartId.AVIONICS_BAY,
            partB = PartId.CORE_MANIFOLD,
            axis = SectionAxis.X_LATERAL,
            requiredMm = AVN_CORE_REQUIRED_MM
        ),
        ClearanceRuleSpec(
            id = RULE_OPT_AVN_ID,
            label = "OPT ↔ AVN optical baffle clearance (Y)",
            partA = PartId.LIDAR_DOME,
            partB = PartId.AVIONICS_BAY,
            axis = SectionAxis.Y_AXIAL,
            requiredMm = OPT_AVN_REQUIRED_MM
        )
    )

    val baseMitigations: List<MitigationOption> = listOf(
        MitigationOption(
            id = "M1-AVN-OUTBOARD",
            label = "AVN outboard bracket travel (max 12 mm)",
            partId = PartId.AVIONICS_BAY,
            axis = SectionAxis.X_LATERAL,
            deltaMeters = Vec3(-0.012f, 0.0f, 0.0f),
            maxTravelMeters = 0.012f
        ),
        MitigationOption(
            id = "M2-OPT-RISER",
            label = "OPT riser travel (max 8 mm)",
            partId = PartId.LIDAR_DOME,
            axis = SectionAxis.Y_AXIAL,
            deltaMeters = Vec3(0.0f, 0.008f, 0.0f),
            maxTravelMeters = 0.008f
        )
    )

    fun baseCenter(partId: PartId): Vec3? =
        baseParts.firstOrNull { it.partId == partId }?.centerMeters
}
