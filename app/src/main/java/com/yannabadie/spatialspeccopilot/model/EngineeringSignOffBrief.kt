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
    /** The active layout in words, and its margins: on the card only, the JSON has the numbers. */
    val activeLayoutLabel: String,
    val activeMarginSummary: String,
    val passingParts: Int,
    val warningParts: Int,
    val totalParts: Int,
    val complianceStatus: String,
    val signOffReady: Boolean,
    val copilotMode: String,
    val copilotExecutionMode: CopilotExecutionMode,
    val revisionComparison: SignOffRevisionComparison,
    val spatialState: SignOffSpatialSnapshot,
    val roomPlanApplied: RoomPlanSummary? = null,
    val roomPlanPending: RoomPlanSummary? = null,
    val pendingCaseId: String? = null,
    val pendingStatus: String? = null,
    val pendingTargetOffsetXMeters: Float? = null,
    val pendingTargetOffsetZMeters: Float? = null,
    val pendingTargetYawDeg: Float? = null,
    val renderedVisiblePartIds: List<PartId> = emptyList(),
    val effectiveIsolation: List<PartId> = emptyList(),
    val appliedMutations: List<String>,
    val requestedMutations: List<String> = emptyList(),
    val eventLog: List<String> = emptyList(),
    val copilotIntentLog: List<CopilotIntentLogEntry>,
    val commandLogLimit: Int = SpatialSpecReducer.MAX_DSL_COMMAND_LOG,
    val copilotIntentLimit: Int = SpatialSpecReducer.MAX_INTENT_LOG,
    val relativeOutputPath: String = EngineeringSignOffExporter.DEFAULT_RELATIVE_PATH,
    val copilotBadgeLabel: String? = null
) {
    /** The mode as the card and the banner write it. The exported file and the log keep [copilotMode]. */
    val copilotModeOnScreen: String
        get() = if (copilotMode == "OFFLINE_COMPUTED") "CHECKED ON DEVICE" else copilotMode

    /** The result as the card and the banner write it. The exported file and the log keep [complianceStatus]. */
    val partsOnScreen: String
        get() = ActiveLayoutPolicy.gapsRight(passingParts, totalParts)

    val activeRevisionShortCode: String
        get() = activeRevision.shortCode

    val dslCommandLog: List<String>
        get() = appliedMutations

    val dslEntryCount: Int
        get() = appliedMutations.size

    /** Whether everything the card writes about the table still is so: layout (its name starts with the revision), parts, gaps, exploded view, place. */
    fun stillDescribes(state: SpatialSpecState): Boolean {
        val parts = state.auditSummary
        val gaps = state.liveClearances
        return activeLayoutLabel == ActiveLayoutPolicy.describe(state).label &&
            passingParts == parts.passingParts && totalParts == parts.totalParts &&
            formatSignedValue(spatialState.avnCoreMarginMm) == formatSignedValue(gaps.avnCore.marginMm) &&
            formatSignedValue(spatialState.optAvnMarginMm) == formatSignedValue(gaps.optAvn.marginMm) &&
            spatialState.explodePercent == state.explodePercent &&
            spatialState.surfaceMode == state.surfacePlacementMode &&
            (!state.isSurfaceLocked || spatialState.surfaceId == state.detectedSurface.surfaceId)
    }

    companion object {
        const val SCHEMA_VERSION: String = "2.0"
        const val SCHEMA_VERSION_AI: String = "2.1"
    }
}

data class SignOffExportReceipt(
    val brief: EngineeringSignOffBrief,
    val relativePath: String,
    val absolutePath: String,
    val bytesWritten: Int,
    val jsonContent: String
)

/** Result of handling a sign-off export request before it reaches the reducer. */
data class SignOffExportDispatch(
    val action: SpatialAction,
    val logMessage: String,
    val isWarning: Boolean,
    val succeeded: Boolean
)

object SignOffExportDispatchHandler {
    const val FAILURE_MESSAGE: String =
        "Engineering Sign-Off file write failed; previous export kept."

    /**
     * CompleteSignOffExport is reserved for a successful disk write. Any failure emits the
     * explicit FailSignOffExport action so the reducer records the failure without mutating
     * commands or overwriting the last valid export.
     */
    fun handle(
        state: SpatialSpecState,
        write: (SpatialSpecState) -> SignOffExportReceipt
    ): SignOffExportDispatch {
        val result = runCatching { write(state) }
        return result.fold(
            onSuccess = { receipt ->
                val brief = receipt.brief
                SignOffExportDispatch(
                    action = SpatialAction.CompleteSignOffExport(brief),
                    logMessage = "Exported Engineering Sign-Off Brief -> ${receipt.relativePath} " +
                        "(${receipt.bytesWritten} bytes, ${brief.activeRevisionShortCode}, " +
                        "${brief.complianceStatus}, ${brief.copilotMode}, ${brief.dslEntryCount} DSL ops)",
                    isWarning = false,
                    succeeded = true
                )
            },
            onFailure = { err ->
                SignOffExportDispatch(
                    action = SpatialAction.FailSignOffExport(FAILURE_MESSAGE),
                    logMessage = "Engineering Sign-Off file write failed: ${err.javaClass.simpleName}",
                    isWarning = true,
                    succeeded = false
                )
            }
        )
    }
}

/** A margin as the card writes it. */
private fun formatSignedValue(valueMm: Float): String {
    val rounded = (valueMm * 10f).roundToInt() / 10f
    val sign = if (rounded >= 0f) "+" else "-"
    return String.format(Locale.US, "%s%.1f", sign, abs(rounded))
}

private data class RoomPlanIdentity(
    val caseId: String?,
    val status: String,
    val targetOffsetX: Float,
    val targetOffsetZ: Float,
    val targetYaw: Float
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

        val layout = ActiveLayoutPolicy.describe(state)
        val activeMarginSummary = if (layout.moved) {
            val live = state.liveClearances
            val activeMargins = listOf(live.avnCore, live.optAvn).joinToString(" / ") { formatSignedValue(it.marginMm) }
            val revisionMargins = when (state.designVariant) {
                DesignVariant.REV_A_BASELINE -> revAShortMargins
                DesignVariant.REV_B_MITIGATED -> revBShortMargins
            }
            "${state.designVariant.plainName} $revisionMargins → ${layout.marginWord} $activeMargins mm"
        } else {
            "Rev A $revAShortMargins → Rev B $revBShortMargins mm"
        }

        val complianceStatus = if (activeSummary.warningParts == 0) {
            "${activeSummary.passingParts}/${activeSummary.totalParts} PASS"
        } else {
            "${activeSummary.passingParts}/${activeSummary.totalParts} PASS (${activeSummary.warningParts} WARN)"
        }

        val activeGeminiEntry = state.intentLog.firstOrNull {
            it.decision == "APPLIED" && it.caseId == state.activeGeometryCaseId && it.ai != null
        }
        val effectiveExecutionMode = activeGeminiEntry?.executionMode ?: state.lastExecutionMode
        val copilotMode = when (effectiveExecutionMode) {
            CopilotExecutionMode.LIVE_GEMINI -> "LIVE"
            CopilotExecutionMode.OFFLINE_DETERMINISTIC -> "OFFLINE"
            CopilotExecutionMode.OFFLINE_COMPUTED -> "OFFLINE_COMPUTED"
        }
        val copilotBadgeLabel = activeGeminiEntry?.ai?.source?.badge
        val hasAiDecision = state.intentLog.any { it.ai != null }

        val snapshot = SignOffSpatialSnapshot(
            selectedPartId = state.selectedPartId,
            selectedPartCode = state.selectedPart.code,
            selectedPartLabel = state.selectedPart.shortLabel,
            explodePercent = state.explodePercent,
            clearanceZonesVisible = state.showClearanceZones,
            measurementPinsVisible = state.showMeasurementPins,
            activePins = state.pinsInThisView,
            sectionCutEnabled = state.sectionCutEnabled,
            sectionAxis = state.sectionAxis,
            sectionDepthPercent = state.sectionPercent,
            sectionPlaneMeters = state.sectionPlaneMeters,
            surfaceLocked = state.isSurfaceLocked,
            surfaceMode = state.surfacePlacementMode,
            surfaceId = state.detectedSurface.surfaceId,
            surfaceBadgeLabel = state.surfaceBadgeLabel,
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

        val pending = state.pendingProposal
        val pendingOffset = pending?.actions
            ?.filterIsInstance<SpatialAction.SetSurfaceOffset>()
            ?.lastOrNull()
        val pendingYaw = pending?.actions
            ?.filterIsInstance<SpatialAction.SetTurntableYaw>()
            ?.lastOrNull()?.yawDeg
        // Only export a pending room plan that the UI itself proposes (or a table refusal).
        val proposedPlan = state.proposedRoomPlan
        val pendingIsolate = proposedPlan?.viewMode == RoomPlanViewMode.ISOLATE
        return EngineeringSignOffBrief(
            schemaVersion = if (hasAiDecision) {
                EngineeringSignOffBrief.SCHEMA_VERSION_AI
            } else {
                EngineeringSignOffBrief.SCHEMA_VERSION
            },
            assemblyId = SpatialSpecCatalog.ASSEMBLY_ID,
            assemblyTitle = SpatialSpecCatalog.ASSEMBLY_TITLE,
            exportedAtUtc = utcClockIso(),
            activeRevision = state.designVariant,
            activeLayoutLabel = layout.label,
            activeMarginSummary = activeMarginSummary,
            passingParts = activeSummary.passingParts,
            warningParts = activeSummary.warningParts,
            totalParts = activeSummary.totalParts,
            complianceStatus = complianceStatus,
            signOffReady = activeSummary.warningParts == 0,
            copilotMode = copilotMode,
            copilotExecutionMode = effectiveExecutionMode,
            revisionComparison = comparison,
            spatialState = snapshot,
            roomPlanApplied = state.activeRoomPlan,
            roomPlanPending = proposedPlan,
            pendingCaseId = pending?.caseId,
            pendingStatus = pending?.status?.name,
            pendingTargetOffsetXMeters = pendingOffset?.offsetXMeters
                ?: if (pendingIsolate) 0f else state.effectiveSurfaceOffsetXMeters,
            pendingTargetOffsetZMeters = pendingOffset?.offsetZMeters
                ?: if (pendingIsolate) 0f else state.effectiveSurfaceOffsetZMeters,
            pendingTargetYawDeg = pendingYaw ?: state.turntableYawDeg,
            renderedVisiblePartIds = state.renderedVisiblePartIds,
            effectiveIsolation = state.isolatedPartIds,
            appliedMutations = state.dslCommandLog
                .takeLast(SpatialSpecReducer.MAX_DSL_COMMAND_LOG),
            requestedMutations = state.dslRequestLog
                .takeLast(SpatialSpecReducer.MAX_DSL_COMMAND_LOG),
            eventLog = state.dslEventLog
                .takeLast(SpatialSpecReducer.MAX_DSL_COMMAND_LOG),
            copilotIntentLog = state.intentLog.sortedBy { it.sequence },
            copilotBadgeLabel = copilotBadgeLabel
        )
    }

    private fun appendRoomPlanSummary(
        sb: StringBuilder,
        rp: RoomPlanSummary,
        indent: String,
        identity: RoomPlanIdentity
    ) {
        val inner = "$indent  "
        sb.append("{\n")
        sb.append(inner).append("\"caseId\": ").append(identity.caseId?.let { q(it) } ?: "null").append(",\n")
        sb.append(inner).append("\"status\": ").append(q(identity.status)).append(",\n")
        sb.append(inner).append("\"targetOffsetXMeters\": ").append(fmt(identity.targetOffsetX, 3)).append(",\n")
        sb.append(inner).append("\"targetOffsetZMeters\": ").append(fmt(identity.targetOffsetZ, 3)).append(",\n")
        sb.append(inner).append("\"targetYawDeg\": ").append(fmt(identity.targetYaw, 1)).append(",\n")
        sb.append(inner).append("\"available\": ").append(rp.available).append(",\n")
        sb.append(inner).append("\"tableId\": ").append(rp.tableId?.let { q(it) } ?: "null").append(",\n")
        sb.append(inner).append("\"tableWidthMeters\": ")
            .append(rp.tableWidthMeters?.let { fmt(it, 3) } ?: "null").append(",\n")
        sb.append(inner).append("\"tableDepthMeters\": ")
            .append(rp.tableDepthMeters?.let { fmt(it, 3) } ?: "null").append(",\n")
        sb.append(inner).append("\"contourAvailable\": ").append(rp.contourAvailable).append(",\n")
        sb.append(inner).append("\"requestedScale\": ").append(fmt(rp.requestedScale, 2)).append(",\n")
        sb.append(inner).append("\"plannedScale\": ").append(fmt(rp.plannedScale, 2)).append(",\n")
        sb.append(inner).append("\"requestedExplodePercent\": ")
            .append((rp.requestedExplodeFraction * 100f).roundToInt()).append(",\n")
        sb.append(inner).append("\"plannedExplodePercent\": ")
            .append((rp.plannedExplodeFraction * 100f).roundToInt()).append(",\n")
        sb.append(inner).append("\"maxFittingScale\": ")
            .append(rp.maxFittingScale?.let { fmt(it, 2) } ?: "null").append(",\n")
        sb.append(inner).append("\"maxFittingExplodePercent\": ")
            .append(rp.maxFittingExplodeFraction?.let { (it * 100f).roundToInt().toString() } ?: "null").append(",\n")
        sb.append(inner).append("\"overrunMeters\": ").append(fmt(rp.overrunMeters, 3)).append(",\n")
        sb.append(inner).append("\"overrunCentimeters\": ").append(fmt(rp.overrunMeters * 100f, 1)).append(",\n")
        sb.append(inner).append("\"fits\": ").append(rp.fits).append(",\n")
        sb.append(inner).append("\"refused\": ").append(rp.refused).append(",\n")
        sb.append(inner).append("\"changedScale\": ").append(rp.changedScale).append(",\n")
        sb.append(inner).append("\"changedExplode\": ").append(rp.changedExplode).append(",\n")
        sb.append(inner).append("\"viewMode\": ").append(q(rp.viewMode.name)).append(",\n")
        sb.append(inner).append("\"isolatedParts\": [")
        sb.append(rp.isolatedPartIds.joinToString(", ") { q(it.name) })
        sb.append("],\n")
        sb.append(inner).append("\"explodedOverrunMeters\": ").append(fmt(rp.explodedOverrunMeters, 3)).append(",\n")
        sb.append(inner).append("\"summary\": ").append(q(rp.summaryLine)).append("\n")
        sb.append(indent).append("}")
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
        sb.append("    \"badgeLabel\": ")
            .append(q(brief.copilotBadgeLabel ?: brief.copilotExecutionMode.badgeLabel)).append("\n")
        sb.append("  },\n")

        sb.append("  \"roomPlan\": {\n")
        sb.append("    \"applied\": ")
        val appliedPlan = brief.roomPlanApplied
        if (appliedPlan == null) {
            sb.append("null,\n")
        } else {
            appendRoomPlanSummary(
                sb,
                appliedPlan,
                "    ",
                RoomPlanIdentity(
                    caseId = brief.spatialState.activeGeometryCaseId,
                    status = "APPLIED",
                    targetOffsetX = brief.spatialState.surfaceOffsetXMeters,
                    targetOffsetZ = brief.spatialState.surfaceOffsetZMeters,
                    targetYaw = brief.spatialState.turntableYawDeg
                )
            )
            sb.append(",\n")
        }
        sb.append("    \"pending\": ")
        val pendingPlan = brief.roomPlanPending
        if (pendingPlan == null) {
            sb.append("null\n")
        } else {
            appendRoomPlanSummary(
                sb,
                pendingPlan,
                "    ",
                RoomPlanIdentity(
                    caseId = brief.pendingCaseId,
                    status = brief.pendingStatus ?: "PENDING",
                    targetOffsetX = brief.pendingTargetOffsetXMeters ?: 0f,
                    targetOffsetZ = brief.pendingTargetOffsetZMeters ?: 0f,
                    targetYaw = brief.pendingTargetYawDeg ?: brief.spatialState.turntableYawDeg
                )
            )
            sb.append("\n")
        }
        sb.append("  },\n")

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
        sb.append("    \"renderedVisiblePartIds\": [")
            .append(brief.renderedVisiblePartIds.joinToString(", ") { q(it.name) })
            .append("],\n")
        sb.append("    \"effectiveIsolation\": [")
            .append(brief.effectiveIsolation.joinToString(", ") { q(it.name) })
            .append("],\n")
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
        sb.append("    \"retention\": {\n")
        sb.append("      \"commands\": ").append(brief.commandLogLimit).append(",\n")
        sb.append("      \"copilotIntents\": ").append(brief.copilotIntentLimit).append("\n")
        sb.append("    },\n")
        sb.append("    \"appliedMutations\": [")
        if (brief.appliedMutations.isNotEmpty()) {
            sb.append("\n")
            brief.appliedMutations.forEachIndexed { idx, cmd ->
                sb.append("      ").append(q(cmd))
                if (idx < brief.appliedMutations.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("    ")
        }
        sb.append("],\n")
        sb.append("    \"requests\": [")
        if (brief.requestedMutations.isNotEmpty()) {
            sb.append("\n")
            brief.requestedMutations.forEachIndexed { idx, cmd ->
                sb.append("      ").append(q(cmd))
                if (idx < brief.requestedMutations.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append("    ")
        }
        sb.append("],\n")
        sb.append("    \"events\": [")
        if (brief.eventLog.isNotEmpty()) {
            sb.append("\n")
            brief.eventLog.forEachIndexed { idx, cmd ->
                sb.append("      ").append(q(cmd))
                if (idx < brief.eventLog.lastIndex) sb.append(",")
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
                // Schema 2.0 has always written this word for a proposal.
                sb.append("        \"scenarioId\": ").append(q((entry.scenarioId ?: CopilotScenarioId.FULL_CLEARANCE_AUDIT).name)).append(",\n")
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
                sb.append("        \"statementCount\": ").append(entry.dslStatements.size)
                if (brief.schemaVersion == EngineeringSignOffBrief.SCHEMA_VERSION_AI) {
                    val mode = entry.ai?.source?.wire ?: "OFFLINE"
                    sb.append(",\n")
                    sb.append("        \"mode\": ").append(q(mode)).append(",\n")
                    sb.append("        \"ai\": ")
                    val ai = entry.ai
                    if (ai == null) {
                        sb.append("null")
                    } else {
                        appendAiProvenance(sb, ai)
                    }
                }
                sb.append("\n")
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

    private fun appendAiProvenance(sb: StringBuilder, ai: AiProvenance) {
        val inner = "          "
        sb.append("{\n")
        sb.append(inner).append("\"model_requested\": ").append(q(ai.modelRequested)).append(",\n")
        sb.append(inner).append("\"model_version\": ").append(q(ai.modelVersion)).append(",\n")
        sb.append(inner).append("\"latency_ms\": ").append(ai.latencyMs).append(",\n")
        sb.append(inner).append("\"verdict\": ").append(q(ai.verdict.name)).append(",\n")
        sb.append(inner).append("\"refusals\": [")
        sb.append(ai.refusals.joinToString(", ") { q(it.name) })
        sb.append("],\n")
        sb.append(inner).append("\"design_level\": ").append(ai.designLevel).append(",\n")
        sb.append(inner).append("\"request_id\": ").append(q(ai.requestId)).append(",\n")
        sb.append(inner).append("\"prompt_id\": ").append(q(ai.promptId)).append(",\n")
        sb.append(inner).append("\"captured_at_utc\": ").append(q(ai.capturedAtUtc)).append(",\n")
        sb.append(inner).append("\"moves\": [")
        if (ai.moves.isEmpty()) {
            sb.append("],\n")
        } else {
            sb.append("\n")
            ai.moves.forEachIndexed { index, move ->
                sb.append(inner).append("  {\"part_id\": ").append(q(move.partId.name))
                    .append(", \"dx_mm\": ").append(fmtCompactNumber(move.dxMm))
                    .append(", \"dy_mm\": ").append(fmtCompactNumber(move.dyMm))
                    .append(", \"dz_mm\": ").append(fmtCompactNumber(move.dzMm))
                    .append("}")
                if (index < ai.moves.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append(inner).append("],\n")
        }
        sb.append(inner).append("\"rules\": [")
        if (ai.rules.isEmpty()) {
            sb.append("],\n")
        } else {
            sb.append("\n")
            ai.rules.forEachIndexed { index, rule ->
                val axis = when (rule.axis) {
                    SectionAxis.X_LATERAL -> "X"
                    SectionAxis.Y_AXIAL -> "Y"
                    SectionAxis.Z_FORE_AFT -> "Z"
                }
                sb.append(inner).append("  {\"part_a\": ").append(q(rule.partA.name))
                    .append(", \"part_b\": ").append(q(rule.partB.name))
                    .append(", \"axis\": ").append(q(axis))
                    .append(", \"min_gap_mm\": ").append(fmtCompactNumber(rule.minGapMm))
                    .append("}")
                if (index < ai.rules.lastIndex) sb.append(",")
                sb.append("\n")
            }
            sb.append(inner).append("],\n")
        }
        sb.append(inner).append("\"view\": ").append(q(ai.view.name)).append(",\n")
        sb.append(inner).append("\"view_clamped_by_room\": ").append(ai.viewClampedByRoom).append(",\n")
        sb.append(inner).append("\"assumptions\": [")
        sb.append(ai.assumptions.joinToString(", ") { q(it) })
        sb.append("],\n")
        sb.append(inner).append("\"feasible_claim\": ").append(ai.feasibleClaim).append("\n")
        sb.append("        }")
    }

    private fun fmtCompactNumber(value: Double): String {
        val rounded = kotlin.math.round(value * 1000.0) / 1000.0
        if (rounded == 0.0) return "0"
        val text = String.format(Locale.US, "%.3f", rounded).trimEnd('0').trimEnd('.')
        return if (text == "-0") "0" else text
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

    private fun formatSignedMm(valueMm: Float): String = "${formatSignedValue(valueMm)} mm"

    private fun fmt(value: Float, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", value)

    private fun q(value: String): String = PureKotlinJson.quote(value)

    companion object {
        const val FILE_NAME: String = "signoff_orbital_dock_m4.json"
        const val DEFAULT_RELATIVE_PATH: String = "files/$FILE_NAME"
    }
}


/**
 * Schema migration note: schemaVersion "2.0" splits the room plan into `applied` and
 * `pending`, replaces `dslStatements` with `statementCount`, moves applied commands to
 * `dslLog.appliedMutations` and adds `requests`/`events`. Archived "1.0" documents keep the
 * former `roomPlan` object and `dslLog.commands` layout; [EngineeringSignOffReader] selects the
 * decoder strictly from `schemaVersion` and rejects an unknown version.
 */
data class SignOffDocument(
    val schemaVersion: String,
    val format: String,
    val appliedMutations: List<String>,
    val pendingCaseId: String?,
    val roomPlanStatus: String?,
    val aiEntries: List<SignOffAiEntry>? = null
)

data class SignOffAiMove(
    val partId: String,
    val dxMm: Double,
    val dyMm: Double,
    val dzMm: Double
)

data class SignOffAiRule(
    val partA: String,
    val partB: String,
    val axis: String,
    val minGapMm: Double
)

data class SignOffAi(
    val modelRequested: String,
    val modelVersion: String,
    val latencyMs: Int,
    val verdict: String,
    val refusals: List<String>,
    val designLevel: Int,
    val requestId: String,
    val promptId: String,
    val capturedAtUtc: String,
    val moves: List<SignOffAiMove>,
    val rules: List<SignOffAiRule>,
    val view: String,
    val viewClampedByRoom: Boolean,
    val assumptions: List<String>,
    val feasibleClaim: Boolean
)

data class SignOffAiEntry(
    val sequence: Int?,
    val decision: String?,
    val mode: String,
    val ai: SignOffAi?
)

object EngineeringSignOffReader {
    fun read(json: String): SignOffDocument {
        val root = PureKotlinJson.parse(json).asObjectOrThrow("root")
        val version = root.fields["schemaVersion"]?.let { node ->
            (node as? PureKotlinJson.JsonString)?.value
                ?: throw IllegalArgumentException("schemaVersion must be a string")
        } ?: throw IllegalArgumentException("schemaVersion is required")
        val dslLog = root.fields["dslLog"] as? PureKotlinJson.JsonObject
        return when (version) {
            "1.0" -> {
                val plan = root.fields["roomPlan"] as? PureKotlinJson.JsonObject
                var status: String? = null
                var caseId: String? = null
                if (plan != null) {
                    val mode = (plan.fields["viewMode"] as? PureKotlinJson.JsonString)?.value
                    status = (plan.fields["status"] as? PureKotlinJson.JsonString)?.value
                        ?: (plan.fields["refused"] as? PureKotlinJson.JsonBool)?.let { if (it.value) "REFUSED" else "FITS" }
                        ?: mode
                    caseId = (plan.fields["caseId"] as? PureKotlinJson.JsonString)?.value
                }
                val commands = dslLog?.fields?.get("commands") as? PureKotlinJson.JsonArray
                val legacyMutations = commands?.items?.mapNotNull { (it as? PureKotlinJson.JsonString)?.value }.orEmpty()
                val applied = dslLog?.fields?.get("appliedMutations") as? PureKotlinJson.JsonArray
                val mutations = applied?.items?.mapNotNull { (it as? PureKotlinJson.JsonString)?.value } ?: legacyMutations
                SignOffDocument(
                    schemaVersion = "1.0",
                    format = "legacy-roomPlan",
                    appliedMutations = mutations,
                    pendingCaseId = caseId,
                    roomPlanStatus = status
                )
            }
            "2.0", "2.1" -> {
                val roomPlan = root.fields["roomPlan"] as? PureKotlinJson.JsonObject
                val pending = roomPlan?.fields?.get("pending") as? PureKotlinJson.JsonObject
                val applied = roomPlan?.fields?.get("applied") as? PureKotlinJson.JsonObject
                val pendingCaseId = (pending?.fields?.get("caseId") as? PureKotlinJson.JsonString)?.value
                val pendingStatus = (pending?.fields?.get("status") as? PureKotlinJson.JsonString)?.value
                val appliedStatus = (applied?.fields?.get("status") as? PureKotlinJson.JsonString)?.value
                val mutations = (dslLog?.fields?.get("appliedMutations") as? PureKotlinJson.JsonArray)
                    ?.items?.mapNotNull { (it as? PureKotlinJson.JsonString)?.value }.orEmpty()
                if (dslLog?.fields?.containsKey("dslStatements") == true) {
                    throw IllegalArgumentException("schema $version must not contain legacy dslStatements")
                }
                SignOffDocument(
                    schemaVersion = version,
                    format = "split-roomPlan",
                    appliedMutations = mutations,
                    pendingCaseId = pendingCaseId,
                    roomPlanStatus = pendingStatus ?: appliedStatus,
                    aiEntries = if (version == "2.1") parseAiEntries(dslLog) else null
                )
            }
            else -> throw IllegalArgumentException("unsupported schemaVersion: $version")
        }
    }

    private fun parseAiEntries(dslLog: PureKotlinJson.JsonObject?): List<SignOffAiEntry> {
        val plans = dslLog?.fields?.get("copilotPlans") as? PureKotlinJson.JsonArray
            ?: return emptyList()
        return plans.items.map { node ->
            val obj = node as? PureKotlinJson.JsonObject
                ?: throw IllegalArgumentException("copilotPlans entry must be an object")
            val sequence = (obj.fields["sequence"] as? PureKotlinJson.JsonNumber)?.value?.toInt()
            val decision = (obj.fields["decision"] as? PureKotlinJson.JsonString)?.value
            val mode = obj.requireString("mode")
            val ai = when (val aiNode = obj.fields["ai"]) {
                null, PureKotlinJson.JsonNull -> null
                is PureKotlinJson.JsonObject -> parseAi(aiNode)
                else -> throw IllegalArgumentException("ai must be an object or null")
            }
            SignOffAiEntry(
                sequence = sequence,
                decision = decision,
                mode = mode,
                ai = ai
            )
        }
    }

    private fun parseAi(obj: PureKotlinJson.JsonObject): SignOffAi {
        fun number(key: String): Double =
            (obj.fields[key] as? PureKotlinJson.JsonNumber)?.value
                ?: throw IllegalArgumentException("Missing/invalid number '$key'")

        fun bool(key: String): Boolean =
            (obj.fields[key] as? PureKotlinJson.JsonBool)?.value
                ?: throw IllegalArgumentException("Missing/invalid boolean '$key'")

        fun strings(key: String): List<String> =
            (obj.fields[key] as? PureKotlinJson.JsonArray)?.items?.map { item ->
                (item as? PureKotlinJson.JsonString)?.value
                    ?: throw IllegalArgumentException("Invalid string in '$key'")
            } ?: throw IllegalArgumentException("Missing/invalid array '$key'")

        val moves = (obj.fields["moves"] as? PureKotlinJson.JsonArray)?.items?.map { item ->
            val move = item as? PureKotlinJson.JsonObject
                ?: throw IllegalArgumentException("ai move must be an object")
            SignOffAiMove(
                partId = move.requireString("part_id"),
                dxMm = (move.fields["dx_mm"] as? PureKotlinJson.JsonNumber)?.value
                    ?: throw IllegalArgumentException("Missing/invalid move dx_mm"),
                dyMm = (move.fields["dy_mm"] as? PureKotlinJson.JsonNumber)?.value
                    ?: throw IllegalArgumentException("Missing/invalid move dy_mm"),
                dzMm = (move.fields["dz_mm"] as? PureKotlinJson.JsonNumber)?.value
                    ?: throw IllegalArgumentException("Missing/invalid move dz_mm")
            )
        } ?: throw IllegalArgumentException("Missing/invalid array 'moves'")

        val rules = (obj.fields["rules"] as? PureKotlinJson.JsonArray)?.items?.map { item ->
            val rule = item as? PureKotlinJson.JsonObject
                ?: throw IllegalArgumentException("ai rule must be an object")
            SignOffAiRule(
                partA = rule.requireString("part_a"),
                partB = rule.requireString("part_b"),
                axis = rule.requireString("axis"),
                minGapMm = (rule.fields["min_gap_mm"] as? PureKotlinJson.JsonNumber)?.value
                    ?: throw IllegalArgumentException("Missing/invalid rule min_gap_mm")
            )
        } ?: throw IllegalArgumentException("Missing/invalid array 'rules'")

        return SignOffAi(
            modelRequested = obj.requireString("model_requested"),
            modelVersion = obj.requireString("model_version"),
            latencyMs = number("latency_ms").toInt(),
            verdict = obj.requireString("verdict"),
            refusals = strings("refusals"),
            designLevel = number("design_level").toInt(),
            requestId = obj.requireString("request_id"),
            promptId = obj.requireString("prompt_id"),
            capturedAtUtc = obj.requireString("captured_at_utc"),
            moves = moves,
            rules = rules,
            view = obj.requireString("view"),
            viewClampedByRoom = bool("view_clamped_by_room"),
            assumptions = strings("assumptions"),
            feasibleClaim = bool("feasible_claim")
        )
    }
}
