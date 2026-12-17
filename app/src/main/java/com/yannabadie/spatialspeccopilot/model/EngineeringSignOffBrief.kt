package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class SignOffInterfaceDelta(
    val partId: PartId,
    val partCode: String,
    val partShortLabel: String,
    val constraintId: String,
    val constraintLabel: String,
    val requiredMm: Float,
    val revAMeasuredMm: Float,
    val revAMarginMm: Float,
    val revAStatus: ConstraintStatus,
    val revBMeasuredMm: Float,
    val revBMarginMm: Float,
    val revBStatus: ConstraintStatus,
    val marginGainMm: Float,
    val mitigationSummary: String
)

data class SignOffRevisionComparison(
    val revAPassingParts: Int,
    val revAWarningParts: Int,
    val revATotalParts: Int,
    val revBPassingParts: Int,
    val revBWarningParts: Int,
    val revBTotalParts: Int,
    val revAMarginSummary: String,
    val revBMarginSummary: String,
    val evolutionSummary: String,
    val interfaceDeltas: List<SignOffInterfaceDelta>
)

data class SignOffSpatialSnapshot(
    val selectedPartId: PartId,
    val selectedPartCode: String,
    val selectedPartLabel: String,
    val explodePercent: Int,
    val clearanceZonesVisible: Boolean,
    val measurementPinsVisible: Boolean,
    val activePins: List<MeasurementPinSpec>,
    val sectionCutEnabled: Boolean,
    val sectionAxis: SectionAxis,
    val sectionDepthPercent: Int,
    val sectionPlaneMeters: Float,
    val surfaceLocked: Boolean,
    val surfaceMode: SurfacePlacementMode,
    val surfaceId: String,
    val surfaceBadgeLabel: String,
    val surfaceSource: String,
    val surfaceMethod: String,
    val surfaceDetected: Boolean,
    val surfaceAnchorUuid: String?,
    val surfaceWidthMeters: Float,
    val surfaceDepthMeters: Float,
    val surfaceElevationYMeters: Float,
    val surfaceDiscoveryState: String,
    val surfaceTableCandidatesCount: Int,
    val surfaceRejectedTableDistanceMeters: Float?,
    val surfaceOffsetXMeters: Float,
    val surfaceOffsetZMeters: Float,
    val surfaceSnappedToCenter: Boolean,
    val surfaceProvenance: String = "REFERENCE_FALLBACK",
    val activeGeometryCaseId: String? = null,
    val avnCoreMarginMm: Float = 0f,
    val avnCoreRequiredMm: Float = 0f,
    val optAvnMarginMm: Float = 0f,
    val optAvnRequiredMm: Float = 0f,
    val assemblyScale: Float,
    val turntableYawDeg: Float,
    val turntablePitchDeg: Float,
    val meshStatusBadge: String
)

data class EngineeringSignOffBrief(
    val schemaVersion: String = SCHEMA_VERSION,
    val assemblyId: String,
    val assemblyTitle: String,
    val exportedAtUtc: String,
    val activeRevision: DesignVariant,
    val passingParts: Int,
    val warningParts: Int,
    val totalParts: Int,
    val complianceStatus: String,
    val signOffReady: Boolean,
    val copilotMode: String,
    val copilotExecutionMode: CopilotExecutionMode,
    val revisionComparison: SignOffRevisionComparison,
    val spatialState: SignOffSpatialSnapshot,
    val roomPlan: RoomPlanSummary? = null,
    val dslCommandLog: List<String>,
    val copilotIntentLog: List<CopilotIntentLogEntry>,
    val relativeOutputPath: String = EngineeringSignOffExporter.DEFAULT_RELATIVE_PATH
) {
    val activeRevisionShortCode: String
        get() = activeRevision.shortCode

    val dslEntryCount: Int
        get() = dslCommandLog.size

    companion object {
        const val SCHEMA_VERSION: String = "1.0"
    }
}

data class SignOffExportReceipt(
    val brief: EngineeringSignOffBrief,
    val relativePath: String,
    val absolutePath: String,
    val bytesWritten: Int,
    val jsonContent: String
)

/**
 * Pure-Kotlin, offline deterministic generator and atomic UTF-8 JSON exporter for
 * `ORBITAL-DOCK-M4` engineering sign-off briefs.
 *
 * Uses [PureKotlinJson.quote] directly (zero Android JSON stub dependencies) so all JVM unit tests
 * execute natively without Robolectric or Android stubs.
 */
class EngineeringSignOffExporter(
    private val utcClockIso: () -> String = {
        Instant.now().truncatedTo(ChronoUnit.SECONDS).toString()
    }
) {

    fun generateBrief(state: SpatialSpecState): EngineeringSignOffBrief {
        val activeSummary = state.auditSummary
        val revASummary = SpatialSpecCatalog.computeAuditSummary(DesignVariant.REV_A_BASELINE)
        val revBSummary = SpatialSpecCatalog.computeAuditSummary(DesignVariant.REV_B_MITIGATED)

        val deltas = buildCriticalInterfaceDeltas()
        val revAMargins = deltas.joinToString(" / ") { formatSignedMm(it.revAMarginMm) }
        val revBMargins = deltas.joinToString(" / ") { formatSignedMm(it.revBMarginMm) }
        val revAShortMargins = deltas.joinToString(" / ") { formatSignedValue(it.revAMarginMm) }
        val revBShortMargins = deltas.joinToString(" / ") { formatSignedValue(it.revBMarginMm) }

        val comparison = SignOffRevisionComparison(
            revAPassingParts = revASummary.passingParts,
            revAWarningParts = revASummary.warningParts,
            revATotalParts = revASummary.totalParts,
            revBPassingParts = revBSummary.passingParts,
            revBWarningParts = revBSummary.warningParts,
            revBTotalParts = revBSummary.totalParts,
            revAMarginSummary = revAMargins,
            revBMarginSummary = revBMargins,
            evolutionSummary = "Rev A ($revAShortMargins mm) -> Rev B ($revBShortMargins mm)",
            interfaceDeltas = deltas
        )

        val complianceStatus = if (activeSummary.warningParts == 0) {
            "${activeSummary.passingParts}/${activeSummary.totalParts} PASS"
        } else {
            "${activeSummary.passingParts}/${activeSummary.totalParts} PASS (${activeSummary.warningParts} WARN)"
        }

        val copilotMode = when (state.lastExecutionMode) {
            CopilotExecutionMode.LIVE_GEMINI -> "LIVE"
            CopilotExecutionMode.OFFLINE_DETERMINISTIC -> "OFFLINE"
            CopilotExecutionMode.OFFLINE_COMPUTED -> "OFFLINE_COMPUTED"
        }

        val snapshot = SignOffSpatialSnapshot(
            selectedPartId = state.selectedPartId,
            selectedPartCode = state.selectedPart.code,
            selectedPartLabel = state.selectedPart.shortLabel,
            explodePercent = state.explodePercent,
            clearanceZonesVisible = state.showClearanceZones,
            measurementPinsVisible = state.showMeasurementPins,
            activePins = state.measurementPins,
            sectionCutEnabled = state.sectionCutEnabled,
            sectionAxis = state.sectionAxis,
            sectionDepthPercent = state.sectionPercent,
            sectionPlaneMeters = state.sectionPlaneMeters,
            surfaceLocked = state.isSurfaceLocked,
            surfaceMode = state.surfacePlacementMode,
            surfaceId = state.detectedSurface.surfaceId,
            surfaceBadgeLabel = state.detectedSurface.badgeLabel,
            surfaceSource = state.detectedSurface.source.name,
            surfaceMethod = state.detectedSurface.methodLabel,
            surfaceDetected = state.detectedSurface.isDetected,
            surfaceAnchorUuid = state.detectedSurface.anchorUuid,
            surfaceWidthMeters = state.detectedSurface.widthMeters,
            surfaceDepthMeters = state.detectedSurface.depthMeters,
            surfaceElevationYMeters = state.detectedSurface.elevationYMeters,
            surfaceDiscoveryState = state.surfaceDiscoveryState.name,
            surfaceTableCandidatesCount = state.surfaceCandidates.size,
            surfaceRejectedTableDistanceMeters = state.surfaceRejectedTableDistanceMeters,
            surfaceOffsetXMeters = state.surfaceOffsetXMeters,
            surfaceOffsetZMeters = state.surfaceOffsetZMeters,
            surfaceSnappedToCenter = state.surfaceSnappedToCenter,
            surfaceProvenance = state.surfaceProvenance,
            activeGeometryCaseId = state.activeGeometryCaseId,
            avnCoreMarginMm = state.liveClearances.avnCore.marginMm,
            avnCoreRequiredMm = state.liveClearances.avnCore.requiredMm,
            optAvnMarginMm = state.liveClearances.optAvn.marginMm,
            optAvnRequiredMm = state.liveClearances.optAvn.requiredMm,
            assemblyScale = state.assemblyScale,
            turntableYawDeg = state.turntableYawDeg,
            turntablePitchDeg = state.turntablePitchDeg,
            meshStatusBadge = state.meshStatusBadge
        )

        return EngineeringSignOffBrief(
            assemblyId = SpatialSpecCatalog.ASSEMBLY_ID,
            assemblyTitle = SpatialSpecCatalog.ASSEMBLY_TITLE,
            exportedAtUtc = utcClockIso(),
            activeRevision = state.designVariant,
            passingParts = activeSummary.passingParts,
            warningParts = activeSummary.warningParts,
            totalParts = activeSummary.totalParts,
            complianceStatus = complianceStatus,
            signOffReady = activeSummary.warningParts == 0,
            copilotMode = copilotMode,
            copilotExecutionMode = state.lastExecutionMode,
            revisionComparison = comparison,
            spatialState = snapshot,
            roomPlan = state.displayedRoomPlan,
            dslCommandLog = state.dslCommandLog.toList(),
            copilotIntentLog = state.intentLog.sortedBy { it.sequence }
        )
    }

    fun formatPrettyJson(brief: EngineeringSignOffBrief): String {
        val sb = StringBuilder(2048)
        sb.append("{\n")
        sb.append("  \"schemaVersion\": ").append(q(brief.schemaVersion)).append(",\n")
        sb.append("  \"assemblyId\": ").append(q(brief.assemblyId)).append(",\n")
        sb.append("  \"assemblyTitle\": ").append(q(brief.assemblyTitle)).append(",\n")
        sb.append("  \"exportedAtUtc\": ").append(q(brief.exportedAtUtc)).append(",\n")
        sb.append("  \"outputFile\": ").append(q(brief.relativeOutputPath)).append(",\n")
        sb.append("  \"activeRevision\": {\n")
        sb.append("    \"id\": ").append(q(brief.activeRevision.name)).append(",\n")
        sb.append("    \"shortCode\": ").append(q(brief.activeRevision.shortCode)).append(",\n")
        sb.append("    \"badgeLabel\": ").append(q(brief.activeRevision.badgeLabel)).append("\n")
        sb.append("  },\n")
        sb.append("  \"compliance\": {\n")
        sb.append("    \"status\": ").append(q(brief.complianceStatus)).append(",\n")
        sb.append("    \"signOffReady\": ").append(brief.signOffReady).append(",\n")
        sb.append("    \"passingParts\": ").append(brief.passingParts).append(",\n")
        sb.append("    \"warningParts\": ").append(brief.warningParts).append(",\n")
        sb.append("    \"totalParts\": ").append(brief.totalParts).append("\n")
        sb.append("  },\n")
        sb.append("  \"copilot\": {\n")
        sb.append("    \"mode\": ").append(q(brief.copilotMode)).append(",\n")
        sb.append("    \"executionMode\": ").append(q(brief.copilotExecutionMode.name)).append(",\n")
        sb.append("    \"badgeLabel\": ").append(q(brief.copilotExecutionMode.badgeLabel)).append("\n")
        sb.append("  },\n")

        val rp = brief.roomPlan
        if (rp == null) {
            sb.append("  \"roomPlan\": null,\n")
        } else {
            sb.append("  \"roomPlan\": {\n")
            sb.append("    \"available\": ").append(rp.available).append(",\n")
            sb.append("    \"tableId\": ").append(rp.tableId?.let { q(it) } ?: "null").append(",\n")
            sb.append("    \"tableWidthMeters\": ").append(rp.tableWidthMeters?.let { fmt(it, 3) } ?: "null").append(",\n")
            sb.append("    \"tableDepthMeters\": ").append(rp.tableDepthMeters?.let { fmt(it, 3) } ?: "null").append(",\n")
            sb.append("    \"contourAvailable\": ").append(rp.contourAvailable).append(",\n")
            sb.append("    \"requestedScale\": ").append(fmt(rp.requestedScale, 2)).append(",\n")
            sb.append("    \"plannedScale\": ").append(fmt(rp.plannedScale, 2)).append(",\n")
            sb.append("    \"requestedExplodePercent\": ").append((rp.requestedExplodeFraction * 100f).roundToInt()).append(",\n")
            sb.append("    \"plannedExplodePercent\": ").append((rp.plannedExplodeFraction * 100f).roundToInt()).append(",\n")
            sb.append("    \"maxFittingScale\": ").append(rp.maxFittingScale?.let { fmt(it, 2) } ?: "null").append(",\n")
            sb.append("    \"maxFittingExplodePercent\": ")
                .append(rp.maxFittingExplodeFraction?.let { (it * 100f).roundToInt().toString() } ?: "null").append(",\n")
            sb.append("    \"overrunMeters\": ").append(fmt(rp.overrunMeters, 3)).append(",\n")
            sb.append("    \"overrunCentimeters\": ").append(fmt(rp.overrunMeters * 100f, 1)).append(",\n")
            sb.append("    \"fits\": ").append(rp.fits).append(",\n")
            sb.append("    \"refused\": ").append(rp.refused).append(",\n")
            sb.append("    \"changedScale\": ").append(rp.changedScale).append(",\n")
            sb.append("    \"changedExplode\": ").append(rp.changedExplode).append(",\n")
            sb.append("    \"summary\": ").append(q(rp.summaryLine)).append("\n")
            sb.append("  },\n")
        }

        val cmp = brief.revisionComparison
        sb.append("  \"revisionComparison\": {\n")
        sb.append("    \"revA\": {\n")
        sb.append("      \"label\": \"Rev A\",\n")
        sb.append("      \"passingParts\": ").append(cmp.revAPassingParts).append(",\n")
        sb.append("      \"warningParts\": ").append(cmp.revAWarningParts).append(",\n")
        sb.append("      \"totalParts\": ").append(cmp.revATotalParts).append(",\n")
        sb.append("      \"criticalMargins\": ").append(q(cmp.revAMarginSummary)).append("\n")
        sb.append("    },\n")
        sb.append("    \"revB\": {\n")
        sb.append("      \"label\": \"Rev B\",\n")
        sb.append("      \"passingParts\": ").append(cmp.revBPassingParts).append(",\n")
        sb.append("      \"warningParts\": ").append(cmp.revBWarningParts).append(",\n")
        sb.append("      \"totalParts\": ").append(cmp.revBTotalParts).append(",\n")
        sb.append("      \"criticalMargins\": ").append(q(cmp.revBMarginSummary)).append("\n")
        sb.append("    },\n")
        sb.append("    \"marginEvolution\": ").append(q(cmp.evolutionSummary)).append(",\n")
        sb.append("    \"interfaceDeltas\": [\n")
        cmp.interfaceDeltas.forEachIndexed { idx, delta ->
            sb.append("      {\n")
            sb.append("        \"partId\": ").append(q(delta.partId.name)).append(",\n")
            sb.append("        \"partCode\": ").append(q(delta.partCode)).append(",\n")
            sb.append("        \"constraintId\": ").append(q(delta.constraintId)).append(",\n")
            sb.append("        \"constraintLabel\": ").append(q(delta.constraintLabel)).append(",\n")
            sb.append("        \"requiredMm\": ").append(fmt(delta.requiredMm, 1)).append(",\n")
            sb.append("        \"revAMeasuredMm\": ").append(fmt(delta.revAMeasuredMm, 1)).append(",\n")
            sb.append("        \"revAMarginMm\": ").append(fmt(delta.revAMarginMm, 1)).append(",\n")
            sb.append("        \"revAStatus\": ").append(q(delta.revAStatus.name)).append(",\n")
            sb.append("        \"revBMeasuredMm\": ").append(fmt(delta.revBMeasuredMm, 1)).append(",\n")
            sb.append("        \"revBMarginMm\": ").append(fmt(delta.revBMarginMm, 1)).append(",\n")
            sb.append("        \"revBStatus\": ").append(q(delta.revBStatus.name)).append(",\n")
            sb.append("        \"marginGainMm\": ").append(fmt(delta.marginGainMm, 1)).append(",\n")
            sb.append("        \"mitigation\": ").append(q(delta.mitigationSummary)).append("\n")
            sb.append("      }")
            if (idx < cmp.interfaceDeltas.lastIndex) sb.append(",")
            sb.append("\n")
        }
        sb.append("    ]\n")
        sb.append("  },\n")

        val sp = brief.spatialState
        sb.append("  \"spatialState\": {\n")
        sb.append("    \"selectedPart\": {\n")
        sb.append("      \"id\": ").append(q(sp.selectedPartId.name)).append(",\n")
        sb.append("      \"code\": ").append(q(sp.selectedPartCode)).append(",\n")
        sb.append("      \"label\": ").append(q(sp.selectedPartLabel)).append("\n")
        sb.append("    },\n")
        sb.append("    \"explodePercent\": ").append(sp.explodePercent).append(",\n")
        sb.append("    \"clearanceZonesVisible\": ").append(sp.clearanceZonesVisible).append(",\n")
        sb.append("    \"measurementPinsVisible\": ").append(sp.measurementPinsVisible).append(",\n")
        sb.append("    \"measurementPins\": [\n")
        sp.activePins.forEachIndexed { idx, pin ->
            sb.append("      {\n")
            sb.append("        \"pinId\": ").append(q(pin.id)).append(",\n")
            sb.append("        \"partCode\": ").append(q(pin.partCode)).append(",\n")
            sb.append("        \"constraintId\": ").append(q(pin.constraintId)).append(",\n")
            sb.append("        \"marginMm\": ").append(fmt(pin.marginMm, 1)).append(",\n")
            sb.append("        \"formattedMargin\": ").append(q(pin.formattedMargin)).append(",\n")
            sb.append("        \"status\": ").append(q(pin.status.name)).append("\n")
            sb.append("      }")
            if (idx < sp.activePins.lastIndex) sb.append(",")
            sb.append("\n")
        }
        sb.append("    ],\n")
        sb.append("    \"sectionCut\": {\n")
        sb.append("      \"enabled\": ").append(sp.sectionCutEnabled).append(",\n")
        sb.append("      \"axis\": ").append(q(sp.sectionAxis.name)).append(",\n")
        sb.append("      \"axisLabel\": ").append(q(sp.sectionAxis.shortLabel)).append(",\n")
        sb.append("      \"depthPercent\": ").append(sp.sectionDepthPercent).append(",\n")
        sb.append("      \"planeMeters\": ").append(fmt(sp.sectionPlaneMeters, 3)).append("\n")
        sb.append("    },\n")
        sb.append("    \"surfacePlacement\": {\n")
        sb.append("      \"locked\": ").append(sp.surfaceLocked).append(",\n")
        sb.append("      \"mode\": ").append(q(sp.surfaceMode.name)).append(",\n")
        sb.append("      \"badgeLabel\": ").append(q(sp.surfaceBadgeLabel)).append(",\n")
        sb.append("      \"surfaceId\": ").append(q(sp.surfaceId)).append(",\n")
        sb.append("      \"source\": ").append(q(sp.surfaceSource)).append(",\n")
        sb.append("      \"method\": ").append(q(sp.surfaceMethod)).append(",\n")
        sb.append("      \"detected\": ").append(sp.surfaceDetected).append(",\n")
        sb.append("      \"anchorUuid\": ").append(sp.surfaceAnchorUuid?.let { q(it) } ?: "null").append(",\n")
        sb.append("      \"widthMeters\": ").append(fmt(sp.surfaceWidthMeters, 3)).append(",\n")
        sb.append("      \"depthMeters\": ").append(fmt(sp.surfaceDepthMeters, 3)).append(",\n")
        sb.append("      \"elevationYMeters\": ").append(fmt(sp.surfaceElevationYMeters, 3)).append(",\n")
        sb.append("      \"discoveryState\": ").append(q(sp.surfaceDiscoveryState)).append(",\n")
        sb.append("      \"tableCandidatesCount\": ").append(sp.surfaceTableCandidatesCount).append(",\n")
        sb.append("      \"rejectedTableDistanceMeters\": ")
            .append(sp.surfaceRejectedTableDistanceMeters?.let { fmt(it, 3) } ?: "null").append(",\n")
        sb.append("      \"offsetXMeters\": ").append(fmt(sp.surfaceOffsetXMeters, 3)).append(",\n")
        sb.append("      \"offsetZMeters\": ").append(fmt(sp.surfaceOffsetZMeters, 3)).append(",\n")
        sb.append("      \"snappedToCenter\": ").append(sp.surfaceSnappedToCenter).append("\n")
        sb.append("    },\n")
        sb.append("    \"surfaceProvenance\": ").append(q(sp.surfaceProvenance)).append(",\n")
        sb.append("    \"surfaceSimulated\": ")
            .append(sp.surfaceProvenance == "EMULATOR_SIMULATED").append(",\n")
        sb.append("    \"activeGeometryCaseId\": ")
            .append(sp.activeGeometryCaseId?.let { q(it) } ?: "null").append(",\n")
        sb.append("    \"liveClearances\": {\n")
        sb.append("      \"avnCoreMarginMm\": ").append(fmt(sp.avnCoreMarginMm, 2)).append(",\n")
        sb.append("      \"avnCoreRequiredMm\": ").append(fmt(sp.avnCoreRequiredMm, 1)).append(",\n")
        sb.append("      \"optAvnMarginMm\": ").append(fmt(sp.optAvnMarginMm, 2)).append(",\n")
        sb.append("      \"optAvnRequiredMm\": ").append(fmt(sp.optAvnRequiredMm, 1)).append("\n")
        sb.append("    },\n")
        sb.append("    \"assemblyScale\": ").append(fmt(sp.assemblyScale, 2)).append(",\n")
        sb.append("    \"turntableYawDeg\": ").append(fmt(sp.turntableYawDeg, 1)).append(",\n")
        sb.append("    \"turntablePitchDeg\": ").append(fmt(sp.turntablePitchDeg, 1)).append(",\n")
        sb.append("    \"meshStatus\": ").append(q(sp.meshStatusBadge)).append("\n")
        sb.append("  },\n")

        sb.append("  \"dslLog\": {\n")
        sb.append("    \"entryCount\": ").append(brief.dslEntryCount).append(",\n")
        sb.append("    \"commands\": [")
        if (brief.dslCommandLog.isNotEmpty()) {
            sb.append("\n")
            brief.dslCommandLog.forEachIndexed { idx, cmd ->
                sb.append("      ").append(q(cmd))
                if (idx < brief.dslCommandLog.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("    ")
        }
        sb.append("],\n")
        sb.append("    \"copilotPlans\": [")
        if (brief.copilotIntentLog.isNotEmpty()) {
            sb.append("\n")
            brief.copilotIntentLog.forEachIndexed { idx, entry ->
                sb.append("      {\n")
                sb.append("        \"sequence\": ").append(entry.sequence).append(",\n")
                sb.append("        \"intentId\": ").append(q(entry.intentId)).append(",\n")
                sb.append("        \"scenarioId\": ").append(q(entry.scenarioId.name)).append(",\n")
                sb.append("        \"providerId\": ").append(q(entry.providerId)).append(",\n")
                sb.append("        \"executionMode\": ").append(q(entry.executionMode.name)).append(",\n")
                sb.append("        \"userPrompt\": ").append(q(entry.userPrompt)).append(",\n")
                sb.append("        \"resultingVariant\": ").append(q(entry.resultingVariant.name)).append(",\n")
                sb.append("        \"resultingAdvisories\": ").append(entry.resultingAdvisories).append(",\n")
                sb.append("        \"source\": ").append(q(entry.source)).append(",\n")
                sb.append("        \"caseId\": ").append(entry.caseId?.let { q(it) } ?: "null").append(",\n")
                sb.append("        \"inputHash\": ").append(entry.inputHash?.let { q(it) } ?: "null").append(",\n")
                sb.append("        \"findingsSummary\": ").append(entry.findingsSummary?.let { q(it) } ?: "null").append(",\n")
                sb.append("        \"decision\": ").append(q(entry.decision)).append(",\n")
                sb.append("        \"dslStatements\": [")
                entry.dslStatements.forEachIndexed { sIdx, stmt ->
                    if (sIdx > 0) sb.append(", ")
                    sb.append(q(stmt))
                }
                sb.append("]\n")
                sb.append("      }")
                if (idx < brief.copilotIntentLog.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("    ")
        }
        sb.append("]\n")
        sb.append("  }\n")
        sb.append("}\n")
        return sb.toString()
    }

    fun exportToFilesDir(
        state: SpatialSpecState,
        filesDir: File
    ): SignOffExportReceipt {
        if (!filesDir.exists()) {
            filesDir.mkdirs()
        }
        val brief = generateBrief(state)
        val prettyJson = formatPrettyJson(brief)
        val utf8Bytes = prettyJson.toByteArray(StandardCharsets.UTF_8)

        val targetFile = File(filesDir, FILE_NAME)
        val tempFile = File(filesDir, "$FILE_NAME.tmp")
        tempFile.outputStream().use { out ->
            out.write(utf8Bytes)
            out.flush()
            runCatching { out.fd.sync() }
        }

        try {
            Files.move(
                tempFile.toPath(),
                targetFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Throwable) {
            Files.move(
                tempFile.toPath(),
                targetFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }

        return SignOffExportReceipt(
            brief = brief,
            relativePath = DEFAULT_RELATIVE_PATH,
            absolutePath = targetFile.absolutePath,
            bytesWritten = utf8Bytes.size,
            jsonContent = prettyJson
        )
    }

    private fun buildCriticalInterfaceDeltas(): List<SignOffInterfaceDelta> {
        val specs = listOf(
            Triple(
                PartId.AVIONICS_BAY,
                "CLR-AVN-01",
                "Outboard -42 mm X / -18 mm Y avionics bracket & 90-deg backshell"
            ),
            Triple(
                PartId.LIDAR_DOME,
                "CLR-OPT-01",
                "Axial +32 mm Y optical pedestal riser collar"
            )
        )
        return specs.map { (partId, constraintId, mitigation) ->
            val partA = SpatialSpecCatalog.requirePart(partId, DesignVariant.REV_A_BASELINE)
            val partB = SpatialSpecCatalog.requirePart(partId, DesignVariant.REV_B_MITIGATED)
            val cA = partA.constraints.first { it.id == constraintId }
            val cB = partB.constraints.first { it.id == constraintId }
            SignOffInterfaceDelta(
                partId = partId,
                partCode = partA.code,
                partShortLabel = partA.shortLabel,
                constraintId = constraintId,
                constraintLabel = cA.label,
                requiredMm = cA.requiredMm,
                revAMeasuredMm = cA.measuredMm,
                revAMarginMm = cA.marginMm,
                revAStatus = cA.status,
                revBMeasuredMm = cB.measuredMm,
                revBMarginMm = cB.marginMm,
                revBStatus = cB.status,
                marginGainMm = ((cB.marginMm - cA.marginMm) * 10f).roundToInt() / 10f,
                mitigationSummary = mitigation
            )
        }
    }

    private fun formatSignedValue(valueMm: Float): String {
        val rounded = (valueMm * 10f).roundToInt() / 10f
        val sign = if (rounded >= 0f) "+" else "-"
        return String.format(Locale.US, "%s%.1f", sign, abs(rounded))
    }

    private fun formatSignedMm(valueMm: Float): String = "${formatSignedValue(valueMm)} mm"

    private fun fmt(value: Float, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", value)

    private fun q(value: String): String = PureKotlinJson.quote(value)

    companion object {
        const val FILE_NAME: String = "signoff_orbital_dock_m4.json"
        const val DEFAULT_RELATIVE_PATH: String = "files/$FILE_NAME"
    }
}
