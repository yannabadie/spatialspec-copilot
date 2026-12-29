package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource

enum class SpatialActionCategory {
    GEOMETRY,
    POSE,
    SECTION,
    SURFACE,
    PROPOSAL,
    OVERLAY,
    AUDIO,
    EXPORT,
    LIFECYCLE
}

enum class SpatialPlacementRule {
    GUARDED,
    SEATING,
    ENVIRONMENT,
    OTHER
}

/** Exhaustive action classifier: no `else`, a new [SpatialAction] must be classified explicitly. */
object SpatialActionClassifier {
    /**
     * Every action that changes the displayed view belongs to exactly one placement rule:
     * guarded gestures/plans, the seating rule, or environment inputs (never refused).
     * Other entries do not change the displayed geometry/pose/surface.
     */
    fun placementRule(action: SpatialAction): SpatialPlacementRule = when (action) {
        is SpatialAction.SetAssemblyScale,
        is SpatialAction.ScaleAssemblyBy,
        is SpatialAction.SetExplodeFactor,
        SpatialAction.ToggleExplodedView,
        is SpatialAction.ManuallyMoveAvionics,
        is SpatialAction.SetIsolation,
        is SpatialAction.TranslateOnSurface,
        is SpatialAction.SetSurfaceOffset,
        SpatialAction.ToggleDesignVariant,
        is SpatialAction.SetDesignVariant,
        is SpatialAction.RotateTurntable,
        is SpatialAction.SetTurntableYaw,
        is SpatialAction.ManipulateOrbit,
        is SpatialAction.SetTurntablePitch,
        SpatialAction.ToggleSectionCut,
        is SpatialAction.SetSectionCut,
        is SpatialAction.SetSectionAxis,
        is SpatialAction.SetSectionDepth,
        is SpatialAction.ExecuteCopilotPlan,
        is SpatialAction.SetGeometryCaseOverrides,
        SpatialAction.ConfirmCopilotProposal,
        SpatialAction.FocusTightestClearance -> SpatialPlacementRule.GUARDED

        is SpatialAction.SnapToSurface,
        is SpatialAction.SelectSurfaceCandidate,
        SpatialAction.FloatInStage,
        SpatialAction.ToggleSurfacePlacement,
        is SpatialAction.UpdateViewerPose,
        SpatialAction.ResetWorkspace -> SpatialPlacementRule.SEATING

        is SpatialAction.SyncDetectedSurface,
        is SpatialAction.SyncSurfaceProbeOutcome,
        is SpatialAction.SetSurfaceProbeConfig,
        SpatialAction.RequestSurfaceScan,
        SpatialAction.SurfaceLost,
        SpatialAction.SurfacePermissionLost,
        is SpatialAction.UpdateSurfacePermissionState -> SpatialPlacementRule.ENVIRONMENT

        is SpatialAction.SelectPart,
        is SpatialAction.ToggleClearanceZones,
        is SpatialAction.SetClearanceZones,
        SpatialAction.ToggleMeasurementPins,
        is SpatialAction.SetMeasurementPins,
        is SpatialAction.ProposeCopilotPlan,
        SpatialAction.DismissCopilotProposal,
        is SpatialAction.ReportUnrecognizedPrompt,
        SpatialAction.DismissOnboarding,
        SpatialAction.ShowOnboarding,
        is SpatialAction.SyncMeshLoadStatus,
        is SpatialAction.UpdateHoverFocus,
        is SpatialAction.UpdateSurfaceCandidateHover,
        SpatialAction.ToggleInspectorDetails,
        SpatialAction.ToggleAdvancedDrawer,
        is SpatialAction.SetEngineerTools,
        is SpatialAction.SetSpatialDragMode,
        SpatialAction.ToggleAudioMute,
        is SpatialAction.SetAudioMuted,
        SpatialAction.ToggleAmbientAudio,
        is SpatialAction.SetAmbientAudio,
        is SpatialAction.TriggerAudioTestCue,
        SpatialAction.RequestSignOffExport,
        is SpatialAction.CompleteSignOffExport,
        is SpatialAction.FailSignOffExport,
        SpatialAction.DismissSignOffCard -> SpatialPlacementRule.OTHER
    }

    fun classify(action: SpatialAction): SpatialActionCategory = when (action) {
        is SpatialAction.SelectPart,
        is SpatialAction.ToggleClearanceZones,
        is SpatialAction.SetClearanceZones,
        is SpatialAction.ToggleMeasurementPins,
        is SpatialAction.SetMeasurementPins,
        SpatialAction.FocusTightestClearance,
        SpatialAction.DismissOnboarding,
        SpatialAction.ShowOnboarding,
        is SpatialAction.ReportUnrecognizedPrompt,
        is SpatialAction.SyncMeshLoadStatus,
        is SpatialAction.UpdateHoverFocus,
        is SpatialAction.UpdateSurfaceCandidateHover,
        SpatialAction.ToggleInspectorDetails,
        SpatialAction.ToggleAdvancedDrawer,
        is SpatialAction.SetEngineerTools,
        is SpatialAction.SetSpatialDragMode -> SpatialActionCategory.OVERLAY

        is SpatialAction.SetAssemblyScale,
        is SpatialAction.ScaleAssemblyBy,
        is SpatialAction.SetExplodeFactor,
        SpatialAction.ToggleExplodedView,
        is SpatialAction.ManuallyMoveAvionics,
        is SpatialAction.SetIsolation,
        is SpatialAction.TranslateOnSurface,
        is SpatialAction.SetSurfaceOffset,
        SpatialAction.ToggleDesignVariant,
        is SpatialAction.SetDesignVariant -> SpatialActionCategory.GEOMETRY

        is SpatialAction.RotateTurntable,
        is SpatialAction.SetTurntableYaw,
        is SpatialAction.ManipulateOrbit,
        is SpatialAction.SetTurntablePitch -> SpatialActionCategory.POSE

        SpatialAction.ToggleSectionCut,
        is SpatialAction.SetSectionCut,
        is SpatialAction.SetSectionAxis,
        is SpatialAction.SetSectionDepth -> SpatialActionCategory.SECTION

        is SpatialAction.SyncDetectedSurface,
        is SpatialAction.SyncSurfaceProbeOutcome,
        is SpatialAction.SetSurfaceProbeConfig,
        SpatialAction.RequestSurfaceScan,
        SpatialAction.SurfaceLost,
        SpatialAction.SurfacePermissionLost,
        is SpatialAction.UpdateSurfacePermissionState,
        is SpatialAction.SelectSurfaceCandidate,
        is SpatialAction.UpdateViewerPose,
        is SpatialAction.SnapToSurface,
        SpatialAction.FloatInStage,
        SpatialAction.ToggleSurfacePlacement -> SpatialActionCategory.SURFACE

        is SpatialAction.ExecuteCopilotPlan,
        is SpatialAction.ProposeCopilotPlan,
        SpatialAction.ConfirmCopilotProposal,
        SpatialAction.DismissCopilotProposal,
        is SpatialAction.SetGeometryCaseOverrides -> SpatialActionCategory.PROPOSAL

        SpatialAction.ToggleAudioMute,
        is SpatialAction.SetAudioMuted,
        SpatialAction.ToggleAmbientAudio,
        is SpatialAction.SetAmbientAudio,
        is SpatialAction.TriggerAudioTestCue -> SpatialActionCategory.AUDIO

        SpatialAction.RequestSignOffExport,
        is SpatialAction.CompleteSignOffExport,
        is SpatialAction.FailSignOffExport,
        SpatialAction.DismissSignOffCard -> SpatialActionCategory.EXPORT

        SpatialAction.ResetWorkspace -> SpatialActionCategory.LIFECYCLE
    }

    fun changesGeometryOrPose(action: SpatialAction): Boolean = when (classify(action)) {
        SpatialActionCategory.GEOMETRY,
        SpatialActionCategory.POSE -> true
        SpatialActionCategory.SECTION,
        SpatialActionCategory.SURFACE,
        SpatialActionCategory.PROPOSAL,
        SpatialActionCategory.OVERLAY,
        SpatialActionCategory.AUDIO,
        SpatialActionCategory.EXPORT,
        SpatialActionCategory.LIFECYCLE -> false
    }

    fun invalidatesAppliedPlan(action: SpatialAction): Boolean = when (classify(action)) {
        SpatialActionCategory.GEOMETRY,
        SpatialActionCategory.POSE,
        SpatialActionCategory.SECTION,
        SpatialActionCategory.SURFACE -> true
        SpatialActionCategory.PROPOSAL -> when (action) {
            is SpatialAction.ExecuteCopilotPlan,
            is SpatialAction.SetGeometryCaseOverrides -> true
            else -> false
        }
        SpatialActionCategory.OVERLAY,
        SpatialActionCategory.AUDIO,
        SpatialActionCategory.EXPORT,
        SpatialActionCategory.LIFECYCLE -> action is SpatialAction.ResetWorkspace
    }

    /**
     * What the exported file lists as requests: what somebody asked for. What the headset reports by itself is no request, and where the
     * head is goes in no journal: `VIEWER_POSE(0.431, -1.262, true)` filled the file and pushed the real requests out.
     */
    fun recordsRequest(action: SpatialAction): Boolean = when (action) {
        is SpatialAction.UpdateViewerPose,
        is SpatialAction.SyncDetectedSurface,
        is SpatialAction.SyncSurfaceProbeOutcome,
        is SpatialAction.UpdateSurfacePermissionState,
        SpatialAction.SurfaceLost,
        SpatialAction.SurfacePermissionLost -> false
        else -> when (classify(action)) {
            SpatialActionCategory.GEOMETRY,
            SpatialActionCategory.POSE,
            SpatialActionCategory.SECTION,
            SpatialActionCategory.SURFACE -> true
            else -> false
        }
    }
}

/** Frozen context in which a pending proposal was computed (Invariant A1). */
data class ProposalContext(
    val designVariant: DesignVariant,
    val placementMode: SurfacePlacementMode,
    val surfaceId: String,
    val anchorUuid: String?,
    val source: SurfaceSource,
    val widthMeters: Float,
    val depthMeters: Float,
    val centerXMeters: Float,
    val centerZMeters: Float,
    val elevationYMeters: Float,
    val contourXZ: List<SurfaceContourPoint>,
    val scanNonce: Int,
    val permissionState: SurfacePermissionState,
    val activeCaseId: String?,
    val caseOverrideKey: String,
    val turntableYawDeg: Float,
    val turntablePitchDeg: Float,
    val assemblyScale: Float,
    val explodeFactor: Float,
    val isolatedPartIds: List<PartId>,
    val surfaceOffsetXMeters: Float,
    val surfaceOffsetZMeters: Float,
    val sectionCutEnabled: Boolean,
    val sectionAxis: SectionAxis,
    val sectionDepth: Float,
    val manualAvionicsOffsetXMeters: Float,
    val manualAvionicsOffsetYMeters: Float
) {
    companion object {
        fun from(state: SpatialSpecState): ProposalContext {
            val surface = state.detectedSurface
            return ProposalContext(
                designVariant = state.designVariant,
                placementMode = state.surfacePlacementMode,
                surfaceId = surface.surfaceId,
                anchorUuid = surface.anchorUuid,
                source = surface.source,
                widthMeters = surface.widthMeters,
                depthMeters = surface.depthMeters,
                centerXMeters = surface.centerXMeters,
                centerZMeters = surface.centerZMeters,
                elevationYMeters = surface.elevationYMeters,
                contourXZ = surface.contourXZ,
                scanNonce = state.surfaceScanNonce,
                permissionState = state.surfacePermissionState,
                activeCaseId = state.activeGeometryCaseId,
                caseOverrideKey = state.caseOverrides.entries.joinToString(",") { "${it.key}=${it.value}" },
                turntableYawDeg = state.turntableYawDeg,
                turntablePitchDeg = state.turntablePitchDeg,
                assemblyScale = state.assemblyScale,
                explodeFactor = state.explodeFactor,
                isolatedPartIds = state.isolatedPartIds,
                surfaceOffsetXMeters = state.surfaceOffsetXMeters,
                surfaceOffsetZMeters = state.surfaceOffsetZMeters,
                sectionCutEnabled = state.sectionCutEnabled,
                sectionAxis = state.sectionAxis,
                sectionDepth = state.sectionDepth,
                manualAvionicsOffsetXMeters = state.manualAvionicsOffsetXMeters,
                manualAvionicsOffsetYMeters = state.manualAvionicsOffsetYMeters
            )
        }
    }
}
