package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.audio.SpatialAudioCue
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneRuntimeCapabilities
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SpatialDragMode
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfaceProbeConfig
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

data class SpatialSpecState(
    val selectedPartId: PartId = DEFAULT_SELECTED_PART,
    val designVariant: DesignVariant = DesignVariant.REV_A_BASELINE,
    val explodeFactor: Float = 0.0f,
    val showClearanceZones: Boolean = false,
    val showMeasurementPins: Boolean = false,
    val sectionCutEnabled: Boolean = false,
    val sectionAxis: SectionAxis = SectionAxis.X_LATERAL,
    val sectionDepth: Float = DEFAULT_SECTION_DEPTH,
    val turntableYawDeg: Float = DEFAULT_TURNTABLE_YAW_DEG,
    val turntablePitchDeg: Float = DEFAULT_TURNTABLE_PITCH_DEG,
    val assemblyScale: Float = DEFAULT_ASSEMBLY_SCALE,
    val hoveredPartId: PartId? = null,
    val lastInputModality: SpatialInputModality = SpatialInputModality.PANEL_UI,
    val detectedSurface: DetectedHorizontalSurface = SceneSurfaceCatalog.defaultEmulatorTabletop,
    val surfacePlacementMode: SurfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
    val surfaceProbeConfig: SurfaceProbeConfig = SurfaceProbeConfig.BOTH,
    val surfacePermissionState: SurfacePermissionState = SurfacePermissionState.NOT_REQUESTED,
    val surfaceCapabilities: SceneRuntimeCapabilities? = null,
    val surfaceFallbackReason: String? = null,
    val surfaceScanNonce: Int = 0,
    val surfaceDiscoveryState: SurfaceDiscoveryState = SurfaceDiscoveryState.NO_DATA,
    val surfaceCandidates: List<DetectedHorizontalSurface> = emptyList(),
    val surfaceFarTable: DetectedHorizontalSurface? = null,
    val surfaceViewerX: Float = 0.0f,
    val surfaceViewerZ: Float = 0.0f,
    val surfaceViewerPoseAvailable: Boolean = false,
    val selectedSurfaceCandidateId: String? = null,
    val hoveredSurfaceCandidateId: String? = null,
    val surfaceRejectedTableDistanceMeters: Float? = null,
    val surfaceOffsetXMeters: Float = 0.0f,
    val surfaceOffsetZMeters: Float = 0.0f,
    val surfaceSnappedToCenter: Boolean = true,
    val inspectorDetailsExpanded: Boolean = false,
    val tableFitRefusalMessage: String? = null,
    val spatialDragMode: SpatialDragMode = SpatialDragMode.ORBIT_3D,
    val isAudioMuted: Boolean = false,
    val isAmbientAudioEnabled: Boolean = true,
    val showOnboarding: Boolean = true,
    val lastExecutionMode: CopilotExecutionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
    val usdzLoadedParts: Set<PartId> = emptySet(),
    val revision: Int = 0,
    val copilotHeadline: String = DEFAULT_HEADLINE,
    val copilotAdvisory: String = DEFAULT_ADVISORY,
    val recentActions: List<String> = listOf("Stage initialized · ORBITAL-DOCK-M4 docked (0% explode)"),
    val intentLog: List<CopilotIntentLogEntry> = emptyList(),
    val dslCommandLog: List<String> = emptyList(),
    val lastSignOffBrief: EngineeringSignOffBrief? = null,
    val showSignOffCard: Boolean = false,
    val pendingProposal: DiagnosisProposal? = null,
    val activeGeometryCaseId: String? = null,
    val activeGeometryCase: GeometryCaseSpec? = null,
    val caseOverrides: Map<String, Float> = emptyMap(),
    val lastComputedDiagnosis: ComputedDiagnosis? = null,
    val lastAppliedRoomPlan: RoomPlanSummary? = null,
    val manualAvionicsOffsetXMeters: Float = 0.0f,
    val manualAvionicsOffsetYMeters: Float = 0.0f
) {
    val activeParts: List<AssemblyPartSpec>
        get() = SpatialSpecCatalog.partsForVariant(designVariant)

    /** Pending card plan wins while a proposal is open, otherwise the last confirmed room plan. */
    val displayedRoomPlan: RoomPlanSummary?
        get() = pendingProposal?.roomPlan ?: lastAppliedRoomPlan

    val meshStatusBadge: String
        get() = UsdzAssetCatalog.formatMeshBadge(usdzLoadedParts.size, PartId.entries.size)

    val selectedPart: AssemblyPartSpec
        get() = partSpecFor(selectedPartId)

    val focusedPartId: PartId
        get() = hoveredPartId ?: selectedPartId

    val focusedPart: AssemblyPartSpec
        get() = partSpecFor(focusedPartId)

    val isSurfaceLocked: Boolean
        get() = surfacePlacementMode != SurfacePlacementMode.FLOATING_STAGE

    val isNativeSurfaceDetected: Boolean
        get() = detectedSurface.isDetected

    val surfaceBadgeLabel: String
        get() = if (detectedSurface.isDetected && !isSurfaceLocked) {
            "SURFACE · TABLE READY — NOT SEATED"
        } else if (detectedSurface.isDetected) {
            detectedSurface.badgeLabel
        } else {
            when (surfaceDiscoveryState) {
                SurfaceDiscoveryState.TABLE_READY -> "SURFACE · TABLE READY (NOT SNAPPED)"
                SurfaceDiscoveryState.TABLE_TOO_FAR ->
                    "SURFACE · TABLE TOO FAR (${String.format(Locale.US, "%.1f", surfaceRejectedTableDistanceMeters ?: 0f)} m > 2.5 m) · REFERENCE ONLY"
                SurfaceDiscoveryState.FLOOR_ONLY -> "SURFACE · FLOOR ONLY (NOT A TABLE) · REFERENCE ONLY"
                SurfaceDiscoveryState.OTHER_LABELS -> "SURFACE · NO TABLE LABEL · REFERENCE ONLY"
                SurfaceDiscoveryState.PERMISSION_REQUIRED -> "SURFACE · SCENE PERMISSION REQUIRED · REFERENCE ONLY"
                SurfaceDiscoveryState.UNSUPPORTED -> "SURFACE · UNSUPPORTED PLATFORM · REFERENCE ONLY"
                SurfaceDiscoveryState.ERROR -> "SURFACE · PROBE ERROR · REFERENCE ONLY"
                SurfaceDiscoveryState.TABLE_LOST -> "SURFACE · TABLE LOST · RESCAN"
                SurfaceDiscoveryState.NO_DATA -> "SURFACE · REFERENCE ONLY (NOT DETECTED)"
            }
        }

    val surfaceProvenance: String
        get() = when {
            !detectedSurface.isDetected -> "REFERENCE_FALLBACK"
            surfaceCapabilities?.isSpatialEmulator == true -> "EMULATOR_SIMULATED"
            surfaceCapabilities != null -> "PHYSICAL_DEVICE"
            else -> "UNKNOWN"
        }

    val surfaceSimulatedNotice: String?
        get() = if (detectedSurface.isDetected && surfaceCapabilities?.isSpatialEmulator == true) {
            "Simulated emulator scene anchor (not physical depth sensing)"
        } else {
            null
        }

    val surfaceGuidanceDistanceMeters: Float?
        get() = surfaceFarTable?.distanceFromViewerMeters(surfaceViewerX, surfaceViewerZ)

    val surfaceGuidanceAzimuthDeg: Float?
        get() = surfaceFarTable?.let { far ->
            val dx = far.centerXMeters - surfaceViewerX
            val dz = far.centerZMeters - surfaceViewerZ
            if (hypot(dx.toDouble(), dz.toDouble()) < 0.0001) {
                0f
            } else {
                Math.toDegrees(atan2(dx.toDouble(), (-dz).toDouble())).toFloat()
            }
        }

    val surfaceGuidanceDirectionLabel: String?
        get() = surfaceGuidanceAzimuthDeg?.let { deg ->
            val absDeg = kotlin.math.abs(deg)
            when {
                absDeg <= 15f -> "ahead"
                absDeg <= 50f -> if (deg > 0f) "ahead-right" else "ahead-left"
                absDeg <= 130f -> if (deg > 0f) "right" else "left"
                else -> if (deg > 0f) "behind-right" else "behind-left"
            }
        }

    val surfaceGuidanceStepCloserMeters: Float?
        get() = surfaceGuidanceDistanceMeters?.let { distance ->
            (distance - (SceneSurfaceCatalog.MAX_TABLE_DISTANCE_M - 0.15f)).coerceAtLeast(0f)
        }

    val surfaceNoTableInRoom: Boolean
        get() = surfaceCapabilities != null && !isNativeSurfaceDetected &&
            surfaceFarTable == null && when (surfaceDiscoveryState) {
            SurfaceDiscoveryState.NO_DATA, SurfaceDiscoveryState.FLOOR_ONLY -> true
            SurfaceDiscoveryState.OTHER_LABELS -> (surfaceCapabilities?.tableAnchorsDetected ?: 0) == 0
            else -> false
        }

    val surfaceGuidanceText: String?
        get() {
            val distance = surfaceGuidanceDistanceMeters
            val direction = surfaceGuidanceDirectionLabel
            val azimuth = surfaceGuidanceAzimuthDeg
            val step = surfaceGuidanceStepCloserMeters
            if (surfaceDiscoveryState == SurfaceDiscoveryState.TABLE_TOO_FAR &&
                surfaceFarTable != null && distance != null && direction != null &&
                azimuth != null && step != null
            ) {
                return String.format(
                    Locale.US,
                    "Table %.1f m away · %s (%.0f°) · move %.1f m closer",
                    distance,
                    direction,
                    kotlin.math.abs(azimuth),
                    step
                )
            }
            if (surfaceNoTableInRoom) {
                return "No table found in this room — try the living room (livingroom_day)."
            }
            return null
        }

    val formattedScale: String
        get() = String.format(Locale.US, "%.2fx", assemblyScale.coerceIn(
            SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE,
            SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE
        ))

    val effectivePivotMeters: Vec3
        get() = if (surfacePlacementMode == SurfacePlacementMode.FLOATING_STAGE) {
            Vec3(
                SceneSurfaceCatalog.FLOATING_PIVOT_X,
                SceneSurfaceCatalog.FLOATING_PIVOT_Y,
                SceneSurfaceCatalog.FLOATING_PIVOT_Z
            )
        } else {
            val clampedScale = SceneSurfaceCatalog.clampScale(assemblyScale)
            Vec3(
                detectedSurface.centerXMeters + surfaceOffsetXMeters,
                detectedSurface.elevationYMeters + SceneSurfaceCatalog.BASE_COLLAR_BOTTOM_CLEARANCE_M * clampedScale,
                detectedSurface.centerZMeters + surfaceOffsetZMeters
            )
        }

    val liveClearances: LiveClearancePair
        get() = LiveClearanceEvaluator.evaluate(this)

    val tableFit: TableFitResult?
        get() = TableFitPlanner.evaluate(this)

    val isExploded: Boolean
        get() = explodeFactor >= 0.5f

    val explodePercent: Int
        get() = (explodeFactor.coerceIn(0f, 1f) * 100f).roundToInt()

    val sectionPercent: Int
        get() = (sectionDepth.coerceIn(0f, 1f) * 100f).roundToInt()

    val sectionPlaneMeters: Float
        get() = SECTION_MIN_METERS + (SECTION_MAX_METERS - SECTION_MIN_METERS) * sectionDepth.coerceIn(0f, 1f)

    val auditSummary: ClearanceAuditSummary
        get() {
            val liveParts = activeParts.map { partSpecFor(it.id) }
            val passing = liveParts.count { it.worstStatus == ConstraintStatus.PASS }
            val warning = liveParts.count { it.worstStatus == ConstraintStatus.WARNING }
            val tightest = liveParts.minByOrNull { it.primaryClearance.marginMm }
                ?: SpatialSpecCatalog.requirePart(PartId.AVIONICS_BAY, designVariant)
            val totalMass = liveParts.fold(0f) { acc, part -> acc + part.massKg }
            return ClearanceAuditSummary(
                variant = designVariant,
                totalParts = liveParts.size,
                passingParts = passing,
                warningParts = warning,
                totalMassKg = totalMass,
                tightestPartId = tightest.id,
                tightestPartCode = tightest.code,
                tightestMarginMm = tightest.primaryClearance.marginMm
            )
        }

    val measurementPins: List<MeasurementPinSpec>
        get() = listOf(
            buildMeasurementPin(
                pinId = "PIN-AVN-01",
                partId = PartId.AVIONICS_BAY,
                constraintId = "CLR-AVN-01",
                anchorLocalOffset = Vec3(0.068f, -0.01f, 0.048f),
                calloutLocalOffset = Vec3(-0.02f, -0.185f, 0.11f)
            ),
            buildMeasurementPin(
                pinId = "PIN-OPT-01",
                partId = PartId.LIDAR_DOME,
                constraintId = "CLR-OPT-01",
                anchorLocalOffset = Vec3(-0.046f, -0.02f, 0.046f),
                calloutLocalOffset = Vec3(0.175f, 0.095f, 0.08f)
            )
        )

    val maskedPartCount: Int
        get() = PartId.entries.count { sectionSliceFor(it).state == SectionPartState.MASKED }

    val slicedPartCount: Int
        get() = PartId.entries.count { sectionSliceFor(it).state == SectionPartState.SLICED }

    fun partSpecFor(partId: PartId): AssemblyPartSpec {
        val base = SpatialSpecCatalog.requirePart(partId, designVariant)
        val live = liveClearances
        val updated = base.constraints.map { constraint ->
            when {
                partId == PartId.AVIONICS_BAY && constraint.id == "CLR-AVN-01" ->
                    constraint.copy(
                        requiredMm = live.avnCore.requiredMm,
                        measuredMm = live.avnCore.measuredGapMm,
                        note = String.format(
                            Locale.US,
                            "Live signed AABB gap %.1f mm vs %.0f mm required (margin %+.1f mm) — %s.",
                            live.avnCore.measuredGapMm,
                            live.avnCore.requiredMm,
                            live.avnCore.marginMm,
                            live.avnCore.status.name
                        )
                    )
                partId == PartId.LIDAR_DOME && constraint.id == "CLR-OPT-01" ->
                    constraint.copy(
                        requiredMm = live.optAvn.requiredMm,
                        measuredMm = live.optAvn.measuredGapMm,
                        note = String.format(
                            Locale.US,
                            "Live signed AABB gap %.1f mm vs %.0f mm required (margin %+.1f mm) — %s.",
                            live.optAvn.measuredGapMm,
                            live.optAvn.requiredMm,
                            live.optAvn.marginMm,
                            live.optAvn.status.name
                        )
                    )
                else -> constraint
            }
        }
        return base.copy(constraints = updated)
    }

    fun worldOffsetFor(partId: PartId): Vec3 {
        val spec = SpatialSpecCatalog.requirePart(partId, designVariant)
        val caseCenter = activeGeometryCase?.parts
            ?.firstOrNull { it.partId == partId }
            ?.centerMeters
        val baseOffset = if (caseCenter != null) {
            caseCenter + (spec.explosionVector * explodeFactor.coerceIn(0f, 1f))
        } else {
            spec.positionAt(explodeFactor)
        }
        return if (partId == PartId.AVIONICS_BAY) {
            baseOffset + Vec3(manualAvionicsOffsetXMeters, manualAvionicsOffsetYMeters, 0f)
        } else {
            baseOffset
        }
    }

    fun sectionSliceFor(partId: PartId): SectionSliceResult {
        if (!sectionCutEnabled) {
            return SectionSliceResult(
                state = SectionPartState.FULL,
                visible = true,
                scaleFraction = 1.0f,
                localAxisShiftMeters = 0.0f
            )
        }
        val spec = partSpecFor(partId)
        val pos = worldOffsetFor(partId)
        val halfExtents = spec.halfExtentsMeters()
        val (coord, halfSpan) = when (sectionAxis) {
            SectionAxis.X_LATERAL -> pos.x to halfExtents.x
            SectionAxis.Y_AXIAL -> pos.y to halfExtents.y
            SectionAxis.Z_FORE_AFT -> pos.z to halfExtents.z
        }
        val plane = sectionPlaneMeters
        val minCoord = coord - halfSpan
        val maxCoord = coord + halfSpan

        return when {
            plane <= minCoord + 0.005f -> SectionSliceResult(
                state = SectionPartState.MASKED,
                visible = false,
                scaleFraction = 0.0f,
                localAxisShiftMeters = 0.0f
            )

            plane >= maxCoord - 0.005f -> SectionSliceResult(
                state = SectionPartState.FULL,
                visible = true,
                scaleFraction = 1.0f,
                localAxisShiftMeters = 0.0f
            )

            else -> {
                val fullSpan = (2.0f * halfSpan).coerceAtLeast(0.01f)
                val keptSpan = plane - minCoord
                val fraction = (keptSpan / fullSpan).coerceIn(0.18f, 1.0f)
                val keptCenter = minCoord + (fullSpan * fraction) * 0.5f
                SectionSliceResult(
                    state = SectionPartState.SLICED,
                    visible = true,
                    scaleFraction = fraction,
                    localAxisShiftMeters = keptCenter - coord
                )
            }
        }
    }

    fun shouldShowClearanceFor(partId: PartId): Boolean =
        showClearanceZones && sectionSliceFor(partId).visible

    fun shouldShowPin(pin: MeasurementPinSpec): Boolean =
        showMeasurementPins && sectionSliceFor(pin.partId).visible

    fun formatSectionSummary(): String {
        val axisLetter = when (sectionAxis) {
            SectionAxis.X_LATERAL -> "X"
            SectionAxis.Y_AXIAL -> "Y"
            SectionAxis.Z_FORE_AFT -> "Z"
        }
        return String.format(
            Locale.US,
            "%s = %+.2f m · %d sliced / %d masked",
            axisLetter,
            sectionPlaneMeters,
            slicedPartCount,
            maskedPartCount
        )
    }

    fun formatSurfaceOffsetSummary(): String =
        if (!isSurfaceLocked) {
            "Floating Stage (${effectivePivotMeters.formatMeters()})"
        } else if (surfaceSnappedToCenter) {
            "Datum Locked (0.00, 0.00) m · y=${String.format(Locale.US, "%+.2f", detectedSurface.elevationYMeters)} m"
        } else {
            String.format(
                Locale.US,
                "Offset (%+.2f, %+.2f) m · y=%+.2f m",
                surfaceOffsetXMeters,
                surfaceOffsetZMeters,
                detectedSurface.elevationYMeters
            )
        }

    private fun buildMeasurementPin(
        pinId: String,
        partId: PartId,
        constraintId: String,
        anchorLocalOffset: Vec3,
        calloutLocalOffset: Vec3
    ): MeasurementPinSpec {
        val part = partSpecFor(partId)
        val constraint = part.constraints.firstOrNull { it.id == constraintId }
            ?: part.primaryClearance
        val partOrigin = worldOffsetFor(partId)
        return MeasurementPinSpec(
            id = pinId,
            partId = partId,
            constraintId = constraint.id,
            partCode = part.code,
            partShortLabel = part.shortLabel,
            constraintLabel = constraint.label,
            requiredMm = constraint.requiredMm,
            measuredMm = constraint.measuredMm,
            marginMm = constraint.marginMm,
            formattedMargin = constraint.formattedMargin(),
            status = constraint.status,
            anchorLocalOffset = anchorLocalOffset,
            calloutLocalOffset = calloutLocalOffset,
            worldAnchorOffset = partOrigin + anchorLocalOffset,
            worldCalloutOffset = partOrigin + calloutLocalOffset
        )
    }

    companion object {
        val DEFAULT_SELECTED_PART: PartId = PartId.AVIONICS_BAY
        const val DEFAULT_TURNTABLE_YAW_DEG: Float = -18.0f
        const val DEFAULT_TURNTABLE_PITCH_DEG: Float = SceneSurfaceCatalog.DEFAULT_TURNTABLE_PITCH_DEG
        const val DEFAULT_ASSEMBLY_SCALE: Float = SceneSurfaceCatalog.DEFAULT_ASSEMBLY_SCALE
        const val DEFAULT_SECTION_DEPTH: Float = 0.50f
        const val SECTION_MIN_METERS: Float = -0.24f
        const val SECTION_MAX_METERS: Float = 0.24f
        private const val DEFAULT_HEADLINE: String =
            "Offline Spatial Spec Check Ready · 5 Modules Indexed"
        private const val DEFAULT_ADVISORY: String =
            "2 clearance advisories flagged: M4-AVN-210 (-10.5 mm harness bend) & M4-OPT-402 (-20.0 mm FOV baffle)."
    }
}

object SpatialSpecReducer {
    private const val MAX_HISTORY = 4
    private const val MAX_INTENT_LOG = 6
    private const val MAX_DSL_COMMAND_LOG = 128

    fun reduce(state: SpatialSpecState, action: SpatialAction): SpatialSpecState {
        val next = guardTableFitOverflow(state, action, reduceCore(state, action))
        return when (action) {
            is SpatialAction.UpdateHoverFocus,
            is SpatialAction.SyncMeshLoadStatus,
            is SpatialAction.SyncDetectedSurface,
            is SpatialAction.ExecuteCopilotPlan,
            is SpatialAction.ProposeCopilotPlan,
            SpatialAction.ConfirmCopilotProposal,
            SpatialAction.DismissCopilotProposal,
            is SpatialAction.SetGeometryCaseOverrides,
            is SpatialAction.ReportUnrecognizedPrompt,
            is SpatialAction.UpdateSurfaceCandidateHover,
            SpatialAction.ToggleInspectorDetails,
            is SpatialAction.UpdateViewerPose,
            is SpatialAction.RequestSignOffExport,
            is SpatialAction.CompleteSignOffExport,
            SpatialAction.ResetWorkspace -> next

            else -> next.copy(
                dslCommandLog = appendDslLog(state.dslCommandLog, action.toDslString())
            )
        }
    }

    private fun guardTableFitOverflow(
        previous: SpatialSpecState,
        action: SpatialAction,
        next: SpatialSpecState
    ): SpatialSpecState {
        if (next === previous) return next
        val changesFootprint = action is SpatialAction.SetAssemblyScale ||
            action is SpatialAction.ScaleAssemblyBy ||
            action is SpatialAction.SetExplodeFactor ||
            action == SpatialAction.ToggleExplodedView ||
            action is SpatialAction.ManuallyMoveAvionics ||
            action is SpatialAction.TranslateOnSurface ||
            action is SpatialAction.SetSurfaceOffset
        if (!changesFootprint) return next
        if (previous.surfacePlacementMode != SurfacePlacementMode.DEVICE_SPATIAL_SURFACE ||
            !previous.detectedSurface.isDetected
        ) {
            return next.copy(tableFitRefusalMessage = null)
        }
        if (TableFitPlanner.fitsAt(next)) return next.copy(tableFitRefusalMessage = null)
        val fit = TableFitPlanner.evaluate(next) ?: return next
        return previous.copy(
            copilotHeadline = "Table Fit Overrun — Refused",
            copilotAdvisory = fit.recommendation,
            tableFitRefusalMessage = fit.recommendation,
            recentActions = prependLog(
                previous.recentActions,
                "Table fit: change refused (overflows detected TABLE)"
            )
        )
    }

    private fun reduceCore(state: SpatialSpecState, action: SpatialAction): SpatialSpecState {
        return when (action) {
            is SpatialAction.SelectPart -> {
                val part = state.partSpecFor(action.partId)
                val primary = part.primaryClearance
                val statusTag = if (part.worstStatus == ConstraintStatus.WARNING) "ADVISORY" else "NOMINAL"
                state.copy(
                    selectedPartId = action.partId,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Selected ${part.code} · ${part.shortLabel} [$statusTag]",
                    copilotAdvisory = "${primary.label}: ${primary.measuredMm} mm vs >= ${primary.requiredMm} mm (${primary.formattedMargin()}). ${primary.note}",
                    recentActions = prependLog(
                        state.recentActions,
                        "Inspect ${part.code} (${part.shortLabel}) -> $statusTag"
                    )
                )
            }

            SpatialAction.ToggleExplodedView -> {
                val nextFactor = if (state.explodeFactor >= 0.5f) 0.0f else 1.0f
                applyExplodeFactor(state, nextFactor, sourceLabel = "Copilot")
            }

            is SpatialAction.SetExplodeFactor -> {
                val clamped = action.factor.coerceIn(0.0f, 1.0f)
                val pct = (clamped * 100f).roundToInt()
                state.copy(
                    explodeFactor = clamped,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Assembly Separation Set to $pct%",
                    copilotAdvisory = if (clamped > 0.05f) {
                        "Interpolating service vectors ($pct% stroke) around Core Manifold datum."
                    } else {
                        "Near-docked configuration ($pct% stroke)."
                    },
                    recentActions = prependLog(state.recentActions, "Slider: Explode $pct%")
                )
            }

            SpatialAction.ToggleClearanceZones -> {
                applyClearanceZones(state, !state.showClearanceZones)
            }

            is SpatialAction.SetClearanceZones -> {
                applyClearanceZones(state, action.visible)
            }

            SpatialAction.ToggleMeasurementPins -> {
                applyMeasurementPins(state, !state.showMeasurementPins)
            }

            is SpatialAction.SetMeasurementPins -> {
                applyMeasurementPins(state, action.visible)
            }

            SpatialAction.ToggleSectionCut -> {
                applySectionCut(
                    state = state,
                    enabled = !state.sectionCutEnabled,
                    axis = state.sectionAxis,
                    depth = state.sectionDepth
                )
            }

            is SpatialAction.SetSectionCut -> {
                applySectionCut(
                    state = state,
                    enabled = action.enabled,
                    axis = action.axis ?: state.sectionAxis,
                    depth = (action.depth ?: state.sectionDepth).coerceIn(0.0f, 1.0f)
                )
            }

            is SpatialAction.SetSectionAxis -> {
                applySectionCut(
                    state = state,
                    enabled = state.sectionCutEnabled,
                    axis = action.axis,
                    depth = state.sectionDepth
                )
            }

            is SpatialAction.SetSectionDepth -> {
                applySectionCut(
                    state = state,
                    enabled = state.sectionCutEnabled,
                    axis = state.sectionAxis,
                    depth = action.depth.coerceIn(0.0f, 1.0f)
                )
            }

            SpatialAction.ToggleDesignVariant -> {
                val nextVariant = if (state.designVariant == DesignVariant.REV_A_BASELINE) {
                    DesignVariant.REV_B_MITIGATED
                } else {
                    DesignVariant.REV_A_BASELINE
                }
                applyDesignVariant(state, nextVariant)
            }

            is SpatialAction.SetDesignVariant -> {
                applyDesignVariant(state, action.variant)
            }

            SpatialAction.FocusTightestClearance -> {
                val summary = state.auditSummary
                val criticalPart = state.partSpecFor(summary.tightestPartId)
                val primary = criticalPart.primaryClearance
                state.copy(
                    selectedPartId = criticalPart.id,
                    showClearanceZones = true,
                    showMeasurementPins = true,
                    explodeFactor = if (state.explodeFactor < 0.45f) 0.55f else state.explodeFactor,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Focused Tightest Constraint · ${criticalPart.code} (${primary.formattedMargin()})",
                    copilotAdvisory = "${primary.label}: ${primary.note} Partial 55% separation & 3D pins enabled.",
                    recentActions = prependLog(
                        state.recentActions,
                        "Copilot: Focus ${criticalPart.code} (${primary.formattedMargin()})"
                    )
                )
            }

            is SpatialAction.RotateTurntable -> {
                val normalized = normalizeDegrees(state.turntableYawDeg + action.deltaYawDeg)
                state.copy(
                    turntableYawDeg = normalized,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Turntable Yaw ${normalized.roundToInt()} deg",
                    recentActions = prependLog(
                        state.recentActions,
                        "Turntable rotated to ${normalized.roundToInt()} deg"
                    )
                )
            }

            is SpatialAction.SetTurntableYaw -> {
                val normalized = normalizeDegrees(action.yawDeg)
                state.copy(
                    turntableYawDeg = normalized,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Turntable Yaw ${normalized.roundToInt()} deg",
                    recentActions = prependLog(
                        state.recentActions,
                        "Turntable set to ${normalized.roundToInt()} deg"
                    )
                )
            }

            is SpatialAction.UpdateHoverFocus -> {
                if (state.hoveredPartId == action.partId && state.lastInputModality == action.modality) {
                    state
                } else {
                    state.copy(
                        hoveredPartId = action.partId,
                        lastInputModality = action.modality
                    )
                }
            }

            is SpatialAction.ManipulateOrbit -> {
                val nextYaw = normalizeDegrees(state.turntableYawDeg + action.deltaYawDeg)
                val nextPitch = SceneSurfaceCatalog.clampPitch(state.turntablePitchDeg + action.deltaPitchDeg)
                state.copy(
                    turntableYawDeg = nextYaw,
                    turntablePitchDeg = nextPitch,
                    lastInputModality = action.modality,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "3D Orbit · Yaw ${nextYaw.roundToInt()}° / Pitch ${nextPitch.roundToInt()}°",
                    copilotAdvisory = "Direct spatial drag (${action.modality.badgeLabel}) oriented ${SpatialSpecCatalog.ASSEMBLY_ID}.",
                    recentActions = prependLog(
                        state.recentActions,
                        "Drag Orbit: yaw=${nextYaw.roundToInt()}° pitch=${nextPitch.roundToInt()}°"
                    )
                )
            }

            is SpatialAction.SetTurntablePitch -> {
                val clampedPitch = SceneSurfaceCatalog.clampPitch(action.pitchDeg)
                state.copy(
                    turntablePitchDeg = clampedPitch,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Assembly Pitch ${clampedPitch.roundToInt()} deg",
                    recentActions = prependLog(
                        state.recentActions,
                        "Pitch set to ${clampedPitch.roundToInt()} deg"
                    )
                )
            }

            is SpatialAction.ScaleAssemblyBy -> {
                val safeMult = if (action.multiplier.isFinite() && action.multiplier > 0f) {
                    action.multiplier
                } else {
                    1.0f
                }
                val nextScale = SceneSurfaceCatalog.clampScale(state.assemblyScale * safeMult)
                val formatted = String.format(Locale.US, "%.2fx", nextScale)
                state.copy(
                    assemblyScale = nextScale,
                    lastInputModality = action.modality,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Spatial Pinch Scale · $formatted",
                    copilotAdvisory = "Inspection magnification clamped within [0.65x..1.65x] via ${action.modality.badgeLabel}.",
                    recentActions = prependLog(state.recentActions, "Pinch Scale -> $formatted")
                )
            }

            is SpatialAction.SetAssemblyScale -> {
                val nextScale = SceneSurfaceCatalog.clampScale(action.scale)
                val formatted = String.format(Locale.US, "%.2fx", nextScale)
                state.copy(
                    assemblyScale = nextScale,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Inspection Scale Set to $formatted",
                    copilotAdvisory = "Volumetric assembly scaled to $formatted for close-up clearance verification.",
                    recentActions = prependLog(state.recentActions, "Scale -> $formatted")
                )
            }

            is SpatialAction.SyncDetectedSurface -> {
                val safeSurface = if (!action.surface.isDetected &&
                    action.surface.mode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE
                ) {
                    action.surface.copy(
                        mode = SurfacePlacementMode.REFERENCE_FALLBACK,
                        source = SurfaceSource.REFERENCE_FALLBACK
                    )
                } else {
                    action.surface
                }
                val updatedMode = if (state.surfacePlacementMode == SurfacePlacementMode.FLOATING_STAGE) {
                    SurfacePlacementMode.FLOATING_STAGE
                } else {
                    safeSurface.mode
                }
                state.copy(
                    detectedSurface = safeSurface,
                    surfacePlacementMode = updatedMode
                )
            }

            is SpatialAction.SyncSurfaceProbeOutcome -> {
                val safeSurface = if (!action.surface.isDetected &&
                    action.surface.mode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE
                ) {
                    action.surface.copy(
                        mode = SurfacePlacementMode.REFERENCE_FALLBACK,
                        source = SurfaceSource.REFERENCE_FALLBACK
                    )
                } else {
                    action.surface
                }
                val updatedMode = if (state.surfacePlacementMode == SurfacePlacementMode.FLOATING_STAGE) {
                    SurfacePlacementMode.FLOATING_STAGE
                } else {
                    safeSurface.mode
                }
                val permissionState = when {
                    action.capabilities.hasSpatialDataPermission -> SurfacePermissionState.GRANTED
                    state.surfacePermissionState == SurfacePermissionState.DENIED -> SurfacePermissionState.DENIED
                    else -> SurfacePermissionState.NOT_REQUESTED
                }
                state.copy(
                    detectedSurface = safeSurface,
                    surfacePlacementMode = updatedMode,
                    surfacePermissionState = permissionState,
                    surfaceCapabilities = action.capabilities,
                    surfaceFallbackReason = action.fallbackReason,
                    surfaceDiscoveryState = if (safeSurface.isDetected) {
                        SurfaceDiscoveryState.TABLE_READY
                    } else {
                        action.discoveryState
                    },
                    surfaceCandidates = action.tableCandidates,
                    surfaceFarTable = action.farTable,
                    lastAppliedRoomPlan = if (safeSurface.isDetected) state.lastAppliedRoomPlan else null,
                    tableFitRefusalMessage = null,
                    selectedSurfaceCandidateId = if (safeSurface.isDetected) safeSurface.surfaceId else null,
                    hoveredSurfaceCandidateId = null,
                    surfaceRejectedTableDistanceMeters = action.rejectedTableDistanceMeters
                )
            }

            is SpatialAction.SelectSurfaceCandidate -> {
                val candidate = state.surfaceCandidates.firstOrNull { it.surfaceId == action.surfaceId }
                    ?: return state
                state.copy(
                    detectedSurface = candidate,
                    surfaceFarTable = null,
                    tableFitRefusalMessage = null,
                    surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
                    selectedSurfaceCandidateId = candidate.surfaceId,
                    surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
                    surfaceFallbackReason = null,
                    surfaceOffsetXMeters = 0.0f,
                    surfaceOffsetZMeters = 0.0f,
                    surfaceSnappedToCenter = true,
                    turntablePitchDeg = SceneSurfaceCatalog.SURFACE_LOCKED_PITCH_DEG,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Native Table Selected · ${candidate.shortAnchorUuid}",
                    copilotAdvisory = "Seated on ${candidate.source.name} ${candidate.formatDimensions()} " +
                        "(method ${candidate.methodLabel}).",
                    recentActions = prependLog(
                        state.recentActions,
                        "Surface candidate selected: ${candidate.surfaceId}"
                    )
                )
            }

            is SpatialAction.UpdateSurfaceCandidateHover -> {
                state.copy(hoveredSurfaceCandidateId = action.surfaceId)
            }

            SpatialAction.ToggleInspectorDetails -> {
                state.copy(
                    inspectorDetailsExpanded = !state.inspectorDetailsExpanded,
                    showOnboarding = false
                )
            }

            is SpatialAction.UpdateViewerPose -> {
                var next = state.copy(
                    surfaceViewerX = action.xMeters,
                    surfaceViewerZ = action.zMeters,
                    surfaceViewerPoseAvailable = action.poseAvailable
                )
                val far = state.surfaceFarTable
                if (action.poseAvailable && far != null &&
                    state.surfaceDiscoveryState == SurfaceDiscoveryState.TABLE_TOO_FAR &&
                    !state.isSurfaceLocked
                ) {
                    val distance = far.distanceFromViewerMeters(action.xMeters, action.zMeters)
                    if (distance <= SceneSurfaceCatalog.MAX_TABLE_DISTANCE_M - 0.10f) {
                        val seated = far.copy(mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE)
                        next = next.copy(
                            detectedSurface = seated,
                            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
                            selectedSurfaceCandidateId = seated.surfaceId,
                            surfaceCandidates = listOf(seated),
                            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
                            surfaceFallbackReason = null,
                            surfaceRejectedTableDistanceMeters = null,
                            surfaceFarTable = null,
                            surfaceOffsetXMeters = 0.0f,
                            surfaceOffsetZMeters = 0.0f,
                            surfaceSnappedToCenter = true,
                            turntablePitchDeg = SceneSurfaceCatalog.SURFACE_LOCKED_PITCH_DEG,
                            showOnboarding = false,
                            revision = state.revision + 1,
                            copilotHeadline = "Guidance Complete · Seated on Native TABLE",
                            copilotAdvisory = String.format(
                                Locale.US,
                                "Approached within %.2f m; collar seated on %s (%s).",
                                distance,
                                seated.surfaceId,
                                seated.formatDimensions()
                            ),
                            recentActions = prependLog(
                                state.recentActions,
                                "Guide: seated on native TABLE at " +
                                    String.format(Locale.US, "%.2f m", distance)
                            )
                        )
                    }
                }
                next
            }

            is SpatialAction.SetSurfaceProbeConfig -> {
                state.copy(
                    surfaceProbeConfig = action.config,
                    surfaceScanNonce = if (action.rescan) state.surfaceScanNonce + 1 else state.surfaceScanNonce
                )
            }

            SpatialAction.RequestSurfaceScan -> {
                state.copy(surfaceScanNonce = state.surfaceScanNonce + 1)
            }

            SpatialAction.SurfaceLost -> {
                if (!state.isSurfaceLocked || !state.detectedSurface.isDetected) {
                    state
                } else {
                    val lostId = state.detectedSurface.surfaceId
                    state.copy(
                        detectedSurface = SceneSurfaceCatalog.referenceFallbackTabletop,
                        surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
                        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_LOST,
                        surfaceCandidates = emptyList(),
                        selectedSurfaceCandidateId = null,
                        hoveredSurfaceCandidateId = null,
                        surfaceFarTable = null,
                        surfaceOffsetXMeters = 0.0f,
                        surfaceOffsetZMeters = 0.0f,
                        surfaceSnappedToCenter = true,
                        lastAppliedRoomPlan = null,
                        tableFitRefusalMessage = null,
                        turntablePitchDeg = SpatialSpecState.DEFAULT_TURNTABLE_PITCH_DEG,
                        showOnboarding = false,
                        revision = state.revision + 1,
                        copilotHeadline = "Native TABLE Lost — Rescan Required",
                        copilotAdvisory = "Scene anchor $lostId is no longer tracked; stage returned to floating reference. Tap Rescan.",
                        recentActions = prependLog(
                            state.recentActions,
                            "Surface lost: $lostId no longer tracked"
                        )
                    )
                }
            }

            SpatialAction.SurfacePermissionLost -> {
                val hadNative = state.isSurfaceLocked || state.detectedSurface.isDetected
                val lostId = state.detectedSurface.surfaceId
                state.copy(
                    detectedSurface = SceneSurfaceCatalog.referenceFallbackTabletop,
                    surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
                    surfaceDiscoveryState = SurfaceDiscoveryState.PERMISSION_REQUIRED,
                    surfacePermissionState = SurfacePermissionState.DENIED,
                    surfaceCapabilities = state.surfaceCapabilities?.copy(hasSpatialDataPermission = false),
                    surfaceFallbackReason = "PERMISSION_REVOKED",
                    surfaceCandidates = emptyList(),
                    selectedSurfaceCandidateId = null,
                    hoveredSurfaceCandidateId = null,
                    surfaceFarTable = null,
                    surfaceOffsetXMeters = 0.0f,
                    surfaceOffsetZMeters = 0.0f,
                    surfaceSnappedToCenter = true,
                    lastAppliedRoomPlan = null,
                    tableFitRefusalMessage = null,
                    turntablePitchDeg = SpatialSpecState.DEFAULT_TURNTABLE_PITCH_DEG,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Scene Permission Required",
                    copilotAdvisory = if (hadNative) {
                        "Spatial data permission is no longer granted (lost while using $lostId); " +
                            "grant scene access to scan and seat again."
                    } else {
                        "Spatial data permission is not granted; grant scene access to scan and seat on the table."
                    },
                    recentActions = prependLog(
                        state.recentActions,
                        "Scene permission required (revoked or missing)"
                    )
                )
            }

            is SpatialAction.UpdateSurfacePermissionState -> {
                state.copy(
                    surfacePermissionState = action.state,
                    surfaceScanNonce = if (action.state == SurfacePermissionState.GRANTED) {
                        state.surfaceScanNonce + 1
                    } else {
                        state.surfaceScanNonce
                    }
                )
            }

            is SpatialAction.SnapToSurface -> {
                val preferredCandidate = state.selectedSurfaceCandidateId
                    ?.let { id -> state.surfaceCandidates.firstOrNull { it.surfaceId == id } }
                    ?: state.surfaceCandidates.firstOrNull()
                val requested = action.surface ?: preferredCandidate ?: state.detectedSurface
                val targetSurface = if (requested.isDetected &&
                    requested.distanceFromViewerMeters(
                        state.surfaceViewerX,
                        state.surfaceViewerZ
                    ) > SceneSurfaceCatalog.MAX_TABLE_DISTANCE_M
                ) {
                    SceneSurfaceCatalog.referenceFallbackTabletop
                } else {
                    requested
                }
                val sanitizedTarget = if (!targetSurface.isDetected &&
                    targetSurface.mode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE
                ) {
                    targetSurface.copy(
                        mode = SurfacePlacementMode.REFERENCE_FALLBACK,
                        source = SurfaceSource.REFERENCE_FALLBACK
                    )
                } else {
                    targetSurface
                }
                val mode = if (sanitizedTarget.mode == SurfacePlacementMode.FLOATING_STAGE) {
                    SurfacePlacementMode.REFERENCE_FALLBACK
                } else {
                    sanitizedTarget.mode
                }
                val effectiveSurface = sanitizedTarget.copy(mode = mode)
                state.copy(
                    detectedSurface = effectiveSurface,
                    surfacePlacementMode = mode,
                    selectedSurfaceCandidateId = if (effectiveSurface.isDetected) effectiveSurface.surfaceId else null,
                    surfaceDiscoveryState = if (effectiveSurface.isDetected) {
                        SurfaceDiscoveryState.TABLE_READY
                    } else {
                        state.surfaceDiscoveryState
                    },
                    turntablePitchDeg = SceneSurfaceCatalog.SURFACE_LOCKED_PITCH_DEG,
                    surfaceOffsetXMeters = 0.0f,
                    surfaceOffsetZMeters = 0.0f,
                    surfaceSnappedToCenter = true,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = if (effectiveSurface.isDetected) {
                        "Anchored on Native Surface · ${mode.shortLabel}"
                    } else {
                        "Reference Tabletop Placement · ${mode.shortLabel}"
                    },
                    copilotAdvisory = if (effectiveSurface.isDetected) {
                        "M4-STR-010 collar seated flush on ${effectiveSurface.surfaceId} " +
                            "(${effectiveSurface.formatDimensions()}, source=${effectiveSurface.source.name})."
                    } else {
                        "Reference tabletop only (not detected) — runtime supplied no scene surface; " +
                            "${effectiveSurface.formatDimensions()} used for placement."
                    },
                    recentActions = prependLog(
                        state.recentActions,
                        "Surface: Locked (${mode.shortLabel})"
                    )
                )
            }

            SpatialAction.FloatInStage -> {
                state.copy(
                    surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
                    turntablePitchDeg = SpatialSpecState.DEFAULT_TURNTABLE_PITCH_DEG,
                    surfaceOffsetXMeters = 0.0f,
                    surfaceOffsetZMeters = 0.0f,
                    surfaceSnappedToCenter = true,
                    lastAppliedRoomPlan = null,
                    spatialDragMode = SpatialDragMode.ORBIT_3D,
                    isAudioMuted = state.isAudioMuted,
                    isAmbientAudioEnabled = state.isAmbientAudioEnabled,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Detached to Floating Stage Datum",
                    copilotAdvisory = "ORBITAL-DOCK-M4 restored to eye-level floating Stage inspection datum (y = +1.43 m).",
                    recentActions = prependLog(state.recentActions, "Surface: Detached -> Floating Stage")
                )
            }

            SpatialAction.ToggleSurfacePlacement -> {
                if (state.isSurfaceLocked) {
                    reduceCore(state, SpatialAction.FloatInStage)
                } else {
                    reduceCore(state, SpatialAction.SnapToSurface(state.detectedSurface))
                }
            }

            is SpatialAction.TranslateOnSurface -> {
                val targetMode = if (state.isSurfaceLocked) {
                    state.surfacePlacementMode
                } else {
                    state.detectedSurface.mode
                }
                val snapped = SceneSurfaceCatalog.clampAndSnapSurfaceOffset(
                    rawX = state.surfaceOffsetXMeters + action.deltaXMeters,
                    rawZ = state.surfaceOffsetZMeters + action.deltaZMeters
                )
                val snapLabel = if (snapped.snappedToCenter) {
                    "Magnetically snapped to datum (0.00, 0.00) m"
                } else {
                    String.format(Locale.US, "Translated on tabletop (%+.2f, %+.2f) m", snapped.offsetXMeters, snapped.offsetZMeters)
                }
                state.copy(
                    surfacePlacementMode = targetMode,
                    surfaceOffsetXMeters = snapped.offsetXMeters,
                    surfaceOffsetZMeters = snapped.offsetZMeters,
                    surfaceSnappedToCenter = snapped.snappedToCenter,
                    lastInputModality = action.modality,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Horizontal Surface Placement · ${targetMode.shortLabel}",
                    copilotAdvisory = "$snapLabel via ${action.modality.badgeLabel}.",
                    recentActions = prependLog(state.recentActions, "Tabletop Slide: $snapLabel")
                )
            }

            is SpatialAction.SetSurfaceOffset -> {
                val targetMode = if (state.isSurfaceLocked) {
                    state.surfacePlacementMode
                } else {
                    state.detectedSurface.mode
                }
                val snapped = SceneSurfaceCatalog.clampAndSnapSurfaceOffset(
                    rawX = action.offsetXMeters,
                    rawZ = action.offsetZMeters
                )
                state.copy(
                    surfacePlacementMode = targetMode,
                    surfaceOffsetXMeters = snapped.offsetXMeters,
                    surfaceOffsetZMeters = snapped.offsetZMeters,
                    surfaceSnappedToCenter = snapped.snappedToCenter,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = if (snapped.snappedToCenter) {
                        "Surface Datum Magnetically Locked"
                    } else {
                        String.format(
                            Locale.US,
                            "Surface Offset (%+.2f, %+.2f) m",
                            snapped.offsetXMeters,
                            snapped.offsetZMeters
                        )
                    },
                    copilotAdvisory = "Horizontal workbench placement updated on ${state.detectedSurface.surfaceId}.",
                    recentActions = prependLog(
                        state.recentActions,
                        String.format(
                            Locale.US,
                            "Surface Offset -> (%+.2f, %+.2f) m",
                            snapped.offsetXMeters,
                            snapped.offsetZMeters
                        )
                    )
                )
            }

            is SpatialAction.SetSpatialDragMode -> {
                state.copy(
                    spatialDragMode = action.mode,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Spatial Drag Mode -> ${action.mode.shortLabel}",
                    recentActions = prependLog(state.recentActions, "Drag Mode: ${action.mode.shortLabel}")
                )
            }

            is SpatialAction.ManuallyMoveAvionics -> {
                val nextX = (state.manualAvionicsOffsetXMeters + action.deltaXMeters)
                    .coerceIn(-0.090f, 0.090f)
                val nextY = (state.manualAvionicsOffsetYMeters + action.deltaYMeters)
                    .coerceIn(-0.070f, 0.100f)
                val moved = state.copy(
                    manualAvionicsOffsetXMeters = nextX,
                    manualAvionicsOffsetYMeters = nextY,
                    lastInputModality = action.modality,
                    showOnboarding = false,
                    revision = state.revision + 1
                )
                val live = moved.liveClearances
                moved.copy(
                    copilotHeadline = String.format(
                        Locale.US,
                        "Manual AVN Move · AVN↔CORE %+.1f mm · OPT↔AVN %+.1f mm",
                        live.avnCore.marginMm,
                        live.optAvn.marginMm
                    ),
                    copilotAdvisory = String.format(
                        Locale.US,
                        "AVN↔CORE gap %.1f mm (margin %+.1f mm vs %.0f mm) · " +
                            "OPT↔AVN gap %.1f mm (margin %+.1f mm vs %.0f mm) · offset (%+.1f, %+.1f) mm via %s.",
                        live.avnCore.measuredGapMm,
                        live.avnCore.marginMm,
                        live.avnCore.requiredMm,
                        live.optAvn.measuredGapMm,
                        live.optAvn.marginMm,
                        live.optAvn.requiredMm,
                        nextX * 1000f,
                        nextY * 1000f,
                        action.modality.badgeLabel
                    ),
                    recentActions = prependLog(
                        state.recentActions,
                        String.format(
                            Locale.US,
                            "Manual AVN drag -> (%+.1f, %+.1f) mm · AVN↔CORE %+.1f mm / OPT↔AVN %+.1f mm",
                            nextX * 1000f,
                            nextY * 1000f,
                            live.avnCore.marginMm,
                            live.optAvn.marginMm
                        )
                    )
                )
            }

            SpatialAction.ToggleAudioMute -> {
                val nextMuted = !state.isAudioMuted
                state.copy(
                    isAudioMuted = nextMuted,
                    recentActions = prependLog(
                        state.recentActions,
                        if (nextMuted) "Audio: Muted" else "Audio: Unmuted"
                    )
                )
            }

            is SpatialAction.SetAudioMuted -> {
                state.copy(
                    isAudioMuted = action.muted,
                    recentActions = prependLog(
                        state.recentActions,
                        if (action.muted) "Audio: Muted" else "Audio: Unmuted"
                    )
                )
            }

            SpatialAction.ToggleAmbientAudio -> {
                val nextAmb = !state.isAmbientAudioEnabled
                state.copy(
                    isAmbientAudioEnabled = nextAmb,
                    recentActions = prependLog(
                        state.recentActions,
                        if (nextAmb) "Audio: Ambient loop ON" else "Audio: Ambient loop OFF"
                    )
                )
            }

            is SpatialAction.SetAmbientAudio -> {
                state.copy(
                    isAmbientAudioEnabled = action.enabled,
                    recentActions = prependLog(
                        state.recentActions,
                        if (action.enabled) "Audio: Ambient loop ON" else "Audio: Ambient loop OFF"
                    )
                )
            }

            is SpatialAction.TriggerAudioTestCue -> {
                state.copy(
                    recentActions = prependLog(state.recentActions, "Audio Test: ${action.cue.cueId}")
                )
            }

            SpatialAction.RequestSignOffExport -> {
                val updatedLog = appendDslLog(state.dslCommandLog, action.toDslString())
                val brief = EngineeringSignOffExporter().generateBrief(
                    state.copy(dslCommandLog = updatedLog)
                )
                applyCompletedSignOff(state, brief)
            }

            is SpatialAction.CompleteSignOffExport -> {
                applyCompletedSignOff(state, action.brief)
            }

            SpatialAction.DismissSignOffCard -> {
                state.copy(
                    showSignOffCard = false,
                    revision = state.revision + 1,
                    recentActions = prependLog(state.recentActions, "Sign-Off card dismissed")
                )
            }

            is SpatialAction.ExecuteCopilotPlan -> {
                var cursor = state
                action.steps.forEach { step ->
                    cursor = reduce(cursor, step)
                }
                val summary = cursor.auditSummary
                val dslStatements = action.steps.map { it.toDslString() }
                val nextSeq = (state.intentLog.firstOrNull()?.sequence ?: 0) + 1
                val logEntry = CopilotIntentLogEntry(
                    sequence = nextSeq,
                    intentId = action.intentId,
                    scenarioId = action.scenarioId,
                    providerId = action.providerId,
                    executionMode = action.executionMode,
                    userPrompt = action.userPrompt,
                    dslStatements = dslStatements,
                    resultingVariant = cursor.designVariant,
                    resultingAdvisories = summary.warningParts
                )
                cursor.copy(
                    showOnboarding = false,
                    lastExecutionMode = action.executionMode,
                    pendingProposal = null,
                    activeGeometryCaseId = null,
                    activeGeometryCase = null,
                    caseOverrides = emptyMap(),
                    lastAppliedRoomPlan = null,
                    manualAvionicsOffsetXMeters = 0.0f,
                    manualAvionicsOffsetYMeters = 0.0f,
                    revision = state.revision + 1,
                    copilotHeadline = action.headline,
                    copilotAdvisory = action.rationale,
                    recentActions = prependLog(
                        state.recentActions,
                        "Copilot [${action.intentId}]: ${dslStatements.size} DSL ops -> ${summary.warningParts} adv"
                    ),
                    intentLog = (listOf(logEntry) + state.intentLog).take(MAX_INTENT_LOG)
                )
            }

            is SpatialAction.ProposeCopilotPlan -> {
                val proposal = action.proposal
                state.copy(
                    pendingProposal = proposal,
                    lastExecutionMode = CopilotExecutionMode.OFFLINE_COMPUTED,
                    lastComputedDiagnosis = proposal.diagnosis,
                    showSignOffCard = false,
                    copilotHeadline = proposal.headline,
                    copilotAdvisory = proposal.rationale,
                    recentActions = prependLog(
                        state.recentActions,
                        "Computed diagnosis proposed [${proposal.caseId}]: ${proposal.status.name} (awaiting confirmation)"
                    )
                )
            }

            SpatialAction.ConfirmCopilotProposal -> {
                val proposal = state.pendingProposal ?: return state
                if (proposal.status == DiagnosisStatus.INFEASIBLE) {
                    return state
                }
                val caseSpec = proposal.caseSpec ?: return state
                // Apply the room-plan case identity and overrides first so TableFitPlanner guards
                // evaluate the footprint of the new case, then apply scale before explode, then the
                // remaining presentation/section actions.
                var cursor = state.copy(
                    designVariant = DesignVariant.REV_A_BASELINE,
                    activeGeometryCaseId = proposal.caseId,
                    activeGeometryCase = caseSpec,
                    caseOverrides = proposal.overrides,
                    manualAvionicsOffsetXMeters = 0.0f,
                    manualAvionicsOffsetYMeters = 0.0f,
                    tableFitRefusalMessage = null,
                    pendingProposal = null
                )
                val orderedActions = proposal.actions.filterIsInstance<SpatialAction.SetAssemblyScale>() +
                    proposal.actions.filterIsInstance<SpatialAction.SetExplodeFactor>() +
                    proposal.actions.filterNot {
                        it is SpatialAction.SetAssemblyScale || it is SpatialAction.SetExplodeFactor
                    }
                orderedActions.forEach { step ->
                    cursor = reduce(cursor, step)
                }
                val nextSeq = (state.intentLog.firstOrNull()?.sequence ?: 0) + 1
                val dslStatements = proposal.actions.map { it.toDslString() }
                val findingsSummary = proposal.findings.joinToString("; ") { finding ->
                    String.format(
                        Locale.US,
                        "%s %.2f/%.2f mm %+.2f (%s)",
                        finding.ruleId,
                        finding.measuredGapMm,
                        finding.requiredMm,
                        finding.marginMm,
                        finding.status.name
                    )
                }
                val logEntry = CopilotIntentLogEntry(
                    sequence = nextSeq,
                    intentId = proposal.intentId,
                    scenarioId = CopilotScenarioId.FULL_CLEARANCE_AUDIT,
                    providerId = proposal.providerId,
                    executionMode = CopilotExecutionMode.OFFLINE_COMPUTED,
                    userPrompt = proposal.userPrompt,
                    dslStatements = dslStatements,
                    resultingVariant = cursor.designVariant,
                    resultingAdvisories = proposal.findings.count { it.status == ConstraintStatus.WARNING },
                    source = "RULE_BASED_OFFLINE",
                    caseId = proposal.caseId,
                    inputHash = proposal.inputHash,
                    findingsSummary = findingsSummary,
                    decision = "APPLIED"
                )
                cursor.copy(
                    showOnboarding = false,
                    showSignOffCard = false,
                    pendingProposal = null,
                    designVariant = DesignVariant.REV_A_BASELINE,
                    activeGeometryCaseId = proposal.caseId,
                    activeGeometryCase = caseSpec,
                    caseOverrides = proposal.overrides,
                    manualAvionicsOffsetXMeters = 0.0f,
                    manualAvionicsOffsetYMeters = 0.0f,
                    tableFitRefusalMessage = if (TableFitPlanner.fitsAt(cursor)) null else cursor.tableFitRefusalMessage,
                    lastComputedDiagnosis = proposal.diagnosis,
                    lastAppliedRoomPlan = proposal.roomPlan,
                    lastExecutionMode = CopilotExecutionMode.OFFLINE_COMPUTED,
                    revision = state.revision + 1,
                    copilotHeadline = proposal.headline,
                    copilotAdvisory = proposal.rationale,
                    recentActions = prependLog(
                        state.recentActions,
                        "Computed plan applied [${proposal.caseId}]: ${dslStatements.size} ops -> " +
                            "${proposal.findings.count { it.status == ConstraintStatus.WARNING }} adv"
                    ),
                    intentLog = (listOf(logEntry) + state.intentLog).take(MAX_INTENT_LOG)
                )
            }

            SpatialAction.DismissCopilotProposal -> {
                val proposal = state.pendingProposal ?: return state
                val decision = if (proposal.status == DiagnosisStatus.INFEASIBLE) "INFEASIBLE" else "DISMISSED"
                val nextSeq = (state.intentLog.firstOrNull()?.sequence ?: 0) + 1
                val findingsSummary = proposal.findings.joinToString("; ") { finding ->
                    String.format(
                        Locale.US,
                        "%s %+.2f mm (%s)",
                        finding.ruleId,
                        finding.marginMm,
                        finding.status.name
                    )
                }
                val logEntry = CopilotIntentLogEntry(
                    sequence = nextSeq,
                    intentId = proposal.intentId,
                    scenarioId = CopilotScenarioId.FULL_CLEARANCE_AUDIT,
                    providerId = proposal.providerId,
                    executionMode = CopilotExecutionMode.OFFLINE_COMPUTED,
                    userPrompt = proposal.userPrompt,
                    dslStatements = emptyList(),
                    resultingVariant = state.designVariant,
                    resultingAdvisories = proposal.findings.count { it.status == ConstraintStatus.WARNING },
                    source = "RULE_BASED_OFFLINE",
                    caseId = proposal.caseId,
                    inputHash = proposal.inputHash,
                    findingsSummary = findingsSummary,
                    decision = decision
                )
                state.copy(
                    pendingProposal = null,
                    lastComputedDiagnosis = proposal.diagnosis ?: state.lastComputedDiagnosis,
                    recentActions = prependLog(
                        state.recentActions,
                        "Computed diagnosis $decision [${proposal.caseId}]"
                    ),
                    intentLog = (listOf(logEntry) + state.intentLog).take(MAX_INTENT_LOG)
                )
            }

            is SpatialAction.SetGeometryCaseOverrides -> {
                state.copy(
                    caseOverrides = action.overrides,
                    recentActions = prependLog(
                        state.recentActions,
                        "Geometry case overrides staged: " +
                            action.overrides.entries.joinToString(",") { "${it.key}=${it.value}" }
                    )
                )
            }

            is SpatialAction.ReportUnrecognizedPrompt -> {
                state.copy(
                    copilotHeadline = action.headline ?: "Unrecognized prompt — no changes applied",
                    copilotAdvisory = action.advisory ?:
                        ("The offline planner did not recognize \"${action.prompt.take(80)}\". " +
                            "No spatial action was executed. Try a computed diagnosis case, a 1 mm case step, " +
                            "or one of the listed presets."),
                    recentActions = prependLog(
                        state.recentActions,
                        "Copilot: prompt not recognized (no changes)"
                    )
                )
            }

            SpatialAction.DismissOnboarding -> {
                state.copy(
                    showOnboarding = false,
                    revision = state.revision + 1,
                    recentActions = prependLog(state.recentActions, "Onboarding: Dismissed")
                )
            }

            SpatialAction.ShowOnboarding -> {
                state.copy(
                    showOnboarding = true,
                    showSignOffCard = false,
                    revision = state.revision + 1,
                    recentActions = prependLog(state.recentActions, "Onboarding: Shown")
                )
            }

            is SpatialAction.SyncMeshLoadStatus -> {
                state.copy(usdzLoadedParts = action.usdzParts)
            }

            SpatialAction.ResetWorkspace -> {
                val staySeated = state.surfacePlacementMode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE &&
                    state.detectedSurface.isDetected
                SpatialSpecState(
                    selectedPartId = SpatialSpecState.DEFAULT_SELECTED_PART,
                    designVariant = DesignVariant.REV_A_BASELINE,
                    explodeFactor = 0.0f,
                    showClearanceZones = false,
                    showMeasurementPins = false,
                    sectionCutEnabled = false,
                    sectionAxis = SectionAxis.X_LATERAL,
                    sectionDepth = SpatialSpecState.DEFAULT_SECTION_DEPTH,
                    turntableYawDeg = SpatialSpecState.DEFAULT_TURNTABLE_YAW_DEG,
                    turntablePitchDeg = SpatialSpecState.DEFAULT_TURNTABLE_PITCH_DEG,
                    assemblyScale = SpatialSpecState.DEFAULT_ASSEMBLY_SCALE,
                    hoveredPartId = null,
                    lastInputModality = state.lastInputModality,
                    detectedSurface = state.detectedSurface,
                    surfacePlacementMode = if (staySeated) {
                        SurfacePlacementMode.DEVICE_SPATIAL_SURFACE
                    } else {
                        SurfacePlacementMode.FLOATING_STAGE
                    },
                    surfaceProbeConfig = state.surfaceProbeConfig,
                    surfacePermissionState = state.surfacePermissionState,
                    surfaceCapabilities = state.surfaceCapabilities,
                    surfaceFallbackReason = state.surfaceFallbackReason,
                    surfaceScanNonce = state.surfaceScanNonce,
                    surfaceDiscoveryState = state.surfaceDiscoveryState,
                    surfaceCandidates = state.surfaceCandidates,
                    surfaceFarTable = state.surfaceFarTable,
                    surfaceViewerX = state.surfaceViewerX,
                    surfaceViewerZ = state.surfaceViewerZ,
                    surfaceViewerPoseAvailable = state.surfaceViewerPoseAvailable,
                    selectedSurfaceCandidateId = state.selectedSurfaceCandidateId,
                    hoveredSurfaceCandidateId = null,
                    surfaceRejectedTableDistanceMeters = state.surfaceRejectedTableDistanceMeters,
                    surfaceOffsetXMeters = 0.0f,
                    surfaceOffsetZMeters = 0.0f,
                    surfaceSnappedToCenter = true,
                    lastAppliedRoomPlan = null,
                    spatialDragMode = SpatialDragMode.ORBIT_3D,
                    isAudioMuted = state.isAudioMuted,
                    isAmbientAudioEnabled = state.isAmbientAudioEnabled,
                    showOnboarding = false,
                    lastExecutionMode = state.lastExecutionMode,
                    usdzLoadedParts = state.usdzLoadedParts,
                    revision = state.revision + 1,
                    copilotHeadline = "Workspace Reset · ORBITAL-DOCK-M4 Nominal Datum",
                    copilotAdvisory = if (staySeated) {
                        "Rev A docked 0% explode, 1.00x scale, still seated on native TABLE; overlays & section off."
                    } else {
                        "Rev A docked 0% explode, 1.00x scale, floating stage datum, overlays & section off."
                    },
                    recentActions = prependLog(state.recentActions, "Copilot: Reset Stage to datum"),
                    intentLog = state.intentLog,
                    dslCommandLog = appendDslLog(state.dslCommandLog, action.toDslString()),
                    lastSignOffBrief = state.lastSignOffBrief,
                    showSignOffCard = false
                )
            }
        }
    }

    fun reduceAll(initial: SpatialSpecState, actions: Iterable<SpatialAction>): SpatialSpecState =
        actions.fold(initial) { acc, action -> reduce(acc, action) }

    private fun applyExplodeFactor(
        state: SpatialSpecState,
        nextFactor: Float,
        sourceLabel: String
    ): SpatialSpecState {
        val pct = (nextFactor * 100f).roundToInt()
        val modeText = if (nextFactor > 0f) "Exploded kinematics ($pct%)" else "Docked nominal (0%)"
        return state.copy(
            explodeFactor = nextFactor,
            showOnboarding = false,
            revision = state.revision + 1,
            copilotHeadline = "Assembly Kinematics -> $modeText",
            copilotAdvisory = if (nextFactor > 0f) {
                "All 4 peripheral modules displaced along service vectors around datum M4-FLD-104."
            } else {
                "All 5 modules returned to flight-latched berthing datum."
            },
            recentActions = prependLog(state.recentActions, "$sourceLabel: $modeText")
        )
    }

    private fun applyClearanceZones(
        state: SpatialSpecState,
        nextVisible: Boolean
    ): SpatialSpecState {
        val summary = state.auditSummary
        return state.copy(
            showClearanceZones = nextVisible,
            showOnboarding = false,
            revision = state.revision + 1,
            copilotHeadline = if (nextVisible) {
                "3D Clearance Envelopes ON · ${summary.warningParts} Advisories / ${summary.passingParts} Nominal"
            } else {
                "3D Clearance Envelopes Hidden"
            },
            copilotAdvisory = if (nextVisible) {
                if (summary.warningParts > 0) {
                    "Tightest margin on ${summary.tightestPartCode} (${summary.tightestMarginMm} mm). Amber shells mark keep-out violations."
                } else {
                    "All 5 keep-out envelopes verified nominal in ${state.designVariant.shortCode} (emerald shells)."
                }
            } else {
                "Volumetric keep-out shells hidden; PBR CAD surfaces active."
            },
            recentActions = prependLog(
                state.recentActions,
                if (nextVisible) "Copilot: Clearance envelopes ON" else "Copilot: Clearance envelopes OFF"
            )
        )
    }

    private fun applyMeasurementPins(
        state: SpatialSpecState,
        nextVisible: Boolean
    ): SpatialSpecState {
        val pins = state.measurementPins
        val pinSummary = pins.joinToString(" & ") { "${it.partCode} (${it.formattedMargin})" }
        return state.copy(
            showMeasurementPins = nextVisible,
            showOnboarding = false,
            revision = state.revision + 1,
            copilotHeadline = if (nextVisible) {
                "3D Measurement Pins Anchored · ${pins.size} Callouts"
            } else {
                "3D Measurement Pins Hidden"
            },
            copilotAdvisory = if (nextVisible) {
                "Spatial caliper callouts active on $pinSummary."
            } else {
                "3D caliper callout pins hidden."
            },
            recentActions = prependLog(
                state.recentActions,
                if (nextVisible) "DSL: 3D pins ON ($pinSummary)" else "DSL: 3D pins OFF"
            )
        )
    }

    private fun applySectionCut(
        state: SpatialSpecState,
        enabled: Boolean,
        axis: SectionAxis,
        depth: Float
    ): SpatialSpecState {
        val next = state.copy(
            sectionCutEnabled = enabled,
            sectionAxis = axis,
            sectionDepth = depth.coerceIn(0.0f, 1.0f),
            showOnboarding = false,
            revision = state.revision + 1
        )
        val summaryText = next.formatSectionSummary()
        return next.copy(
            copilotHeadline = if (enabled) {
                "Cross-Section Cut Active · ${axis.displayTitle}"
            } else {
                "Cross-Section Cut Disabled"
            },
            copilotAdvisory = if (enabled) {
                "Cutting plane $summaryText. Culled modules expose internal manifold clearances."
            } else {
                "Full 5-module volumetric assembly restored."
            },
            recentActions = prependLog(
                state.recentActions,
                if (enabled) "DSL: Section $summaryText" else "DSL: Section cut OFF"
            )
        )
    }

    private fun applyDesignVariant(
        state: SpatialSpecState,
        variant: DesignVariant
    ): SpatialSpecState {
        val summary = SpatialSpecCatalog.computeAuditSummary(variant)
        return state.copy(
            designVariant = variant,
            activeGeometryCaseId = null,
            activeGeometryCase = null,
            caseOverrides = emptyMap(),
            pendingProposal = null,
            lastComputedDiagnosis = null,
            lastAppliedRoomPlan = null,
            tableFitRefusalMessage = null,
            showOnboarding = false,
            revision = state.revision + 1,
            copilotHeadline = "Variant Switched -> ${variant.badgeLabel}",
            copilotAdvisory = variant.description,
            recentActions = prependLog(
                state.recentActions,
                "DSL: ${variant.shortCode} (${summary.warningParts} WARN / ${summary.passingParts} PASS)"
            )
        )
    }

    private fun normalizeDegrees(deg: Float): Float {
        var angle = deg % 360f
        if (angle > 180f) angle -= 360f
        if (angle <= -180f) angle += 360f
        return angle
    }

    private fun applyCompletedSignOff(
        state: SpatialSpecState,
        brief: EngineeringSignOffBrief
    ): SpatialSpecState {
        val syncedLog = if (brief.dslCommandLog.isNotEmpty()) {
            brief.dslCommandLog.takeLast(MAX_DSL_COMMAND_LOG)
        } else {
            appendDslLog(state.dslCommandLog, SpatialAction.RequestSignOffExport.toDslString())
        }
        return state.copy(
            showOnboarding = false,
            lastSignOffBrief = brief,
            showSignOffCard = true,
            revision = state.revision + 1,
            copilotHeadline = "Engineering Sign-Off Exported · ${brief.complianceStatus}",
            copilotAdvisory = "${brief.revisionComparison.evolutionSummary} · ${brief.copilotMode} · ${brief.relativeOutputPath}",
            recentActions = prependLog(
                state.recentActions,
                "Sign-Off Export: ${brief.activeRevisionShortCode} ${brief.complianceStatus} (${brief.dslEntryCount} DSL ops)"
            ),
            dslCommandLog = syncedLog
        )
    }

    private fun prependLog(existing: List<String>, entry: String): List<String> =
        (listOf(entry) + existing).take(MAX_HISTORY)

    private fun appendDslLog(existing: List<String>, entry: String): List<String> =
        (existing + entry).takeLast(MAX_DSL_COMMAND_LOG)

    fun parseExternalCommand(
        command: String?,
        partName: String? = null,
        value: Float? = null,
        axisName: String? = null,
        variantName: String? = null,
        onboardingMode: String? = null,
        surfaceMode: String? = null,
        offsetX: Float? = null,
        offsetZ: Float? = null,
        pitchValue: Float? = null,
        scaleValue: Float? = null,
        hoverPartName: String? = null,
        modalityName: String? = null,
        audioMode: String? = null,
        ambientMode: String? = null,
        sfxTestName: String? = null,
        signoffMode: String? = null
    ): SpatialAction? {
        when (signoffMode?.trim()?.lowercase(Locale.US)) {
            "export", "save", "write", "show", "open", "on", "true", "1" ->
                return SpatialAction.RequestSignOffExport
            "dismiss", "close", "hide", "off", "false", "0" ->
                return SpatialAction.DismissSignOffCard
        }
        when (audioMode?.trim()?.lowercase(Locale.US)) {
            "mute", "muted", "off", "false", "0" -> return SpatialAction.SetAudioMuted(true)
            "unmute", "on", "true", "1" -> return SpatialAction.SetAudioMuted(false)
            "toggle" -> return SpatialAction.ToggleAudioMute
        }
        when (ambientMode?.trim()?.lowercase(Locale.US)) {
            "on", "true", "1", "enable" -> return SpatialAction.SetAmbientAudio(true)
            "off", "false", "0", "disable" -> return SpatialAction.SetAmbientAudio(false)
            "toggle" -> return SpatialAction.ToggleAmbientAudio
        }
        if (!sfxTestName.isNullOrBlank()) {
            SpatialAudioCue.parseCue(sfxTestName)?.let { return SpatialAction.TriggerAudioTestCue(it) }
        }
        when (onboardingMode?.trim()?.lowercase(Locale.US)) {
            "dismiss", "hide", "off", "false", "0" -> return SpatialAction.DismissOnboarding
            "show", "on", "true", "1" -> return SpatialAction.ShowOnboarding
        }

        val resolvedModality = parseModality(modalityName)
        if (!hoverPartName.isNullOrBlank()) {
            val trimmedHover = hoverPartName.trim()
            if (trimmedHover.equals("none", ignoreCase = true) ||
                trimmedHover.equals("clear", ignoreCase = true)
            ) {
                return SpatialAction.UpdateHoverFocus(null, resolvedModality ?: SpatialInputModality.ADB_AUTOMATION)
            }
            parsePart(trimmedHover)?.let { matched ->
                return SpatialAction.UpdateHoverFocus(matched, resolvedModality ?: SpatialInputModality.GAZE_PINCH)
            }
        }

        when (surfaceMode?.trim()?.lowercase(Locale.US)) {
            "snap", "lock", "tabletop", "demo", "on", "true" ->
                return SpatialAction.SnapToSurface()
            "native" ->
                return SpatialAction.RequestSurfaceScan
            "probe", "rescan", "scan" ->
                return SpatialAction.RequestSurfaceScan
            "planes", "plane" ->
                return SpatialAction.SetSurfaceProbeConfig(SurfaceProbeConfig.PLANES_ONLY)
            "mesh", "meshes" ->
                return SpatialAction.SetSurfaceProbeConfig(SurfaceProbeConfig.MESH_ONLY)
            "both" ->
                return SpatialAction.SetSurfaceProbeConfig(SurfaceProbeConfig.BOTH)
            "float", "stage", "detach", "off", "false" ->
                return SpatialAction.FloatInStage
            "toggle" ->
                return SpatialAction.ToggleSurfacePlacement
        }

        if (scaleValue != null) {
            return SpatialAction.SetAssemblyScale(scaleValue)
        }
        if (pitchValue != null && command == null) {
            return SpatialAction.SetTurntablePitch(pitchValue)
        }
        if ((offsetX != null || offsetZ != null) && command == null) {
            return SpatialAction.SetSurfaceOffset(offsetX ?: 0.0f, offsetZ ?: 0.0f)
        }

        val trimmedCmd = command?.trim()
        if (trimmedCmd != null && trimmedCmd.contains('=')) {
            val key = trimmedCmd.substringBefore('=').trim().lowercase(Locale.US)
            val rhs = trimmedCmd.substringAfter('=').trim()
            when (key) {
                "onboarding" -> when (rhs.lowercase(Locale.US)) {
                    "dismiss", "hide", "off", "false", "0" -> return SpatialAction.DismissOnboarding
                    "show", "on", "true", "1" -> return SpatialAction.ShowOnboarding
                }
                "surface" -> when (rhs.lowercase(Locale.US)) {
                    "snap", "lock", "tabletop", "demo", "on" -> return SpatialAction.SnapToSurface()
                    "float", "stage", "detach", "off" -> return SpatialAction.FloatInStage
                    "toggle" -> return SpatialAction.ToggleSurfacePlacement
                }
                "scale" -> rhs.toFloatOrNull()?.let { return SpatialAction.SetAssemblyScale(it) }
                "pitch" -> rhs.toFloatOrNull()?.let { return SpatialAction.SetTurntablePitch(it) }
                "audio" -> when (rhs.lowercase(Locale.US)) {
                    "mute", "muted", "off", "false", "0" -> return SpatialAction.SetAudioMuted(true)
                    "unmute", "on", "true", "1" -> return SpatialAction.SetAudioMuted(false)
                    "toggle" -> return SpatialAction.ToggleAudioMute
                }
                "ambient" -> when (rhs.lowercase(Locale.US)) {
                    "on", "true", "1", "enable" -> return SpatialAction.SetAmbientAudio(true)
                    "off", "false", "0", "disable" -> return SpatialAction.SetAmbientAudio(false)
                    "toggle" -> return SpatialAction.ToggleAmbientAudio
                }
                "sfx_test", "sfx" -> SpatialAudioCue.parseCue(rhs)?.let {
                    return SpatialAction.TriggerAudioTestCue(it)
                }
                "signoff" -> when (rhs.lowercase(Locale.US)) {
                    "export", "save", "write", "show", "open", "on", "true", "1" ->
                        return SpatialAction.RequestSignOffExport
                    "dismiss", "close", "hide", "off", "false", "0" ->
                        return SpatialAction.DismissSignOffCard
                }
                "hover" -> {
                    if (rhs.equals("none", ignoreCase = true) || rhs.equals("clear", ignoreCase = true)) {
                        return SpatialAction.UpdateHoverFocus(null, SpatialInputModality.ADB_AUTOMATION)
                    }
                    parsePart(rhs)?.let {
                        return SpatialAction.UpdateHoverFocus(it, resolvedModality ?: SpatialInputModality.GAZE_PINCH)
                    }
                }
            }
        }

        return when (trimmedCmd?.uppercase(Locale.US)) {
            "DISMISS_ONBOARDING", "ONBOARDING_DISMISS" ->
                SpatialAction.DismissOnboarding
            "SHOW_ONBOARDING", "ONBOARDING_SHOW" ->
                SpatialAction.ShowOnboarding
            "TOGGLE_EXPLODED", "EXPLODE" -> SpatialAction.ToggleExplodedView
            "SET_EXPLODE" -> value?.let { SpatialAction.SetExplodeFactor(it) }
            "TOGGLE_CLEARANCE", "CLEARANCE" -> SpatialAction.ToggleClearanceZones
            "SET_CLEARANCE" -> SpatialAction.SetClearanceZones((value ?: 1f) > 0.5f)
            "TOGGLE_PINS", "PINS" -> SpatialAction.ToggleMeasurementPins
            "SET_PINS" -> SpatialAction.SetMeasurementPins((value ?: 1f) > 0.5f)
            "TOGGLE_SECTION", "SECTION" -> SpatialAction.ToggleSectionCut
            "SET_SECTION" -> {
                val parsedAxis = parseAxis(axisName)
                SpatialAction.SetSectionCut(
                    enabled = true,
                    axis = parsedAxis,
                    depth = value
                )
            }
            "SECTION_OFF" -> SpatialAction.SetSectionCut(enabled = false)
            "SET_SECTION_AXIS" -> parseAxis(axisName)?.let { SpatialAction.SetSectionAxis(it) }
            "SET_SECTION_DEPTH" -> value?.let { SpatialAction.SetSectionDepth(it) }
            "TOGGLE_VARIANT" -> SpatialAction.ToggleDesignVariant
            "SET_VARIANT" -> parseVariant(variantName)?.let { SpatialAction.SetDesignVariant(it) }
            "FOCUS_TIGHTEST", "FOCUS_CRITICAL" -> SpatialAction.FocusTightestClearance
            "ROTATE" -> SpatialAction.RotateTurntable(value ?: 30.0f)
            "SET_YAW" -> value?.let { SpatialAction.SetTurntableYaw(it) }
            "SET_PITCH" -> (pitchValue ?: value)?.let { SpatialAction.SetTurntablePitch(it) }
            "ORBIT", "MANIPULATE_ORBIT" -> SpatialAction.ManipulateOrbit(
                deltaYawDeg = value ?: 24.0f,
                deltaPitchDeg = pitchValue ?: 8.0f,
                modality = resolvedModality ?: SpatialInputModality.HAND_RAY_PINCH
            )
            "SET_SCALE" -> (scaleValue ?: value)?.let { SpatialAction.SetAssemblyScale(it) }
            "SCALE_BY" -> (scaleValue ?: value)?.let {
                SpatialAction.ScaleAssemblyBy(
                    multiplier = it,
                    modality = resolvedModality ?: SpatialInputModality.HAND_DIRECT_PINCH
                )
            }
            "SNAP_SURFACE", "SURFACE_SNAP", "SNAP_TO_SURFACE" -> SpatialAction.SnapToSurface()
            "FLOAT_STAGE", "FLOAT_IN_STAGE", "SURFACE_FLOAT" -> SpatialAction.FloatInStage
            "TOGGLE_SURFACE" -> SpatialAction.ToggleSurfacePlacement
            "SET_SURFACE_OFFSET" -> SpatialAction.SetSurfaceOffset(
                offsetXMeters = offsetX ?: value ?: 0.0f,
                offsetZMeters = offsetZ ?: 0.0f
            )
            "SLIDE_SURFACE", "TRANSLATE_SURFACE" -> SpatialAction.TranslateOnSurface(
                deltaXMeters = offsetX ?: value ?: 0.08f,
                deltaZMeters = offsetZ ?: 0.0f,
                modality = resolvedModality ?: SpatialInputModality.HAND_RAY_PINCH
            )
            "DRAG_ORBIT" -> SpatialAction.SetSpatialDragMode(SpatialDragMode.ORBIT_3D)
            "DRAG_SLIDE" -> SpatialAction.SetSpatialDragMode(SpatialDragMode.SURFACE_SLIDE)
            "HOVER_PART" -> parsePart(partName)?.let {
                SpatialAction.UpdateHoverFocus(it, resolvedModality ?: SpatialInputModality.GAZE_PINCH)
            }
            "CLEAR_HOVER" -> SpatialAction.UpdateHoverFocus(null, SpatialInputModality.ADB_AUTOMATION)
            "MUTE_AUDIO", "AUDIO_MUTE" -> SpatialAction.SetAudioMuted(true)
            "UNMUTE_AUDIO", "AUDIO_UNMUTE" -> SpatialAction.SetAudioMuted(false)
            "TOGGLE_MUTE", "TOGGLE_AUDIO" -> SpatialAction.ToggleAudioMute
            "AMBIENT_ON" -> SpatialAction.SetAmbientAudio(true)
            "AMBIENT_OFF" -> SpatialAction.SetAmbientAudio(false)
            "TOGGLE_AMBIENT" -> SpatialAction.ToggleAmbientAudio
            "SFX_TEST" -> SpatialAudioCue.parseCue(sfxTestName ?: partName)?.let {
                SpatialAction.TriggerAudioTestCue(it)
            }
            "EXPORT_SIGNOFF", "SIGNOFF_EXPORT", "SIGNOFF" -> SpatialAction.RequestSignOffExport
            "DISMISS_SIGNOFF", "SIGNOFF_DISMISS", "CLOSE_SIGNOFF" -> SpatialAction.DismissSignOffCard
            "RESET" -> SpatialAction.ResetWorkspace
            "SELECT_PART" -> parsePart(partName)?.let { SpatialAction.SelectPart(it) }
            else -> null
        }
    }

    private fun parsePart(raw: String?): PartId? {
        val trimmed = raw?.trim() ?: return null
        return PartId.entries.firstOrNull {
            it.name.equals(trimmed, ignoreCase = true) ||
                SpatialSpecCatalog.requirePart(it).code.equals(trimmed, ignoreCase = true) ||
                SpatialSpecCatalog.requirePart(it).shortLabel.equals(trimmed, ignoreCase = true)
        }
    }

    private fun parseModality(raw: String?): SpatialInputModality? =
        when (raw?.trim()?.uppercase(Locale.US)) {
            "GAZE", "GAZE_PINCH" -> SpatialInputModality.GAZE_PINCH
            "HAND", "PINCH", "HAND_DIRECT_PINCH", "DIRECT_PINCH" -> SpatialInputModality.HAND_DIRECT_PINCH
            "HAND_RAY", "HAND_RAY_PINCH", "RAY_PINCH" -> SpatialInputModality.HAND_RAY_PINCH
            "POKE", "HAND_POKE" -> SpatialInputModality.HAND_POKE
            "POINTER", "RAY_POINTER", "CONTROLLER" -> SpatialInputModality.RAY_POINTER
            "UI", "PANEL_UI" -> SpatialInputModality.PANEL_UI
            "ADB", "ADB_AUTOMATION" -> SpatialInputModality.ADB_AUTOMATION
            else -> null
        }

    private fun parseAxis(raw: String?): SectionAxis? = when (raw?.trim()?.uppercase(Locale.US)) {
        "X", "X_LATERAL", "LATERAL" -> SectionAxis.X_LATERAL
        "Y", "Y_AXIAL", "AXIAL" -> SectionAxis.Y_AXIAL
        "Z", "Z_FORE_AFT", "FORE_AFT", "DEPTH" -> SectionAxis.Z_FORE_AFT
        else -> null
    }

    private fun parseVariant(raw: String?): DesignVariant? = when (raw?.trim()?.uppercase(Locale.US)) {
        "A", "REV_A", "REV_A_BASELINE", "BASELINE" -> DesignVariant.REV_A_BASELINE
        "B", "REV_B", "REV_B_MITIGATED", "MITIGATED" -> DesignVariant.REV_B_MITIGATED
        else -> null
    }
}
