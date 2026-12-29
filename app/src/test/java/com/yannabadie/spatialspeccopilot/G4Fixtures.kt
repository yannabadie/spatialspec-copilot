package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.audio.SpatialAudioCue
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceProbeConfig
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource

enum class G4PlacementClass { GUARDED, SEATING, ENVIRONMENT, OTHER }

internal object G4Fixtures {
    fun realLiving(): DetectedHorizontalSurface {
        val points = listOf(
            -0.6613929f to -0.6665172f, -0.65765405f to -0.72465867f, -0.61366844f to -0.83760005f,
            -0.5235591f to -0.9402383f, -0.46254158f to -0.9858025f, -0.31464338f to -1.06111f,
            -0.13938689f to -1.1119757f, -0.044891596f to -1.1271751f, 0.15039682f to -1.1359122f,
            0.3438095f to -1.1154971f, 0.43598676f to -1.0946889f, 0.60403347f to -1.0335102f,
            0.6775503f to -0.9939303f, 0.7419964f to -0.9494441f, 0.840592f to -0.8481609f,
            0.89366996f to -0.73598593f, 0.8987634f to -0.61970824f, 0.882774f to -0.56238264f,
            0.8205453f to -0.4600088f, 0.8037933f to -0.4405052f, 0.7646673f to -0.4041292f,
            0.63404226f to -0.31828254f, 0.55575264f to -0.2832567f, 0.4708879f to -0.25452918f,
            0.2860005f to -0.2171914f, 0.09072733f to -0.20891422f, -0.006999016f to -0.21505636f,
            -0.1948762f to -0.24967808f, -0.3629229f to -0.31085628f, -0.43613982f to -0.3502614f,
            -0.5555208f to -0.44377154f, -0.632087f to -0.55139273f
        ).map { SurfaceContourPoint(it.first, it.second) }
        return DetectedHorizontalSurface(
            surfaceId = "PICO-MESH-REAL",
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 0.54235166f,
            centerXMeters = 0.12055534f,
            centerZMeters = -0.6722399f,
            widthMeters = 1.5638965f,
            depthMeters = 0.9273446f,
            anchorUuid = "real",
            source = SurfaceSource.MESH_ANCHOR,
            contourXZ = points
        )
    }

    fun livingInitial(living: DetectedHorizontalSurface = realLiving()) = SpatialSpecState(
        designVariant = DesignVariant.REV_A_BASELINE,
        selectedPartId = PartId.AVIONICS_BAY,
        detectedSurface = living,
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
        surfaceCandidates = listOf(living),
        selectedSurfaceCandidateId = living.surfaceId,
        surfaceCapabilities = G3Fixtures.caps(),
        surfacePermissionState = SurfacePermissionState.GRANTED,
        surfaceViewerPoseAvailable = true,
        surfaceViewerX = 0f,
        surfaceViewerZ = -0.25599998f
    )

    fun livingSeated(): SpatialSpecState {
        val living = realLiving()
        return SpatialSpecReducer.reduce(livingInitial(living), SpatialAction.SnapToSurface(living))
    }

    fun bedroomSeated(): SpatialSpecState {
        val t = G3Fixtures.table(0.31772348f, 0.31772184f, cx = -0.02f, cz = -1.45f, contour = true, id = "PICO-MESH-BED")
        val base = G3Fixtures.seated(t).copy(surfaceViewerX = 0f, surfaceViewerZ = -0.08f)
        return SpatialSpecReducer.reduce(base, SpatialAction.SnapToSurface(t))
    }

    fun overflow(s: SpatialSpecState): Float = TableFitPlanner.projectedOffsetOverflow(
        s.detectedSurface,
        TableFitPlanner.projectedFootprint(s),
        s.effectiveSurfaceOffsetXMeters,
        s.effectiveSurfaceOffsetZMeters
    )

    fun fits(s: SpatialSpecState): Boolean = TableFitPlanner.fitsAt(s)

    fun sameGeometry(a: SpatialSpecState, b: SpatialSpecState): Boolean =
        a.assemblyScale == b.assemblyScale && a.explodeFactor == b.explodeFactor &&
            a.turntableYawDeg == b.turntableYawDeg && a.turntablePitchDeg == b.turntablePitchDeg &&
            a.isolatedPartIds == b.isolatedPartIds && a.designVariant == b.designVariant &&
            a.activeGeometryCaseId == b.activeGeometryCaseId && a.sectionCutEnabled == b.sectionCutEnabled &&
            a.sectionAxis == b.sectionAxis && a.sectionDepth == b.sectionDepth &&
            a.surfaceOffsetXMeters == b.surfaceOffsetXMeters && a.surfaceOffsetZMeters == b.surfaceOffsetZMeters &&
            a.surfacePlacementMode == b.surfacePlacementMode && a.detectedSurface == b.detectedSurface &&
            a.manualAvionicsOffsetXMeters == b.manualAvionicsOffsetXMeters &&
            a.manualAvionicsOffsetYMeters == b.manualAvionicsOffsetYMeters

    fun describe(s: SpatialSpecState): String =
        "scale=${s.assemblyScale} explode=${s.explodeFactor} yaw=${s.turntableYawDeg} pitch=${s.turntablePitchDeg} " +
            "offset=(${s.surfaceOffsetXMeters},${s.surfaceOffsetZMeters}) iso=${s.isolatedPartIds} " +
            "section=${s.sectionCutEnabled}/${s.sectionAxis}/${s.sectionDepth} fits=${fits(s)} " +
            "overflow=${overflow(s)} refusal=${s.tableFitRefusalMessage}"

    /** Seven required starting states of property P. */
    fun propertyStates(): List<Pair<String, SpatialSpecState>> {
        val living = livingSeated()
        val livingAlpha = G3Fixtures.confirmProposal(living, "diagnose case ALPHA")
        val livingBeta = G3Fixtures.confirmProposal(livingAlpha, "diagnose case BETA")
        val bedroom = bedroomSeated()
        val bedroomAlpha = G3Fixtures.confirmProposal(bedroom)
        val t405 = G3Fixtures.table(0.65f, 0.405f, cx = 0f, cz = -0.4f, contour = false)
        val seated405 = SpatialSpecReducer.reduce(
            G3Fixtures.seated(t405).copy(surfaceViewerPoseAvailable = false),
            SpatialAction.SnapToSurface(t405)
        )
        val t31 = G3Fixtures.table(0.65f, 0.31f, cx = 0f, cz = 0f, contour = false)
        val seated31 = SpatialSpecReducer.reduce(
            G3Fixtures.seated(t31).copy(surfaceViewerPoseAvailable = false, turntableYawDeg = 0f),
            SpatialAction.SnapToSurface(t31)
        )
        return listOf(
            "living@native" to living,
            "living+ALPHA" to livingAlpha,
            "living+ALPHA+BETA" to livingBeta,
            "bedroom@seat" to bedroom,
            "bedroom+ALPHA" to bedroomAlpha,
            "table065x0405@seat" to seated405,
            "table065x031@yaw0" to seated31
        )
    }

    data class RepresentativeAction(val action: SpatialAction, val placement: G4PlacementClass)

    /** Every SpatialAction subtype, with representative parameters and its D1 placement class. */
    fun representativeActions(state: SpatialSpecState): List<RepresentativeAction> {
        val client = OfflineGeometryCopilotClient()
        val plan = client.evaluate(
            SpatialCopilotRequest.fromState(state, "", CopilotScenarioId.FULL_CLEARANCE_AUDIT)
        ).toExecutableAction()
        val diagnosis = client.evaluate(SpatialCopilotRequest.fromState(state, "diagnose case ALPHA"))
        val proposal = diagnosis.computedProposal!!.let { p ->
            SpatialAction.ProposeCopilotPlan(p, diagnosis.caseSpec!!, diagnosis.caseOverrides)
        }
        val brief = EngineeringSignOffExporter().generateBrief(state)
        val surface = state.detectedSurface
        fun g(a: SpatialAction) = RepresentativeAction(a, G4PlacementClass.GUARDED)
        fun s(a: SpatialAction) = RepresentativeAction(a, G4PlacementClass.SEATING)
        fun e(a: SpatialAction) = RepresentativeAction(a, G4PlacementClass.ENVIRONMENT)
        fun o(a: SpatialAction) = RepresentativeAction(a, G4PlacementClass.OTHER)
        return listOf(
            g(SpatialAction.SetExplodeFactor(if (state.explodeFactor < 0.5f) 0.45f else 0.15f)),
            g(SpatialAction.ToggleExplodedView),
            g(SpatialAction.SetTurntableYaw(-25f)),
            g(SpatialAction.RotateTurntable(-5f)),
            g(SpatialAction.SetTurntablePitch(3f)),
            g(SpatialAction.ManipulateOrbit(4f, 2f)),
            g(SpatialAction.SetAssemblyScale(if (state.assemblyScale > 1.01f) 0.9f else 1.02f)),
            g(SpatialAction.ScaleAssemblyBy(0.95f)),
            g(SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED)),
            g(SpatialAction.ToggleDesignVariant),
            g(SpatialAction.SetSectionCut(true, SectionAxis.Y_AXIAL, 0.5f)),
            g(SpatialAction.ToggleSectionCut),
            g(SpatialAction.SetSectionAxis(SectionAxis.Z_FORE_AFT)),
            g(SpatialAction.SetSectionDepth(0.6f)),
            g(SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY))),
            g(SpatialAction.SetIsolation(emptyList())),
            g(SpatialAction.TranslateOnSurface(0.002f, 0f)),
            g(SpatialAction.SetSurfaceOffset(0.002f, 0f)),
            g(SpatialAction.ManuallyMoveAvionics(0.001f, 0f)),
            g(SpatialAction.SetGeometryCaseOverrides(mapOf("target_margin_mm" to 3f))),
            g(plan),
            RepresentativeAction(
                SpatialAction.ExecuteCopilotPlan(
                    intentId = "INT-CUSTOM-SCALE",
                    scenarioId = CopilotScenarioId.NOMINAL_STAGE_RESET,
                    providerId = "test",
                    userPrompt = "scale 1.65",
                    headline = "Custom scale",
                    rationale = "scale step",
                    steps = listOf(SpatialAction.SetAssemblyScale(1.65f))
                ),
                G4PlacementClass.GUARDED
            ),
            s(SpatialAction.SnapToSurface(surface)),
            s(SpatialAction.SnapToSurface(null)),
            s(SpatialAction.SelectSurfaceCandidate(surface.surfaceId)),
            s(SpatialAction.FloatInStage),
            s(SpatialAction.ToggleSurfacePlacement),
            s(SpatialAction.ResetWorkspace),
            s(SpatialAction.UpdateViewerPose(state.surfaceViewerX + 0.01f, state.surfaceViewerZ)),
            s(SpatialAction.UpdateViewerPose(state.surfaceViewerX, state.surfaceViewerZ, poseAvailable = false)),
            e(SpatialAction.SyncDetectedSurface(surface.copy(anchorUuid = (surface.anchorUuid ?: "x") + "-2"))),
            e(
                SpatialAction.SyncSurfaceProbeOutcome(
                    capabilities = G3Fixtures.caps(),
                    surface = surface,
                    fallbackReason = null,
                    discoveryState = SurfaceDiscoveryState.TABLE_READY,
                    tableCandidates = listOf(surface),
                    rejectedTableDistanceMeters = null,
                    farTable = null
                )
            ),
            e(SpatialAction.SetSurfaceProbeConfig(SurfaceProbeConfig.BOTH, rescan = true)),
            e(SpatialAction.SetSurfaceProbeConfig(SurfaceProbeConfig.BOTH, rescan = false)),
            e(SpatialAction.RequestSurfaceScan),
            e(SpatialAction.SurfaceLost),
            e(SpatialAction.SurfacePermissionLost),
            e(SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.DENIED)),
            o(SpatialAction.SelectPart(PartId.CORE_MANIFOLD)),
            o(SpatialAction.ToggleClearanceZones),
            o(SpatialAction.SetClearanceZones(true)),
            o(SpatialAction.ToggleMeasurementPins),
            o(SpatialAction.SetMeasurementPins(true)),
            g(SpatialAction.FocusTightestClearance),
            o(proposal),
            g(SpatialAction.ConfirmCopilotProposal),
            o(SpatialAction.DismissCopilotProposal),
            o(SpatialAction.ReportUnrecognizedPrompt("unknown")),
            o(SpatialAction.DismissOnboarding),
            o(SpatialAction.ShowOnboarding),
            o(SpatialAction.SyncMeshLoadStatus(setOf(PartId.AVIONICS_BAY))),
            o(SpatialAction.UpdateHoverFocus(PartId.CORE_MANIFOLD)),
            o(SpatialAction.UpdateSurfaceCandidateHover(surface.surfaceId)),
            o(SpatialAction.ToggleInspectorDetails),
            o(SpatialAction.ToggleAdvancedDrawer),
            o(SpatialAction.SetEngineerTools(!state.engineerTools)),
            o(SpatialAction.SetSpatialDragMode(com.yannabadie.spatialspeccopilot.scene.SpatialDragMode.SURFACE_SLIDE)),
            o(SpatialAction.ToggleAudioMute),
            o(SpatialAction.SetAudioMuted(true)),
            o(SpatialAction.ToggleAmbientAudio),
            o(SpatialAction.SetAmbientAudio(false)),
            o(SpatialAction.TriggerAudioTestCue(SpatialAudioCue.PART_TAP)),
            o(SpatialAction.RequestSignOffExport),
            o(SpatialAction.CompleteSignOffExport(brief)),
            o(SpatialAction.FailSignOffExport("Engineering Sign-Off file write failed; previous export kept.")),
            o(SpatialAction.DismissSignOffCard)
        )
    }
}
