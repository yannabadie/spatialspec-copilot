package com.yannabadie.spatialspeccopilot.content

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.ModelFormat
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.ecs.simulation.CollisionFilter
import com.pico.spatial.core.ecs.simulation.CollisionInfoDetailLevel
import com.pico.spatial.core.ecs.simulation.CollisionResponseMode
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.foundation.gesture.detectSpatialScaleGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.yannabadie.spatialspeccopilot.BuildConfig
import com.yannabadie.spatialspeccopilot.audio.AndroidPicoSpatialSoundEngine
import com.yannabadie.spatialspeccopilot.audio.SpatialAudioController
import com.yannabadie.spatialspeccopilot.copilot.CopilotPlannerFactory
import com.yannabadie.spatialspeccopilot.copilot.SpatialCommandCallbacks
import com.yannabadie.spatialspeccopilot.copilot.attachSpatialCommandAutomation
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.AssemblyPartSpec
import com.yannabadie.spatialspeccopilot.model.AssetProbe
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.MeasurementPinSpec
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.PartMeshMode
import com.yannabadie.spatialspeccopilot.model.PrimitiveKind
import com.yannabadie.spatialspeccopilot.model.RgbaColor
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.contourTone
import com.yannabadie.spatialspeccopilot.model.SeatedViewHintPolicy
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.UsdzAssetCatalog
import com.yannabadie.spatialspeccopilot.model.UsdzPartAssetSpec
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.PicoSdkSpatialSurfaceProvider
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SceneSurfacePlacementController
import com.yannabadie.spatialspeccopilot.scene.SpatialDragMode
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfaceProbeConfig
import com.yannabadie.spatialspeccopilot.scene.ViewerPoseTracker
import com.yannabadie.spatialspeccopilot.scene.toSpatialInputModality
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG_STAGE = "SpatialSpecStage"
private const val ATTACHMENT_HEADER = "stage_header"
private const val ATTACHMENT_ONBOARDING = "onboarding_banner"
private const val ATTACHMENT_SIGNOFF_CARD = "signoff_confirmation_card"
private const val ATTACHMENT_GAZE_BAR = "gaze_surface_bar"
private const val ATTACHMENT_INSPECTOR = "inspector_panel"
private const val ATTACHMENT_COPILOT = "copilot_panel"
private const val ATTACHMENT_PIN_AVN = "pin_avn_callout"
private const val ATTACHMENT_PIN_OPT = "pin_opt_callout"
private const val ATTACHMENT_SEATED_HINT = "seated_hint_card"

internal object SpatialGestureMapper {
    fun mapDragToOrbitDeg(dx: Float, dy: Float): Pair<Float, Float> {
        if (!dx.isFinite() || !dy.isFinite()) return 0f to 0f
        val magnitude = max(abs(dx), abs(dy))
        if (magnitude < 0.0004f) return 0f to 0f
        val gain = if (magnitude <= 1.2f) 165.0f else 0.18f
        val deltaYaw = (dx * gain).coerceIn(-22.0f, 22.0f)
        val deltaPitch = (-dy * gain * 0.65f).coerceIn(-14.0f, 14.0f)
        return deltaYaw to deltaPitch
    }

    fun mapDragToSurfaceMeters(dx: Float, dy: Float, dz: Float): Pair<Float, Float> {
        if (!dx.isFinite() || !dy.isFinite() || !dz.isFinite()) return 0f to 0f
        val magnitude = max(abs(dx), max(abs(dy), abs(dz)))
        if (magnitude < 0.0004f) return 0f to 0f
        val scale = if (magnitude <= 1.2f) 0.85f else 0.0012f
        val effectiveZ = if (abs(dz) >= abs(dy) * 0.45f) dz else -dy
        val deltaX = (dx * scale).coerceIn(-0.08f, 0.08f)
        val deltaZ = (effectiveZ * scale).coerceIn(-0.08f, 0.08f)
        return deltaX to deltaZ
    }
}

private class PartNodeRig(
    val partId: PartId,
    val rootNode: Entity,
    val primaryMaterial: PhysicallyBasedMaterial?,
    val meshMode: PartMeshMode,
    val clearanceShell: ModelEntity,
    val clearanceMaterial: UnlitMaterial
)

private class SectionPlaneRig(
    val rootNode: Entity
)

private class Pin3dRig(
    val pinId: String,
    val rootNode: Entity,
    val anchorBeacon: ModelEntity,
    val tipBeacon: ModelEntity,
    val stalkEntity: ModelEntity,
    val beaconMaterial: UnlitMaterial
)

private class TabletopSurfaceRig(
    val rootNode: Entity,
    val deckScaleNode: Entity,
    val magneticReticleNode: Entity,
    val reticleMaterial: UnlitMaterial,
    val borderMaterial: Material,
    val contourRig: ContourLineRig
)

private class ContourLineRig(
    val root: Entity,
    val material: Material,
    val segments: List<ModelEntity>
)

private class SceneRigHolder {
    var stageRoot: Entity? = null
    var viewContent: SpatialViewContent? = null
    var assemblyPivot: Entity? = null
    var headerEntity: Entity? = null
    var onboardingEntity: Entity? = null
    var signOffCardEntity: Entity? = null
    var seatedHintEntity: Entity? = null
    var gazeBarEntity: Entity? = null
    var inspectorEntity: Entity? = null
    var copilotEntity: Entity? = null
    var selectionReticle: ModelEntity? = null
    var gazeFocusHalo: ModelEntity? = null
    var sectionPlaneRig: SectionPlaneRig? = null
    var tabletopSurfaceRig: TabletopSurfaceRig? = null
    var guidanceArrowRig: ContourLineRig? = null
    val partRigs: MutableMap<PartId, PartNodeRig> = mutableMapOf()
    val pinRigs: MutableMap<String, Pin3dRig> = mutableMapOf()
    val pinCalloutEntities: MutableMap<String, Entity> = mutableMapOf()
    val entityIdToPart: MutableMap<Long, PartId> = mutableMapOf()
    val tabletopEntityIds: MutableSet<Long> = mutableSetOf()
    val surfaceCandidateMarkers: MutableList<SurfaceCandidateMarker> = mutableListOf()
    val candidateMarkerSurfaceIds: MutableMap<Long, String> = mutableMapOf()
    var isInitialized: Boolean = false
}

private data class SurfaceCandidateMarker(
    val entity: ModelEntity,
    val material: UnlitMaterial,
    val contourRig: ContourLineRig
)

private class AndroidUsdzAssetProbe(private val assetManager: AssetManager) : AssetProbe {
    override fun isReadableUsdz(relativePath: String): Boolean =
        try {
            assetManager.open(relativePath).use { stream ->
                val header = ByteArray(4)
                val read = stream.read(header)
                UsdzAssetCatalog.isValidUsdzHeader(header, read)
            }
        } catch (_: Throwable) {
            false
        }
}

@Composable
fun HomeStage(
    copilotClient: SpatialCopilotClient? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    var debugGeminiConsent by remember(context) {
        mutableStateOf(CopilotPlannerFactory.loadConsent(context))
    }
    val debugRelayTokenPresent = CopilotPlannerFactory.relayTokenPresent(context)
    val planner = copilotClient ?: remember(context, debugGeminiConsent) {
        CopilotPlannerFactory.createPlanner(context, debugGeminiConsent)
    }
    var specState by remember { mutableStateOf(SpatialSpecState()) }
    var autoSnapAfterProbe by remember { mutableStateOf(false) }
    var isPlanning by remember { mutableStateOf(false) }
    var copilotJob by remember { mutableStateOf<Job?>(null) }
    var isScaleGestureActive by remember { mutableStateOf(false) }
    var viewerEyeY by remember { mutableStateOf(1.64f) }
    var viewerX by remember { mutableStateOf(0f) }
    var viewerZ by remember { mutableStateOf(0f) }
    var viewerPoseKnown by remember { mutableStateOf(false) }
    var hmdRestartNonce by remember { mutableStateOf(0) }
    var needsHmdRestartOnResume by remember { mutableStateOf(false) }
    var seatedHintDismissed by remember { mutableStateOf(false) }
    val rigHolder = remember { SceneRigHolder() }
    val hmdTrackingProvider = remember { HMDTrackingProvider() }
    val viewerPoseTracker = remember { ViewerPoseTracker() }
    val surfaceProvider = remember(context) {
        PicoSdkSpatialSurfaceProvider(
            context = context,
            stageRootProvider = { rigHolder.stageRoot },
            viewerPoseTracker = viewerPoseTracker
        )
    }
    val surfaceController = remember(surfaceProvider) {
        SceneSurfacePlacementController(surfaceProvider)
    }
    val soundEngine = remember(context) {
        AndroidPicoSpatialSoundEngine(context)
    }
    val audioController = remember(soundEngine) {
        SpatialAudioController(engine = soundEngine)
    }
    val signOffExporter = remember { EngineeringSignOffExporter() }
    val defaultPreviewSignOff = remember(signOffExporter) {
        signOffExporter.generateBrief(SpatialSpecState())
    }

    DisposableEffect(lifecycleOwner, audioController, hmdTrackingProvider) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> audioController.onLifecyclePause()
                Lifecycle.Event.ON_STOP -> {
                    audioController.onLifecyclePause()
                    // Real background/sleep: invalidate the pose and restart tracking on resume.
                    // (Permission dialogs only pause, they must not restart/invalidate the HMD stream.)
                    needsHmdRestartOnResume = true
                    viewerPoseKnown = false
                    viewerPoseTracker.poseAvailable = false
                }
                Lifecycle.Event.ON_RESUME -> {
                    audioController.onLifecycleResume()
                    if (needsHmdRestartOnResume) {
                        needsHmdRestartOnResume = false
                        hmdRestartNonce += 1
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audioController.release()
        }
    }

    DisposableEffect(hmdTrackingProvider) {
        onDispose {
            viewerPoseKnown = false
            viewerPoseTracker.poseAvailable = false
            runCatching { hmdTrackingProvider.stop() }
        }
    }

    val dispatch: (SpatialAction) -> Unit = { action ->
        if (action == SpatialAction.ResetWorkspace) copilotJob?.cancel()
        val previous = specState
        val effectiveAction: SpatialAction = if (action is SpatialAction.RequestSignOffExport) {
            val stateWithExportOp = previous.copy(
                dslCommandLog = previous.dslCommandLog + SpatialAction.RequestSignOffExport.toDslString()
            )
            val brief = runCatching {
                val receipt = signOffExporter.exportToFilesDir(stateWithExportOp, context.filesDir)
                Log.i(
                    TAG_STAGE,
                    "Exported Engineering Sign-Off Brief -> ${receipt.relativePath} " +
                        "(${receipt.bytesWritten} bytes, ${receipt.brief.activeRevisionShortCode}, " +
                        "${receipt.brief.complianceStatus}, ${receipt.brief.copilotMode}, " +
                        "${receipt.brief.dslEntryCount} DSL ops)"
                )
                receipt.brief
            }.getOrElse { err ->
                Log.w(TAG_STAGE, "Engineering Sign-Off file write failed: ${err.message}")
                signOffExporter.generateBrief(stateWithExportOp)
            }
            SpatialAction.CompleteSignOffExport(brief)
        } else {
            action
        }
        val next = SpatialSpecReducer.reduce(previous, effectiveAction)
        if (effectiveAction == SpatialAction.SurfaceLost) {
            Log.i(
                TAG_STAGE,
                "SURFACE_LOST surfaceId=${previous.detectedSurface.surfaceId} " +
                    "discovery=${next.surfaceDiscoveryState.name}"
            )
        }
        if (effectiveAction is SpatialAction.ProposeCopilotPlan ||
            effectiveAction == SpatialAction.ConfirmCopilotProposal ||
            effectiveAction == SpatialAction.DismissCopilotProposal
        ) {
            val proposal = when (effectiveAction) {
                is SpatialAction.ProposeCopilotPlan -> effectiveAction.proposal
                else -> previous.pendingProposal
            }
            val decision = when {
                effectiveAction is SpatialAction.ProposeCopilotPlan -> "PROPOSED"
                effectiveAction == SpatialAction.ConfirmCopilotProposal &&
                    previous.pendingProposal?.status == com.yannabadie.spatialspeccopilot.model.DiagnosisStatus.INFEASIBLE -> "INFEASIBLE"
                effectiveAction == SpatialAction.ConfirmCopilotProposal -> "APPLIED"
                previous.pendingProposal?.status == com.yannabadie.spatialspeccopilot.model.DiagnosisStatus.INFEASIBLE -> "INFEASIBLE"
                else -> "DISMISSED"
            }
            Log.i(
                TAG_STAGE,
                "DIAGNOSIS action=${effectiveAction.toDslString()} decision=$decision " +
                    "source=RULE_BASED_OFFLINE caseId=${proposal?.caseId ?: next.activeGeometryCaseId ?: "none"} " +
                    "status=${proposal?.status?.name ?: "none"} inputHash=${proposal?.inputHash ?: "none"} " +
                    "bestAchievable=${proposal?.bestAchievableMarginMm?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "n/a"} " +
                    "shortfall=${proposal?.shortfallMm?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "n/a"} " +
                    "limitingRule=${proposal?.limitingRule ?: "n/a"} " +
                    "activeCase=${next.activeGeometryCaseId ?: "none"} pending=${next.pendingProposal != null}"
            )
        }
        if (effectiveAction is SpatialAction.ManuallyMoveAvionics ||
            effectiveAction is SpatialAction.SetAssemblyScale ||
            effectiveAction is SpatialAction.ScaleAssemblyBy ||
            effectiveAction is SpatialAction.SetExplodeFactor ||
            effectiveAction == SpatialAction.ToggleExplodedView ||
            effectiveAction is SpatialAction.SetDesignVariant ||
            effectiveAction == SpatialAction.ToggleDesignVariant
        ) {
            val fit = next.tableFit
            Log.i(
                TAG_STAGE,
                "LEVER action=${effectiveAction.toDslString()} manualAvn=(" +
                    "${next.manualAvionicsOffsetXMeters},${next.manualAvionicsOffsetYMeters}) " +
                    "scale=${next.assemblyScale} explode=${next.explodeFactor} variant=${next.designVariant.name} " +
                    "liveAvnCoreMargin=${next.liveClearances.avnCore.marginMm} " +
                    "liveOptAvnMargin=${next.liveClearances.optAvn.marginMm} " +
                    "fit=${fit?.fits} contourOverflow=${fit?.contourOverflowMeters} " +
                    "headline=\"${next.copilotHeadline}\" advisory=\"${next.copilotAdvisory}\""
            )
        }
        if (effectiveAction is SpatialAction.SnapToSurface ||
            effectiveAction is SpatialAction.SyncSurfaceProbeOutcome ||
            effectiveAction == SpatialAction.SurfaceLost ||
            (effectiveAction is SpatialAction.UpdateViewerPose &&
                previous.surfaceFarTable != null && next.surfaceFarTable == null)
        ) {
            Log.i(
                TAG_STAGE,
                "SURFACE_STATE mode=${next.surfacePlacementMode.name} source=${next.detectedSurface.source.name} " +
                    "surfaceId=${next.detectedSurface.surfaceId} tableY=${next.detectedSurface.elevationYMeters} " +
                    "center=(${next.detectedSurface.centerXMeters},${next.detectedSurface.centerZMeters}) " +
                "size=(${next.detectedSurface.widthMeters},${next.detectedSurface.depthMeters}) " +
                    "pivotY=${next.effectivePivotMeters.y} assemblyScale=${next.assemblyScale} " +
                    "discovery=${next.surfaceDiscoveryState.name} candidates=${next.surfaceCandidates.size} " +
                    "selectedCandidate=${next.selectedSurfaceCandidateId ?: "none"} " +
                    "rejectedTableDistance=${next.surfaceRejectedTableDistanceMeters ?: "n/a"} " +
                    "farTable=${next.surfaceFarTable?.surfaceId ?: "none"} " +
                    "guidanceDistance=${next.surfaceGuidanceDistanceMeters ?: "n/a"} " +
                    "guidanceAzimuth=${next.surfaceGuidanceAzimuthDeg ?: "n/a"} " +
                    "guidance=${next.surfaceGuidanceText ?: "none"} " +
                    "viewer=(${next.surfaceViewerX},${next.surfaceViewerZ}) poseAvailable=${next.surfaceViewerPoseAvailable} " +
                    "contourPoints=${next.detectedSurface.contourXZ.size} " +
                    "permission=${next.surfacePermissionState.name} fallbackReason=${next.surfaceFallbackReason ?: "NONE"}"
            )
        }
        specState = next
        audioController.onActionApplied(
            previousState = previous,
            nextState = next,
            action = effectiveAction
        )
    }

    val hasSpatialPermissionNow: () -> Boolean = {
        ContextCompat.checkSelfPermission(
            context,
            SceneSurfaceCatalog.PERMISSION_SPATIAL_DATA
        ) == PackageManager.PERMISSION_GRANTED
    }
    val scenePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            dispatch(SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.GRANTED))
        } else {
            autoSnapAfterProbe = false
            dispatch(SpatialAction.SurfacePermissionLost)
        }
    }
    val requestScenePermission: () -> Unit = {
        autoSnapAfterProbe = true
        scenePermissionLauncher.launch(SceneSurfaceCatalog.PERMISSION_SPATIAL_DATA)
    }
    val requestSnapSurface: () -> Unit = {
        when {
            !hasSpatialPermissionNow() -> {
                autoSnapAfterProbe = true
                dispatch(SpatialAction.SurfacePermissionLost)
                scenePermissionLauncher.launch(SceneSurfaceCatalog.PERMISSION_SPATIAL_DATA)
            }
            specState.detectedSurface.isDetected || specState.surfaceCandidates.isNotEmpty() -> {
                dispatch(SpatialAction.SnapToSurface())
            }
            else -> {
                autoSnapAfterProbe = true
                dispatch(SpatialAction.RequestSurfaceScan)
            }
        }
    }
    val requestRescan: () -> Unit = {
        if (!hasSpatialPermissionNow()) {
            autoSnapAfterProbe = true
            dispatch(SpatialAction.SurfacePermissionLost)
            scenePermissionLauncher.launch(SceneSurfaceCatalog.PERMISSION_SPATIAL_DATA)
        } else {
            autoSnapAfterProbe = true
            dispatch(SpatialAction.RequestSurfaceScan)
        }
    }

    LaunchedEffect(surfaceController, specState.surfaceProbeConfig, specState.surfaceScanNonce) {
        surfaceProvider.probeConfig = specState.surfaceProbeConfig
        val outcome = surfaceController.resolveHorizontalSurface()
        dispatch(
            SpatialAction.SyncSurfaceProbeOutcome(
                capabilities = outcome.capabilities,
                surface = outcome.surface,
                fallbackReason = outcome.fallbackReason,
                discoveryState = outcome.discoveryState,
                tableCandidates = outcome.tableCandidates,
                rejectedTableDistanceMeters = outcome.rejectedTableDistanceMeters,
                farTable = outcome.farTable
            )
        )
        val shouldAutoSnap = autoSnapAfterProbe ||
            (outcome.surface.isDetected && outcome.discoveryState == SurfaceDiscoveryState.TABLE_READY)
        if (shouldAutoSnap) {
            autoSnapAfterProbe = false
            dispatch(SpatialAction.SnapToSurface(outcome.surface))
        }
    }

    LaunchedEffect(
        surfaceProvider,
        specState.isSurfaceLocked,
        specState.detectedSurface.surfaceId,
        specState.detectedSurface.source,
        specState.surfacePermissionState
    ) {
        if (!specState.isSurfaceLocked || !specState.detectedSurface.isDetected) {
            return@LaunchedEffect
        }
        val uuid = specState.detectedSurface.anchorUuid ?: return@LaunchedEffect
        val source = specState.detectedSurface.source
        val surfaceId = specState.detectedSurface.surfaceId
        while (isActive) {
            delay(5_000L)
            val present = runCatching {
                surfaceProvider.verifyAnchorPresent(uuid, source)
            }.getOrDefault(true)
            if (!present) {
                if (specState.isSurfaceLocked && specState.detectedSurface.surfaceId == surfaceId) {
                    if (!hasSpatialPermissionNow()) {
                        Log.i(TAG_STAGE, "PERMISSION_REVOKED surfaceId=$surfaceId -> PERMISSION_REQUIRED (not TABLE_LOST)")
                        dispatch(SpatialAction.SurfacePermissionLost)
                    } else {
                        dispatch(SpatialAction.SurfaceLost)
                    }
                }
                break
            }
        }
    }

    LaunchedEffect(hmdTrackingProvider, hmdRestartNonce) {
        viewerPoseKnown = false
        viewerPoseTracker.poseAvailable = false
        runCatching { hmdTrackingProvider.stop() }
        if (!specState.surfaceViewerPoseAvailable) {
            // keep reducer aligned with missing pose from the start of each tracking session
        } else {
            dispatch(SpatialAction.UpdateViewerPose(viewerX, viewerZ, false))
        }
        val started = runCatching { hmdTrackingProvider.start() }
        Log.i(
            TAG_STAGE,
            "HMD_PROVIDER started=${started.isSuccess} support=${runCatching { hmdTrackingProvider.supportState.name }.getOrDefault("UNAVAILABLE")} " +
                "state=${runCatching { hmdTrackingProvider.state.name }.getOrDefault("UNAVAILABLE")} restartNonce=$hmdRestartNonce"
        )
        var lastX = Float.NaN
        var lastY = Float.NaN
        var lastZ = Float.NaN
        var poseWasAvailable = false
        try {
            runCatching {
                hmdTrackingProvider.dataFlow.collect { data ->
                    val raw = data.hmdPose.position
                    if (!raw.x.isFinite() || !raw.y.isFinite() || !raw.z.isFinite()) {
                        Log.w(TAG_STAGE, "HMD_POSE invalid sample raw=(${raw.x},${raw.y},${raw.z})")
                        return@collect
                    }
                    val stageRoot = rigHolder.stageRoot
                    val converted = if (stageRoot != null) {
                        runCatching { stageRoot.convertPositionFrom(raw, null) }.getOrNull() ?: raw
                    } else {
                        raw
                    }
                    viewerEyeY = converted.y
                    viewerX = converted.x
                    viewerZ = converted.z
                    viewerPoseKnown = true
                    viewerPoseTracker.contentXMeters = converted.x
                    viewerPoseTracker.contentYMeters = converted.y
                    viewerPoseTracker.contentZMeters = converted.z
                    viewerPoseTracker.poseAvailable = true
                    val moved = lastX.isNaN() ||
                        abs(converted.x - lastX) > 0.01f ||
                        abs(converted.y - lastY) > 0.01f ||
                        abs(converted.z - lastZ) > 0.01f
                    if (!poseWasAvailable || moved) {
                        if (!poseWasAvailable || lastX.isNaN() ||
                            abs(converted.x - lastX) > 0.04f ||
                            abs(converted.y - lastY) > 0.04f ||
                            abs(converted.z - lastZ) > 0.04f
                        ) {
                            Log.i(
                                TAG_STAGE,
                                "HMD_POSE raw=(${String.format(Locale.US, "%.3f,%.3f,%.3f", raw.x, raw.y, raw.z)}) " +
                                    "content=(${String.format(Locale.US, "%.3f,%.3f,%.3f", converted.x, converted.y, converted.z)}) " +
                                    "poseAvailable=true"
                            )
                        }
                        poseWasAvailable = true
                        lastX = converted.x
                        lastY = converted.y
                        lastZ = converted.z
                        dispatch(SpatialAction.UpdateViewerPose(converted.x, converted.z, true))
                    }
                }
            }.onFailure { err ->
                Log.w(TAG_STAGE, "HMD_POSE stream failed: ${err.message}")
            }
        } finally {
            viewerPoseKnown = false
            viewerPoseTracker.poseAvailable = false
            Log.i(
                TAG_STAGE,
                "HMD_POSE unavailable poseAvailable=false · 2.5 m range rule and step-back card auto-hide disabled"
            )
            if (isActive) {
                dispatch(SpatialAction.UpdateViewerPose(viewerX, viewerZ, false))
            }
            runCatching { hmdTrackingProvider.stop() }
        }
    }

    val runCopilotPrompt: (String, CopilotScenarioId?) -> Unit = runPrompt@{ prompt, hint ->
        if (isPlanning || prompt.isBlank()) return@runPrompt
        isPlanning = true
        audioController.onPromptDispatched()
        val request = SpatialCopilotRequest.fromState(specState, prompt, hint)
        copilotJob = coroutineScope.launch {
            try {
                val started = SystemClock.elapsedRealtime()
                val response = planner.generatePlan(request)
                val proposalAction = response.toProposalAction()
                if (response.unrecognized) {
                    dispatch(
                        SpatialAction.ReportUnrecognizedPrompt(
                            prompt = request.prompt,
                            headline = response.headline,
                            advisory = response.rationale
                        )
                    )
                    if (BuildConfig.DEBUG) {
                        Log.i(
                            TAG_STAGE,
                            "Copilot prompt not recognized (no changes): \"${request.prompt.take(120)}\" " +
                                "${SystemClock.elapsedRealtime() - started}ms"
                        )
                    } else {
                        Log.i(TAG_STAGE, "Copilot prompt not recognized (no changes) ${SystemClock.elapsedRealtime() - started}ms")
                    }
                } else if (proposalAction != null) {
                    dispatch(proposalAction)
                    Log.i(
                        TAG_STAGE,
                        "Copilot computed proposal provider=${response.providerId} mode=${response.executionMode.name} " +
                            "case=${proposalAction.proposal.caseId} status=${proposalAction.proposal.status.name} " +
                            "inputHash=${proposalAction.proposal.inputHash} " +
                            "${SystemClock.elapsedRealtime() - started}ms actions=${response.actions.size}"
                    )
                } else {
                    dispatch(response.toExecutableAction())
                    if (BuildConfig.DEBUG) {
                        Log.i(TAG_STAGE, "Copilot outcome ${response.scenarioId.name} ${response.executionMode.name} " +
                            "${SystemClock.elapsedRealtime() - started}ms ${response.actions.size} actions")
                    }
                }
            } finally {
                isPlanning = false
            }
        }
    }

    val runScenario: (CopilotScenarioId) -> Unit = { scenarioId ->
        val preset = planner.presetScenarios.firstOrNull { it.id == scenarioId }
        runCopilotPrompt(preset?.naturalLanguagePrompt.orEmpty(), scenarioId)
    }

    val latestState by rememberUpdatedState(specState)
    val currentDispatch by rememberUpdatedState(dispatch)
    val currentRunPrompt by rememberUpdatedState(runCopilotPrompt)
    val currentRunScenario by rememberUpdatedState(runScenario)

    LaunchedEffect(specState.surfacePermissionState) {
        if (specState.surfacePermissionState != SurfacePermissionState.GRANTED) return@LaunchedEffect
        while (isActive) {
            delay(2_000L)
            if (!hasSpatialPermissionNow()) {
                Log.i(TAG_STAGE, "PERMISSION_REVOKED -> SurfacePermissionLost (permission required, not table lost)")
                currentDispatch(SpatialAction.SurfacePermissionLost)
                break
            }
        }
    }

    DisposableEffect(context) {
        val detach = attachSpatialCommandAutomation(
            context = context,
            callbacks = SpatialCommandCallbacks(
                onPrompt = { prompt, hint -> currentRunPrompt(prompt, hint) },
                onScenario = { scenarioId -> currentRunScenario(scenarioId) },
                onAction = { action -> currentDispatch(action) }
            )
        )
        onDispose { detach() }
    }

    val pins = specState.measurementPins
    val avnPin = pins.first { it.partId == PartId.AVIONICS_BAY }
    val optPin = pins.first { it.partId == PartId.LIDAR_DOME }
    val seatedDownAngleDeg = if (
        viewerPoseKnown &&
        specState.isSurfaceLocked &&
        specState.detectedSurface.isDetected
    ) {
        SeatedViewHintPolicy.downAngleDegrees(
            eyeHeightMeters = viewerEyeY,
            tableTopY = specState.detectedSurface.elevationYMeters,
            viewerXMeters = viewerX,
            viewerZMeters = viewerZ,
            tableCenterXMeters = specState.detectedSurface.centerXMeters,
            tableCenterZMeters = specState.detectedSurface.centerZMeters
        )
    } else {
        0f
    }
    val showSeatedHint = SeatedViewHintPolicy.shouldShow(
        isSeated = specState.isSurfaceLocked,
        isSurfaceDetected = specState.detectedSurface.isDetected,
        dismissed = seatedHintDismissed,
        downAngleDegrees = seatedDownAngleDeg,
        poseAvailable = viewerPoseKnown
    )

    LaunchedEffect(specState.isSurfaceLocked, specState.detectedSurface.surfaceId) {
        seatedHintDismissed = false
    }
    LaunchedEffect(showSeatedHint, rigHolder.isInitialized) {
        rigHolder.seatedHintEntity?.enabled = showSeatedHint
    }

    SpatialView(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(context) {
                detectSpatialPointerEvent(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onEvent = { pointers ->
                        val activePointer = pointers.firstOrNull()
                        if (activePointer != null) {
                            val hoveredPart = resolvePartFromTappedEntity(
                                entity = activePointer.targetedEntity,
                                lookup = rigHolder.entityIdToPart
                            )
                            val hoveredCandidate = resolveSurfaceCandidateId(
                                entity = activePointer.targetedEntity,
                                lookup = rigHolder.candidateMarkerSurfaceIds
                            )
                            val modality = activePointer.kind.toSpatialInputModality()
                            if (hoveredPart != latestState.hoveredPartId ||
                                (hoveredPart != null && modality != latestState.lastInputModality)
                            ) {
                                currentDispatch(
                                    SpatialAction.UpdateHoverFocus(
                                        partId = hoveredPart,
                                        modality = modality
                                    )
                                )
                            }
                            if (hoveredCandidate != latestState.hoveredSurfaceCandidateId) {
                                currentDispatch(SpatialAction.UpdateSurfaceCandidateHover(hoveredCandidate))
                            }
                        }
                        false
                    }
                )
            }
            .pointerInput(context) {
                detectSpatialTapGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onTap = { tapValue ->
                        val modality = tapValue.interactionKind.toSpatialInputModality()
                        val hitPart = resolvePartFromTappedEntity(
                            entity = tapValue.targetEntity,
                            lookup = rigHolder.entityIdToPart
                        )
                        val hitCandidate = resolveSurfaceCandidateId(
                            entity = tapValue.targetEntity,
                            lookup = rigHolder.candidateMarkerSurfaceIds
                        )
                        if (hitPart != null) {
                            seatedHintDismissed = true
                            currentDispatch(SpatialAction.UpdateHoverFocus(hitPart, modality))
                            currentDispatch(SpatialAction.SelectPart(hitPart))
                        } else if (hitCandidate != null) {
                            currentDispatch(SpatialAction.SelectSurfaceCandidate(hitCandidate))
                        } else if (isEntityInSet(tapValue.targetEntity, rigHolder.tabletopEntityIds)) {
                            if (!latestState.isSurfaceLocked) {
                                currentDispatch(SpatialAction.SnapToSurface())
                            } else {
                                currentDispatch(SpatialAction.SetSurfaceOffset(0f, 0f))
                            }
                        }
                    }
                )
            }
            .pointerInput(context) {
                detectSpatialDragGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onDrag = { dragValue ->
                        if (isScaleGestureActive) return@detectSpatialDragGesture
                        val modality = dragValue.interactionKind.toSpatialInputModality()
                        val hitTabletop = isEntityInSet(dragValue.targetEntity, rigHolder.tabletopEntityIds)
                        val hitPart = resolvePartFromTappedEntity(
                            entity = dragValue.targetEntity,
                            lookup = rigHolder.entityIdToPart
                        )
                        if (hitPart != null || hitTabletop) {
                            seatedHintDismissed = true
                        }
                        if (hitPart == PartId.AVIONICS_BAY && !hitTabletop) {
                            val (dx, dyVertical) = SpatialGestureMapper.mapDragToSurfaceMeters(
                                dx = dragValue.dragAmount.x,
                                dy = dragValue.dragAmount.y,
                                dz = 0f
                            )
                            if (abs(dx) > 0.0002f || abs(dyVertical) > 0.0002f) {
                                currentDispatch(
                                    SpatialAction.ManuallyMoveAvionics(
                                        deltaXMeters = dx,
                                        deltaYMeters = dyVertical,
                                        modality = modality
                                    )
                                )
                            }
                        } else if (hitTabletop || (latestState.isSurfaceLocked && latestState.spatialDragMode == SpatialDragMode.SURFACE_SLIDE)) {
                            val (dx, dz) = SpatialGestureMapper.mapDragToSurfaceMeters(
                                dx = dragValue.dragAmount.x,
                                dy = dragValue.dragAmount.y,
                                dz = dragValue.dragAmount.z
                            )
                            if (abs(dx) > 0.0005f || abs(dz) > 0.0005f) {
                                currentDispatch(
                                    SpatialAction.TranslateOnSurface(
                                        deltaXMeters = dx,
                                        deltaZMeters = dz,
                                        modality = modality
                                    )
                                )
                            }
                        } else if (hitPart != null || dragValue.targetEntity == null) {
                            val (dYaw, dPitch) = SpatialGestureMapper.mapDragToOrbitDeg(
                                dx = dragValue.dragAmount.x,
                                dy = dragValue.dragAmount.y
                            )
                            if (abs(dYaw) > 0.15f || abs(dPitch) > 0.15f) {
                                currentDispatch(
                                    SpatialAction.ManipulateOrbit(
                                        deltaYawDeg = dYaw,
                                        deltaPitchDeg = dPitch,
                                        modality = modality
                                    )
                                )
                            }
                        }
                    }
                )
            }
            .pointerInput(context) {
                detectSpatialScaleGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onScaleStart = {
                        isScaleGestureActive = true
                        seatedHintDismissed = true
                    },
                    onScaleEnd = { isScaleGestureActive = false },
                    onScaleCancel = { isScaleGestureActive = false },
                    onScale = { scaleValue ->
                        val factor = scaleValue.scaleValue
                        if (factor.isFinite() && abs(factor - 1.0f) > 0.004f) {
                            val modality = scaleValue.rightInteractionKind.toSpatialInputModality()
                            currentDispatch(
                                SpatialAction.ScaleAssemblyBy(
                                    multiplier = factor,
                                    modality = modality
                                )
                            )
                        }
                    }
                )
            },
        update = { _, _ ->
            applyStateToRig(specState, rigHolder)
        },
        attachments = {
            AttachmentPanel(id = ATTACHMENT_HEADER) {
                StageHeaderBanner(state = specState, onAction = dispatch)
            }
            AttachmentPanel(id = ATTACHMENT_ONBOARDING) {
                SpatialOnboardingBanner(
                    onRequestPermission = requestScenePermission,
                    onDismiss = { dispatch(SpatialAction.DismissOnboarding) }
                )
            }
            AttachmentPanel(id = ATTACHMENT_SIGNOFF_CARD) {
                SignOffBriefConfirmationCard(
                    brief = specState.lastSignOffBrief ?: defaultPreviewSignOff,
                    onDismiss = { dispatch(SpatialAction.DismissSignOffCard) }
                )
            }
            AttachmentPanel(id = ATTACHMENT_GAZE_BAR) {
                GazeAndSurfaceControlBar(
                    state = specState,
                    onAction = dispatch,
                    onRequestScenePermission = requestScenePermission,
                    onScanSurface = requestSnapSurface
                )
            }
            AttachmentPanel(id = ATTACHMENT_INSPECTOR) {
                InspectorPanel(
                    state = specState,
                    onAction = dispatch,
                    onRequestScenePermission = requestScenePermission,
                    onScanSurface = requestSnapSurface,
                    onRescanSurface = requestRescan
                )
            }
            AttachmentPanel(id = ATTACHMENT_COPILOT) {
                CopilotPanel(
                    state = specState,
                    scenarios = planner.presetScenarios,
                    onAction = dispatch,
                    onRunScenario = runScenario,
                    onRunPrompt = { promptText -> runCopilotPrompt(promptText, null) },
                    isPlanning = isPlanning,
                    onExportSignOff = { dispatch(SpatialAction.RequestSignOffExport) },
                    showDebugGeminiControls = CopilotPlannerFactory.SUPPORTS_LIVE_GEMINI,
                    debugGeminiConsent = debugGeminiConsent,
                    debugRelayTokenPresent = debugRelayTokenPresent,
                    onToggleDebugGeminiConsent = { enabled ->
                        CopilotPlannerFactory.saveConsent(context, enabled)
                        debugGeminiConsent = enabled
                        copilotJob?.cancel()
                        Log.i(
                            TAG_STAGE,
                            "COPILOT_CONSENT enabled=$enabled relayTokenPresent=" +
                                "${CopilotPlannerFactory.relayTokenPresent(context)} " +
                                "mode=${if (enabled && CopilotPlannerFactory.relayTokenPresent(context)) "LIVE_GEMINI_DEBUG_RELAY" else "OFFLINE_COMPUTED"}"
                        )
                    }
                )
            }
            AttachmentPanel(id = ATTACHMENT_PIN_AVN) {
                MeasurementPinCalloutCard(
                    pin = avnPin,
                    onSelectPart = { dispatch(SpatialAction.SelectPart(avnPin.partId)) }
                )
            }
            AttachmentPanel(id = ATTACHMENT_PIN_OPT) {
                MeasurementPinCalloutCard(
                    pin = optPin,
                    onSelectPart = { dispatch(SpatialAction.SelectPart(optPin.partId)) }
                )
            }
            AttachmentPanel(id = ATTACHMENT_SEATED_HINT) {
                SeatedHintCard(
                    downAngleDegrees = seatedDownAngleDeg,
                    poseAvailable = viewerPoseKnown,
                    onDismiss = { seatedHintDismissed = true }
                )
            }
        },
        initial = { content, attachments ->
            // The SpatialView content root carries the tracking -> content coordinate transform;
            // anchor poses must be converted through this SDK origin entity (not an identity child).
            val spatialViewRoot = content.localSpatialCoordinateSpace.origin
            rigHolder.stageRoot = spatialViewRoot
            Log.i(
                TAG_STAGE,
                "COORD_ROOT originId=${spatialViewRoot.id} contentLocalSpace=${content.localSpatialCoordinateSpace}"
            )
            rigHolder.viewContent = content
            // Studio key & fill lighting for crisp metallic PBR contrast in Mixed Stage
            val keyLight = Entity().apply {
                components.set(DirectionalLightComponent(Color4(1.0f, 0.98f, 0.94f, 1.0f), 2200f))
                components[TransformComponent::class.java]?.apply {
                    setEulerAngles(EulerAngles(-42f, -32f, 0f))
                }
            }
            val rimLight = Entity().apply {
                components.set(DirectionalLightComponent(Color4(0.72f, 0.86f, 1.0f, 1.0f), 950f))
                components[TransformComponent::class.java]?.apply {
                    setEulerAngles(EulerAngles(26f, 138f, 0f))
                }
            }
            content.addEntity(keyLight)
            content.addEntity(rimLight)

            // Horizontal CAD Reference Tabletop & Magnetic Snap Anchor Rig (Scene Understanding / Demo Tabletop)
            val tabletopRig = buildTabletopSurfaceRig(rigHolder.tabletopEntityIds)
            content.addEntity(tabletopRig.rootNode)
            rigHolder.tabletopSurfaceRig = tabletopRig
            // Spatial bearing cue on the floor when the nearest TABLE is beyond 2.5 m
            val guidanceArrowRoot = Entity().apply {
                setName("surface_guidance_arrow")
                enabled = false
            }
            content.addEntity(guidanceArrowRoot)
            val guidanceArrowMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(1.0f, 0.70f, 0.10f, 0.96f))
                setOpacity(0.96f)
                setDepthWrite(false)
            }
            rigHolder.guidanceArrowRig = buildContourLineRig(
                parent = guidanceArrowRoot,
                maxSegments = 5,
                material = guidanceArrowMaterial,
                namePrefix = "guidance_arrow",
                mesh = GuidanceArrowMesh
            )

            // Valid TABLE candidate highlight rings (gaze/pinch selection among multiple tables)
            repeat(4) { index ->
                val markerMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                    setBaseColor(Color4(0.16f, 0.88f, 1.0f, 0.92f))
                    setOpacity(0.90f)
                    setDepthWrite(false)
                }
                val invisibleMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                    setBaseColor(Color4(0f, 0f, 0f, 0f))
                    setOpacity(0f)
                    setDepthWrite(false)
                }
                val collider = ModelEntity(
                    MeshResource.createBox(Vector3(1f, 0.03f, 1f), 0.001f),
                    invisibleMat
                ).apply {
                    setName("surface_candidate_marker_$index")
                    enabled = false
                    val shape = ShapeResource.createBox(Vector3(1f, 0.03f, 1f))
                    components.set(
                        CollisionComponent(
                            collisionShape = listOf(shape),
                            physicsMaterial = PhysicsMaterialResource(),
                            collisionResponseMode = CollisionResponseMode.COLLIDER_FULL,
                            collisionFilter = CollisionFilter.COLLISION_FILTER_DEFAULT,
                            collisionInfoDetailLevel = CollisionInfoDetailLevel.BRIEF
                        )
                    )
                    components.set(InteractableComponent())
                    components.set(HoverEffectComponent())
                }
                content.addEntity(collider)
                val contourRoot = Entity().apply {
                    setName("surface_candidate_contour_$index")
                    enabled = false
                }
                content.addEntity(contourRoot)
                val contourRig = buildContourLineRig(
                    parent = contourRoot,
                    maxSegments = 36,
                    material = markerMaterial,
                    namePrefix = "candidate_$index"
                )
                rigHolder.surfaceCandidateMarkers += SurfaceCandidateMarker(
                    entity = collider,
                    material = markerMaterial,
                    contourRig = contourRig
                )
            }

            // Central volumetric assembly pivot centered for PICO left-eye viewport comfort
            val pivot = Entity().apply {
                setName(SpatialSpecCatalog.ASSEMBLY_ID)
                components[TransformComponent::class.java]?.apply {
                    setPosition(specState.effectivePivotMeters.toVector3())
                    setEulerAngles(EulerAngles(specState.turntablePitchDeg, specState.turntableYawDeg, 0f))
                    setScaleVector(Vector3(specState.assemblyScale, specState.assemblyScale, specState.assemblyScale))
                }
            }
            content.addEntity(pivot)
            rigHolder.assemblyPivot = pivot

            // Build all 5 modular aerospace sub-assemblies (USDZ PBR primary + per-part procedural fallback)
            val assetProbe = AndroidUsdzAssetProbe(context.assets)
            val loadedUsdzParts = mutableSetOf<PartId>()
            SpatialSpecCatalog.parts.forEach { partSpec ->
                val rig = buildPartNodeRig(
                    spec = partSpec,
                    assetProbe = assetProbe,
                    assetManager = context.assets,
                    entityLookup = rigHolder.entityIdToPart
                )
                pivot.addChild(rig.rootNode)
                rigHolder.partRigs[partSpec.id] = rig
                if (rig.meshMode == PartMeshMode.USDZ_PBR) {
                    loadedUsdzParts += partSpec.id
                }
            }
            Log.i(
                TAG_STAGE,
                "ORBITAL-DOCK-M4 mesh pipeline ready: ${UsdzAssetCatalog.formatMeshBadge(loadedUsdzParts.size)}"
            )

            // Build interactive 3D Cross-Section Laser Plane gizmo
            val sectionRig = buildSectionPlaneRig()
            pivot.addChild(sectionRig.rootNode)
            rigHolder.sectionPlaneRig = sectionRig

            // Build 3D Caliper Measurement Pins anchored on the 2 critical interfaces
            specState.measurementPins.forEach { pinSpec ->
                val pinRig = buildPin3dRig(pinSpec, rigHolder.entityIdToPart)
                pivot.addChild(pinRig.rootNode)
                rigHolder.pinRigs[pinSpec.id] = pinRig
            }

            // Active 3D selection reticle halo
            val reticleMesh = MeshResource.createTorus(0.118f, 0.102f)
            val reticleMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.18f, 0.88f, 1.0f, 0.92f))
                setOpacity(0.90f)
                setDepthWrite(false)
            }
            val reticle = ModelEntity(reticleMesh, reticleMat).apply {
                setName("selection_reticle")
            }
            pivot.addChild(reticle)
            rigHolder.selectionReticle = reticle

            // 3D Gaze / Pointer Hover Focus Halo (distinct luminous violet ring)
            val hoverMesh = MeshResource.createTorus(0.138f, 0.124f)
            val hoverMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.62f, 0.42f, 1.0f, 0.94f))
                setOpacity(0.90f)
                setDepthWrite(false)
            }
            val hoverHalo = ModelEntity(hoverMesh, hoverMat).apply {
                setName("gaze_focus_halo")
                enabled = false
            }
            pivot.addChild(hoverHalo)
            rigHolder.gazeFocusHalo = hoverHalo

            // Place synchronized spatial PicoTheme cockpit panels with frustum comfort margin
            attachments.entity(id = ATTACHMENT_HEADER)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.02f, 2.05f, -1.48f))
                    setEulerAngles(EulerAngles(8f, 0f, 0f))
                }
                content.addEntity(this)
                rigHolder.headerEntity = this
            }

            attachments.entity(id = ATTACHMENT_ONBOARDING)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.02f, 1.85f, -1.48f))
                    setEulerAngles(EulerAngles(7f, 0f, 0f))
                }
                enabled = specState.showOnboarding && !specState.showSignOffCard
                content.addEntity(this)
                rigHolder.onboardingEntity = this
            }

            attachments.entity(id = ATTACHMENT_SIGNOFF_CARD)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.02f, 1.88f, -1.48f))
                    setEulerAngles(EulerAngles(6f, 0f, 0f))
                }
                enabled = specState.showSignOffCard && specState.lastSignOffBrief != null
                content.addEntity(this)
                rigHolder.signOffCardEntity = this
            }

            attachments.entity(id = ATTACHMENT_GAZE_BAR)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.02f, 0.92f, -1.48f))
                    setEulerAngles(EulerAngles(-8f, 0f, 0f))
                }
                content.addEntity(this)
                rigHolder.gazeBarEntity = this
            }

            attachments.entity(id = ATTACHMENT_INSPECTOR)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.62f, 1.43f, -1.48f))
                    setEulerAngles(EulerAngles(0f, 18f, 0f))
                }
                content.addEntity(this)
                rigHolder.inspectorEntity = this
            }

            attachments.entity(id = ATTACHMENT_COPILOT)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0.56f, 1.43f, -1.48f))
                    setEulerAngles(EulerAngles(0f, -18f, 0f))
                }
                content.addEntity(this)
                rigHolder.copilotEntity = this
            }

            // Floating 3D Pin Callout cards anchored dynamically in stage space
            attachments.entity(id = ATTACHMENT_PIN_AVN)?.apply {
                enabled = false
                content.addEntity(this)
                rigHolder.pinCalloutEntities[avnPin.id] = this
            }
            attachments.entity(id = ATTACHMENT_PIN_OPT)?.apply {
                enabled = false
                content.addEntity(this)
                rigHolder.pinCalloutEntities[optPin.id] = this
            }

            attachments.entity(id = ATTACHMENT_SEATED_HINT)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0f, 1.60f, -1.48f))
                    setEulerAngles(EulerAngles(0f, 0f, 0f))
                    setScaleVector(Vector3(1.55f, 1.55f, 1.55f))
                }
                enabled = false
                content.addEntity(this)
                rigHolder.seatedHintEntity = this
            }

            rigHolder.isInitialized = true
            val stageAudioAnchor = Entity().apply {
                setName("stage_audio_anchor")
            }
            content.addEntity(stageAudioAnchor)
            audioController.startIfEligible()
            coroutineScope.launch {
                soundEngine.attachToStageScene(stageAudioAnchor)
            }
            dispatch(SpatialAction.SyncMeshLoadStatus(loadedUsdzParts))
            applyStateToRig(specState, rigHolder)
            Log.i(
                TAG_STAGE,
                "STAGE_USABLE_READY usdzParts=${loadedUsdzParts.size} panels=6 guidanceArrow=${rigHolder.guidanceArrowRig?.root != null}"
            )
        }
    )
}

private val ContourSegmentMesh: MeshResource by lazy {
    MeshResource.createBox(Vector3(1f, 0.004f, 0.008f), 0.0005f)
}

private val GuidanceArrowMesh: MeshResource by lazy {
    MeshResource.createBox(Vector3(1f, 0.006f, 0.075f), 0.002f)
}

private fun buildContourLineRig(
    parent: Entity,
    maxSegments: Int,
    material: Material,
    namePrefix: String = "contour",
    mesh: MeshResource = ContourSegmentMesh
): ContourLineRig {
    val segments = List(maxSegments) { index ->
        ModelEntity(
            mesh,
            material
        ).apply {
            setName("${namePrefix}_segment_$index")
            enabled = false
            // Integrate each contour segment into PICO's unified 3D/2D-UI sort order with a
            // negative distance bias so spatial panels and buttons always render above it.
            components.set(SortAsUIElementComponent(-1.0f))
        }.also { parent.addChild(it) }
    }
    return ContourLineRig(root = parent, material = material, segments = segments)
}

private fun fallbackContourFor(surface: com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface): List<SurfaceContourPoint> {
    if (surface.contourXZ.size >= 3) return surface.contourXZ
    val rx = surface.widthMeters * 0.5f
    val rz = surface.depthMeters * 0.5f
    return List(32) { index ->
        val angle = (index.toDouble() / 32.0) * Math.PI * 2.0
        SurfaceContourPoint(
            surface.centerXMeters + (kotlin.math.cos(angle) * rx).toFloat(),
            surface.centerZMeters + (kotlin.math.sin(angle) * rz).toFloat()
        )
    }
}

private fun updateContourLineRig(
    rig: ContourLineRig,
    pointsXZ: List<SurfaceContourPoint>,
    yWorld: Float,
    color: Color4,
    rootOriginX: Float = 0f,
    rootOriginZ: Float = 0f
) {
    when (val material = rig.material) {
        is UnlitMaterial -> material.setBaseColor(color)
        is PhysicallyBasedMaterial -> {
            material.setBaseColor(color)
            material.setEmissiveColor(color)
        }
    }
    val closed = pointsXZ.size >= 3
    val segmentCount = if (closed) pointsXZ.size else (pointsXZ.size - 1).coerceAtLeast(0)
    rig.root.enabled = segmentCount > 0
    rig.segments.forEachIndexed { index, segment ->
        if (index >= segmentCount) {
            segment.enabled = false
            return@forEachIndexed
        }
        val a = pointsXZ[index]
        val b = pointsXZ[(index + 1) % pointsXZ.size]
        val ax = a.x - rootOriginX
        val az = a.z - rootOriginZ
        val bx = b.x - rootOriginX
        val bz = b.z - rootOriginZ
        val dx = bx - ax
        val dz = bz - az
        val length = kotlin.math.hypot(dx.toDouble(), dz.toDouble()).toFloat()
        if (length < 0.0008f) {
            segment.enabled = false
            return@forEachIndexed
        }
        segment.enabled = true
        val yawDeg = Math.toDegrees(kotlin.math.atan2(-dz.toDouble(), dx.toDouble())).toFloat()
        segment.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3((ax + bx) * 0.5f, yWorld, (az + bz) * 0.5f))
            setScaleVector(Vector3(length, 1f, 1f))
            setEulerAngles(EulerAngles(0f, yawDeg, 0f))
        }
    }
}

private fun updateGuidanceArrowRig(
    rig: ContourLineRig,
    state: SpatialSpecState
) {
    val far = state.surfaceFarTable
    val active = far != null &&
        !state.isSurfaceLocked &&
        state.surfaceDiscoveryState == com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState.TABLE_TOO_FAR &&
        state.surfaceGuidanceText != null
    rig.root.enabled = active
    if (!active || far == null) {
        rig.segments.forEach { it.enabled = false }
        return
    }
    val dx = far.centerXMeters - state.surfaceViewerX
    val dz = far.centerZMeters - state.surfaceViewerZ
    val distance = kotlin.math.hypot(dx.toDouble(), dz.toDouble()).toFloat().coerceAtLeast(0.1f)
    val ux = dx / distance
    val uz = dz / distance
    // The floor plane sits roughly 0.35 m below the far tabletop in the emulator scenes.
    val floorY = (far.elevationYMeters - 0.35f).coerceIn(0.05f, 0.60f)
    // Floor arrow placed ahead on the ground; it keeps the true bearing toward the far table
    // even when the target is far off-axis (bedroom table is ~78° left).
    val baseX = state.surfaceViewerX + 0.30f
    val baseZ = state.surfaceViewerZ - 3.00f
    val length = 1.60f
    val tipX = baseX + ux * length
    val tipZ = baseZ + uz * length
    val headLength = 0.32f
    val chevronLength = 0.24f
    val armAngle = Math.toRadians(34.0).toFloat()
    fun rotate(vx: Float, vz: Float, angle: Float): Pair<Float, Float> {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        return Pair(vx * c - vz * s, vx * s + vz * c)
    }
    val backX = -ux
    val backZ = -uz
    val (hlx, hlz) = rotate(backX, backZ, armAngle)
    val (hrx, hrz) = rotate(backX, backZ, -armAngle)
    val midX = baseX + ux * length * 0.58f
    val midZ = baseZ + uz * length * 0.58f
    val (clx, clz) = rotate(backX, backZ, armAngle)
    val (crx, crz) = rotate(backX, backZ, -armAngle)
    val points = listOf(
        // shaft
        Pair(baseX, baseZ) to Pair(tipX, tipZ),
        // arrow head
        Pair(tipX + hlx * headLength, tipZ + hlz * headLength) to Pair(tipX, tipZ),
        Pair(tipX + hrx * headLength, tipZ + hrz * headLength) to Pair(tipX, tipZ),
        // mid chevron
        Pair(midX + clx * chevronLength, midZ + clz * chevronLength) to Pair(midX, midZ),
        Pair(midX + crx * chevronLength, midZ + crz * chevronLength) to Pair(midX, midZ)
    )
    rig.segments.forEachIndexed { index, segment ->
        val pair = points.getOrNull(index)
        if (pair == null) {
            segment.enabled = false
            return@forEachIndexed
        }
        val (a, b) = pair
        val ax = a.first; val az = a.second
        val bx = b.first; val bz = b.second
        val sdx = bx - ax
        val sdz = bz - az
        val sLen = kotlin.math.hypot(sdx.toDouble(), sdz.toDouble()).toFloat()
        if (sLen < 0.001f) {
            segment.enabled = false
            return@forEachIndexed
        }
        segment.enabled = true
        val yawDeg = Math.toDegrees(kotlin.math.atan2(-sdz.toDouble(), sdx.toDouble())).toFloat()
        segment.components[TransformComponent::class.java]?.apply {
            setPosition(Vector3((ax + bx) * 0.5f, floorY, (az + bz) * 0.5f))
            setScaleVector(Vector3(sLen, 1f, 1f))
            setEulerAngles(EulerAngles(0f, yawDeg, 0f))
        }
    }
}

private fun buildTabletopSurfaceRig(tabletopEntityIds: MutableSet<Long>): TabletopSurfaceRig {
    val width = SceneSurfaceCatalog.EMULATOR_TABLETOP_WIDTH_M
    val depth = SceneSurfaceCatalog.EMULATOR_TABLETOP_DEPTH_M

    val root = Entity().apply {
        setName("horizontal_surface_rig")
        enabled = false
        components[TransformComponent::class.java]?.setPosition(
            Vector3(
                SceneSurfaceCatalog.FLOATING_PIVOT_X,
                SceneSurfaceCatalog.EMULATOR_TABLETOP_Y,
                SceneSurfaceCatalog.FLOATING_PIVOT_Z
            )
        )
    }
    tabletopEntityIds += root.id

    val deckMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.05f, 0.24f, 0.36f, 0.06f))
        setOpacity(0.06f)
        setDepthWrite(false)
    }
    val borderMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.14f, 0.88f, 1.0f, 0.90f))
        setOpacity(0.88f)
        setDepthWrite(false)
    }
    val reticleMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.08f, 0.94f, 0.60f, 0.96f))
        setOpacity(0.94f)
        setDepthWrite(false)
    }
    val contourRig = buildContourLineRig(root, 36, borderMat, "tabletop_contour")

    val deck = ModelEntity(
        MeshResource.createBox(Vector3(width, 0.008f, depth), 0.002f),
        deckMat
    ).apply {
        setName("tabletop_deck")
        val created = createCollisionShapes(true)
        if (created <= 0) {
            val boxShape = ShapeResource.createBox(Vector3(width, 0.016f, depth))
            components.set(
                CollisionComponent(
                    collisionShape = listOf(boxShape),
                    physicsMaterial = PhysicsMaterialResource(),
                    collisionResponseMode = CollisionResponseMode.COLLIDER_FULL,
                    collisionFilter = CollisionFilter.COLLISION_FILTER_DEFAULT,
                    collisionInfoDetailLevel = CollisionInfoDetailLevel.BRIEF
                )
            )
        }
        components.set(InteractableComponent())
        components.set(HoverEffectComponent())
    }
    val deckScaleNode = Entity().apply {
        setName("tabletop_deck_scale_node")
    }
    root.addChild(deckScaleNode)
    deckScaleNode.addChild(deck)
    tabletopEntityIds += deck.id

    // Keep the deck only as an invisible slide/drag collision target; the visible table outline is
    // the thin contour drawn from real anchor vertices above (no rectangular CAD frame/grid).

    // Magnetic Snap Anchor Reticle following the assembly's horizontal projection on the tabletop
    val magneticReticleNode = Entity().apply {
        setName("tabletop_magnetic_reticle")
        components[TransformComponent::class.java]?.setPosition(Vector3(0f, 0.007f, 0f))
    }
    val outerSnapRing = ModelEntity(MeshResource.createTorus(0.156f, 0.150f), reticleMat)
    val innerSnapRing = ModelEntity(MeshResource.createTorus(0.082f, 0.077f), reticleMat)
    val crossX = ModelEntity(MeshResource.createBox(Vector3(0.22f, 0.003f, 0.004f), 0.001f), reticleMat)
    val crossZ = ModelEntity(MeshResource.createBox(Vector3(0.004f, 0.003f, 0.22f), 0.001f), reticleMat)
    magneticReticleNode.addChild(outerSnapRing)
    magneticReticleNode.addChild(innerSnapRing)
    magneticReticleNode.addChild(crossX)
    magneticReticleNode.addChild(crossZ)
    root.addChild(magneticReticleNode)

    return TabletopSurfaceRig(
        rootNode = root,
        deckScaleNode = deckScaleNode,
        magneticReticleNode = magneticReticleNode,
        reticleMaterial = reticleMat,
        borderMaterial = borderMat,
        contourRig = contourRig
    )
}

private data class BuiltPartVisual(
    val mode: PartMeshMode,
    val primaryMaterial: PhysicallyBasedMaterial?
)

private suspend fun buildPartNodeRig(
    spec: AssemblyPartSpec,
    assetProbe: AssetProbe,
    assetManager: AssetManager,
    entityLookup: MutableMap<Long, PartId>
): PartNodeRig {
    val rootNode = Entity().apply {
        setName(spec.code)
        components[TransformComponent::class.java]?.setPosition(spec.basePosition.toVector3())
    }
    entityLookup[rootNode.id] = spec.id

    val outcome = UsdzAssetCatalog.resolveAndLoadPart(
        partId = spec.id,
        probe = assetProbe,
        usdzLoader = { usdzSpec ->
            loadNativeUsdzEntity(usdzSpec, assetManager)
        },
        proceduralBuilder = { _ ->
            null
        }
    )

    val builtVisual = if (outcome.mode == PartMeshMode.USDZ_PBR && outcome.node != null) {
        attachUsdzVisualEntity(
            spec = spec,
            usdzSpec = outcome.spec,
            loadedEntity = outcome.node,
            rootNode = rootNode,
            entityLookup = entityLookup
        )
    } else {
        attachProceduralVisualEntity(
            spec = spec,
            rootNode = rootNode,
            entityLookup = entityLookup
        )
    }
    Log.i(TAG_STAGE, outcome.diagnostic)

    val clearanceMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(1.0f, 0.38f, 0.10f, 0.44f))
        setOpacity(0.36f)
        setDepthWrite(false)
    }
    val clearanceMesh = MeshResource.createBox(spec.clearanceEnvelopeScale.toVector3(), 0.020f)
    val clearanceShell = ModelEntity(clearanceMesh, clearanceMaterial).apply {
        setName("${spec.code}_clearance")
        enabled = false
    }
    rootNode.addChild(clearanceShell)

    return PartNodeRig(
        partId = spec.id,
        rootNode = rootNode,
        primaryMaterial = builtVisual.primaryMaterial,
        meshMode = builtVisual.mode,
        clearanceShell = clearanceShell,
        clearanceMaterial = clearanceMaterial
    )
}

private suspend fun loadNativeUsdzEntity(
    usdzSpec: UsdzPartAssetSpec,
    assetManager: AssetManager
): Entity? {
    return try {
        Entity.loadSuspend(usdzSpec.assetUri)
    } catch (uriErr: Throwable) {
        Log.w(
            TAG_STAGE,
            "${usdzSpec.partCode}: Entity.loadSuspend(${usdzSpec.assetUri}) failed (${uriErr.message}); trying stream USD loader"
        )
        assetManager.open(usdzSpec.assetRelativePath).use { stream ->
            Entity.loadSuspend(stream, ModelFormat.USD)
        }
    }
}

private fun attachUsdzVisualEntity(
    spec: AssemblyPartSpec,
    usdzSpec: UsdzPartAssetSpec,
    loadedEntity: Entity,
    rootNode: Entity,
    entityLookup: MutableMap<Long, PartId>
): BuiltPartVisual {
    val mountNode = Entity().apply {
        setName("${spec.code}_usdz_mount")
        components[TransformComponent::class.java]?.apply {
            setPosition(usdzSpec.localPivotOffset.toVector3())
            setScaleVector(usdzSpec.scaleMultiplier.toVector3())
            setEulerAngles(
                EulerAngles(
                    usdzSpec.localEulerDeg.x,
                    usdzSpec.localEulerDeg.y,
                    usdzSpec.localEulerDeg.z
                )
            )
        }
    }
    rootNode.addChild(mountNode)
    entityLookup[mountNode.id] = spec.id

    loadedEntity.setName("${spec.code}_usdz")
    mountNode.addChild(loadedEntity)

    val createdShapes = loadedEntity.createCollisionShapes(true)
    loadedEntity.components.set(InteractableComponent())
    loadedEntity.components.set(HoverEffectComponent())

    if (createdShapes <= 0) {
        val extents = spec.halfExtentsMeters() * 2.0f
        val fallbackBox = ShapeResource.createBox(extents.toVector3())
        mountNode.components.set(
            CollisionComponent(
                collisionShape = listOf(fallbackBox),
                physicsMaterial = PhysicsMaterialResource(),
                collisionResponseMode = CollisionResponseMode.COLLIDER_FULL,
                collisionFilter = CollisionFilter.COLLISION_FILTER_DEFAULT,
                collisionInfoDetailLevel = CollisionInfoDetailLevel.BRIEF
            )
        )
        mountNode.components.set(InteractableComponent())
        mountNode.components.set(HoverEffectComponent())
    }

    registerEntityTree(loadedEntity, spec.id, entityLookup)
    return BuiltPartVisual(mode = PartMeshMode.USDZ_PBR, primaryMaterial = null)
}

private fun attachProceduralVisualEntity(
    spec: AssemblyPartSpec,
    rootNode: Entity,
    entityLookup: MutableMap<Long, PartId>
): BuiltPartVisual {
    val primaryMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(spec.baseColor.toColor4())
        setMetallic(spec.metallic)
        setRoughness(spec.roughness)
    }

    val primaryMesh: MeshResource = when (spec.primitiveKind) {
        PrimitiveKind.TORUS -> MeshResource.createTorus(0.19f, 0.135f)
        PrimitiveKind.CYLINDER -> MeshResource.createCylinder(
            spec.dimensionsMeters.y,
            spec.dimensionsMeters.x
        )
        PrimitiveKind.CHAMFERED_BOX -> MeshResource.createBox(
            spec.dimensionsMeters.toVector3(),
            0.016f
        )
        PrimitiveKind.RADIATOR_FIN -> MeshResource.createBox(
            spec.dimensionsMeters.toVector3(),
            0.006f
        )
        PrimitiveKind.SENSOR_CONE -> MeshResource.createCone(
            spec.dimensionsMeters.y,
            spec.dimensionsMeters.x
        )
    }

    val primaryEntity = ModelEntity(primaryMesh, primaryMaterial).apply {
        setName("${spec.code}_primary")
        createCollisionShapes(true)
        components.set(InteractableComponent())
        components.set(HoverEffectComponent())
    }
    rootNode.addChild(primaryEntity)
    entityLookup[primaryEntity.id] = spec.id

    addMechanicalAccentDetail(spec, rootNode, entityLookup)
    return BuiltPartVisual(mode = PartMeshMode.PROCEDURAL_FALLBACK, primaryMaterial = primaryMaterial)
}

private fun registerEntityTree(
    entity: Entity,
    partId: PartId,
    lookup: MutableMap<Long, PartId>,
    visited: MutableSet<Long> = mutableSetOf(),
    depth: Int = 0
) {
    if (depth > 16 || !visited.add(entity.id)) return
    lookup[entity.id] = partId
    entity.getChildren().forEach { child ->
        registerEntityTree(child, partId, lookup, visited, depth + 1)
    }
}

private fun buildSectionPlaneRig(): SectionPlaneRig {
    val root = Entity().apply {
        setName("cross_section_plane")
        enabled = false
    }

    val sheetMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.06f, 0.80f, 1.0f, 0.30f))
        setOpacity(0.28f)
        setDepthWrite(false)
    }
    val frameMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.20f, 0.94f, 1.0f, 0.94f))
        setOpacity(0.92f)
        setDepthWrite(false)
    }

    val sheet = ModelEntity(
        MeshResource.createBox(Vector3(0.004f, 0.48f, 0.48f), 0.001f),
        sheetMat
    )
    root.addChild(sheet)

    val topBar = ModelEntity(
        MeshResource.createBox(Vector3(0.008f, 0.010f, 0.488f), 0.002f),
        frameMat
    ).apply {
        components[TransformComponent::class.java]?.setPosition(Vector3(0f, 0.24f, 0f))
    }
    val bottomBar = ModelEntity(
        MeshResource.createBox(Vector3(0.008f, 0.010f, 0.488f), 0.002f),
        frameMat
    ).apply {
        components[TransformComponent::class.java]?.setPosition(Vector3(0f, -0.24f, 0f))
    }
    val frontBar = ModelEntity(
        MeshResource.createBox(Vector3(0.008f, 0.488f, 0.010f), 0.002f),
        frameMat
    ).apply {
        components[TransformComponent::class.java]?.setPosition(Vector3(0f, 0f, 0.24f))
    }
    val backBar = ModelEntity(
        MeshResource.createBox(Vector3(0.008f, 0.488f, 0.010f), 0.002f),
        frameMat
    ).apply {
        components[TransformComponent::class.java]?.setPosition(Vector3(0f, 0f, -0.24f))
    }
    root.addChild(topBar)
    root.addChild(bottomBar)
    root.addChild(frontBar)
    root.addChild(backBar)

    return SectionPlaneRig(rootNode = root)
}

private fun buildPin3dRig(
    pin: MeasurementPinSpec,
    entityLookup: MutableMap<Long, PartId>
): Pin3dRig {
    val root = Entity().apply {
        setName(pin.id)
        enabled = false
    }

    val beaconMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(1.0f, 0.56f, 0.08f, 0.96f))
        setOpacity(0.95f)
        setDepthWrite(false)
    }

    val anchorBeacon = ModelEntity(MeshResource.createSphere(0.016f), beaconMat).apply {
        setName("${pin.id}_anchor")
        createCollisionShapes(true)
        components.set(InteractableComponent())
    }
    val tipBeacon = ModelEntity(MeshResource.createSphere(0.011f), beaconMat).apply {
        setName("${pin.id}_tip")
    }
    val stalkEntity = ModelEntity(
        MeshResource.createCylinder(0.14f, 0.0045f),
        beaconMat
    ).apply {
        setName("${pin.id}_stalk")
    }

    root.addChild(anchorBeacon)
    root.addChild(tipBeacon)
    root.addChild(stalkEntity)
    entityLookup[root.id] = pin.partId
    entityLookup[anchorBeacon.id] = pin.partId

    return Pin3dRig(
        pinId = pin.id,
        rootNode = root,
        anchorBeacon = anchorBeacon,
        tipBeacon = tipBeacon,
        stalkEntity = stalkEntity,
        beaconMaterial = beaconMat
    )
}

private fun addMechanicalAccentDetail(
    spec: AssemblyPartSpec,
    parent: Entity,
    entityLookup: MutableMap<Long, PartId>
) {
    val trimMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(0.20f, 0.24f, 0.30f, 1.0f))
        setMetallic(0.88f)
        setRoughness(0.25f)
    }

    val detailEntity: ModelEntity = when (spec.id) {
        PartId.BASE_RING -> {
            val spokeMesh = MeshResource.createBox(Vector3(0.32f, 0.022f, 0.052f), 0.005f)
            ModelEntity(spokeMesh, trimMaterial)
        }
        PartId.CORE_MANIFOLD -> {
            val flangeMesh = MeshResource.createCylinder(0.026f, 0.114f)
            ModelEntity(flangeMesh, trimMaterial).apply {
                components[TransformComponent::class.java]?.setPosition(Vector3(0f, 0.095f, 0f))
            }
        }
        PartId.AVIONICS_BAY -> {
            val bossMesh = MeshResource.createBox(Vector3(0.055f, 0.048f, 0.062f), 0.006f)
            ModelEntity(bossMesh, trimMaterial).apply {
                components[TransformComponent::class.java]?.setPosition(Vector3(0.072f, -0.01f, 0f))
            }
        }
        PartId.THERMAL_RADIATOR -> {
            val pipeMesh = MeshResource.createCylinder(0.195f, 0.022f)
            ModelEntity(pipeMesh, trimMaterial).apply {
                components[TransformComponent::class.java]?.setPosition(Vector3(-0.072f, 0f, 0f))
            }
        }
        PartId.LIDAR_DOME -> {
            val lensMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.55f, 0.92f, 1.0f, 1.0f))
                setMetallic(0.20f)
                setRoughness(0.08f)
            }
            val lensMesh = MeshResource.createSphere(0.042f)
            ModelEntity(lensMesh, lensMat).apply {
                components[TransformComponent::class.java]?.setPosition(Vector3(0f, 0.055f, 0f))
            }
        }
    }
    parent.addChild(detailEntity)
    entityLookup[detailEntity.id] = spec.id
}

private fun applyStateToRig(state: SpatialSpecState, holder: SceneRigHolder) {
    if (!holder.isInitialized) return

    holder.onboardingEntity?.enabled = state.showOnboarding && !state.showSignOffCard
    holder.signOffCardEntity?.enabled = state.showSignOffCard && state.lastSignOffBrief != null

    val pivotPos = state.effectivePivotMeters
    val clampedScale = SceneSurfaceCatalog.clampScale(state.assemblyScale)
    holder.assemblyPivot?.components?.get(TransformComponent::class.java)?.apply {
        setPosition(pivotPos.toVector3())
        setEulerAngles(EulerAngles(state.turntablePitchDeg, state.turntableYawDeg, 0f))
        setScaleVector(Vector3(clampedScale, clampedScale, clampedScale))
    }

    // Panels and command bar follow the assembly anchor (no detached cockpit when seated low/away).
    val panelDx = pivotPos.x - SceneSurfaceCatalog.FLOATING_PIVOT_X
    val panelDy = pivotPos.y - SceneSurfaceCatalog.FLOATING_PIVOT_Y
    val panelDz = pivotPos.z - SceneSurfaceCatalog.FLOATING_PIVOT_Z
    val panelForward = if (state.isSurfaceLocked) 0.32f else 0f
    fun movePanel(entity: Entity?, baseX: Float, baseY: Float, baseZ: Float, scale: Float = 1f) {
        entity?.components?.get(TransformComponent::class.java)?.apply {
            setPosition(Vector3(baseX + panelDx, baseY + panelDy, baseZ + panelDz + panelForward))
            setScaleVector(Vector3(scale, scale, scale))
        }
    }
    movePanel(holder.headerEntity, -0.02f, 2.05f, -1.48f, scale = 1.50f)
    movePanel(holder.onboardingEntity, -0.02f, 1.85f, -1.48f, scale = 1.45f)
    movePanel(holder.signOffCardEntity, -0.02f, 1.88f, -1.48f, scale = 1.45f)
    if (state.isSurfaceLocked) {
        movePanel(holder.inspectorEntity, -0.80f, 1.43f, -1.48f, scale = 1.55f)
        movePanel(holder.copilotEntity, 0.68f, 1.43f, -1.48f, scale = 1.45f)
        movePanel(holder.gazeBarEntity, -0.02f, 1.10f, -1.48f, scale = 1.60f)
    } else {
        movePanel(holder.inspectorEntity, -0.64f, 1.43f, -1.48f, scale = 1.44f)
        movePanel(holder.copilotEntity, 0.46f, 1.39f, -1.48f, scale = 1.45f)
        // Floating layout: bar sits below the copilot panel bottom row and the assembly foot.
        movePanel(holder.gazeBarEntity, -0.02f, 0.86f, -1.48f, scale = 1.60f)
    }

    // 0. Update Horizontal CAD Tabletop & Magnetic Snap Reticle
    holder.tabletopSurfaceRig?.let { tabletop ->
        tabletop.rootNode.enabled = state.isSurfaceLocked
        if (state.isSurfaceLocked) {
            val surf = state.detectedSurface
            tabletop.rootNode.components[TransformComponent::class.java]?.setPosition(
                Vector3(
                    surf.centerXMeters,
                    surf.elevationYMeters - 0.004f,
                    surf.centerZMeters
                )
            )
            val deckScaleX = (surf.widthMeters / SceneSurfaceCatalog.EMULATOR_TABLETOP_WIDTH_M)
                .coerceIn(0.35f, 2.50f)
            val deckScaleZ = (surf.depthMeters / SceneSurfaceCatalog.EMULATOR_TABLETOP_DEPTH_M)
                .coerceIn(0.35f, 2.50f)
            tabletop.deckScaleNode.components[TransformComponent::class.java]?.setScaleVector(
                Vector3(deckScaleX, 1.0f, deckScaleZ)
            )
            tabletop.magneticReticleNode.components[TransformComponent::class.java]?.setPosition(
                Vector3(state.surfaceOffsetXMeters, 0.007f, state.surfaceOffsetZMeters)
            )
            val reticleColor = if (state.surfaceSnappedToCenter) {
                Color4(0.08f, 0.94f, 0.60f, 0.96f)
            } else {
                Color4(0.16f, 0.88f, 1.0f, 0.94f)
            }
            tabletop.reticleMaterial.setBaseColor(reticleColor)
            val contourColor = when (state.displayedRoomPlan.contourTone()) {
                RoomPlanContourTone.AMBER -> Color4(1.0f, 0.68f, 0.10f, 1.0f)
                RoomPlanContourTone.RED -> Color4(0.94f, 0.16f, 0.16f, 1.0f)
                RoomPlanContourTone.DEFAULT -> if (state.surfaceSnappedToCenter) {
                    Color4(0.10f, 0.92f, 0.68f, 1.0f)
                } else {
                    Color4(0.14f, 0.86f, 1.0f, 1.0f)
                }
            }
            updateContourLineRig(
                rig = tabletop.contourRig,
                pointsXZ = fallbackContourFor(surf),
                yWorld = 0.010f,
                color = contourColor,
                rootOriginX = surf.centerXMeters,
                rootOriginZ = surf.centerZMeters
            )
        }
    }
    holder.guidanceArrowRig?.let { arrowRig ->
        updateGuidanceArrowRig(arrowRig, state)
    }

    // Highlight all valid TABLE candidates; selected is emerald, hovered violet, others cyan.
    holder.candidateMarkerSurfaceIds.clear()
    holder.surfaceCandidateMarkers.forEachIndexed { index, marker ->
        val candidate = state.surfaceCandidates.getOrNull(index)
        if (candidate == null || state.surfaceDiscoveryState != com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState.TABLE_READY) {
            marker.entity.enabled = false
            marker.contourRig.root.enabled = false
            marker.contourRig.segments.forEach { it.enabled = false }
        } else {
            marker.entity.enabled = true
            marker.entity.components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(candidate.centerXMeters, candidate.elevationYMeters + 0.006f, candidate.centerZMeters))
                setScaleVector(
                    Vector3(
                        candidate.widthMeters.coerceAtLeast(0.10f),
                        1.0f,
                        candidate.depthMeters.coerceAtLeast(0.10f)
                    )
                )
            }
            val color = when (candidate.surfaceId) {
                state.hoveredSurfaceCandidateId -> Color4(0.62f, 0.42f, 1.0f, 0.96f)
                state.selectedSurfaceCandidateId, state.detectedSurface.surfaceId ->
                    Color4(0.08f, 0.94f, 0.60f, 0.96f)
                else -> Color4(0.16f, 0.88f, 1.0f, 0.92f)
            }
            marker.material.setBaseColor(color)
            holder.candidateMarkerSurfaceIds[marker.entity.id] = candidate.surfaceId
            val selectedAndSeated = state.isSurfaceLocked && candidate.surfaceId == state.detectedSurface.surfaceId
            if (selectedAndSeated) {
                marker.contourRig.root.enabled = false
                marker.contourRig.segments.forEach { it.enabled = false }
            } else {
                val contour = fallbackContourFor(candidate)
                updateContourLineRig(
                    rig = marker.contourRig,
                    pointsXZ = contour,
                    yWorld = candidate.elevationYMeters + 0.008f,
                    color = color
                )
            }
        }
    }

    // 1. Update all 5 aerospace sub-assemblies (Rev A/B position, section slice/mask, envelopes)
    holder.partRigs.forEach { (partId, rig) ->
        val activeSpec = state.partSpecFor(partId)
        val sectionSlice = state.sectionSliceFor(partId)
        rig.rootNode.enabled = sectionSlice.visible
        if (!sectionSlice.visible) {
            rig.clearanceShell.enabled = false
            return@forEach
        }

        val isSelected = partId == state.selectedPartId
        val isHovered = partId == state.hoveredPartId
        val baseScale = when {
            isSelected && isHovered -> 1.08f
            isSelected -> 1.06f
            isHovered -> 1.04f
            else -> 1.0f
        }
        val baseOffset = state.worldOffsetFor(partId)

        val slicedOffset = when (state.sectionAxis) {
            SectionAxis.X_LATERAL -> baseOffset + Vec3(sectionSlice.localAxisShiftMeters, 0f, 0f)
            SectionAxis.Y_AXIAL -> baseOffset + Vec3(0f, sectionSlice.localAxisShiftMeters, 0f)
            SectionAxis.Z_FORE_AFT -> baseOffset + Vec3(0f, 0f, sectionSlice.localAxisShiftMeters)
        }
        val slicedScale = when (state.sectionAxis) {
            SectionAxis.X_LATERAL -> Vector3(baseScale * sectionSlice.scaleFraction, baseScale, baseScale)
            SectionAxis.Y_AXIAL -> Vector3(baseScale, baseScale * sectionSlice.scaleFraction, baseScale)
            SectionAxis.Z_FORE_AFT -> Vector3(baseScale, baseScale, baseScale * sectionSlice.scaleFraction)
        }

        rig.rootNode.components[TransformComponent::class.java]?.apply {
            setPosition(slicedOffset.toVector3())
            setScaleVector(slicedScale)
        }

        val isWarn = activeSpec.worstStatus == ConstraintStatus.WARNING
        val emissive = when {
            isHovered -> Color4(0.28f, 0.16f, 0.56f, 1.0f)
            isSelected && isWarn -> Color4(0.55f, 0.24f, 0.04f, 1.0f)
            isSelected -> Color4(0.06f, 0.42f, 0.34f, 1.0f)
            else -> Color4(0.0f, 0.0f, 0.0f, 1.0f)
        }
        rig.primaryMaterial?.setEmissiveColor(emissive)

        val showEnvelope = state.shouldShowClearanceFor(partId)
        rig.clearanceShell.enabled = showEnvelope
        if (showEnvelope) {
            val envelopeColor = if (isWarn) {
                Color4(1.0f, 0.38f, 0.10f, 0.46f)
            } else {
                Color4(0.08f, 0.88f, 0.56f, 0.38f)
            }
            val targetOpacity = when {
                isSelected && isWarn -> 0.56f
                isWarn -> 0.44f
                isSelected -> 0.44f
                else -> 0.32f
            }
            rig.clearanceMaterial.setBaseColor(envelopeColor)
            rig.clearanceMaterial.setOpacity(targetOpacity)
        }
    }

    // 2. Update 3D Cross-Section Laser Plane gizmo
    holder.sectionPlaneRig?.rootNode?.apply {
        enabled = state.sectionCutEnabled
        if (state.sectionCutEnabled) {
            val plane = state.sectionPlaneMeters
            components[TransformComponent::class.java]?.apply {
                when (state.sectionAxis) {
                    SectionAxis.X_LATERAL -> {
                        setPosition(Vector3(plane, 0f, 0f))
                        setEulerAngles(EulerAngles(0f, 0f, 0f))
                    }
                    SectionAxis.Y_AXIAL -> {
                        setPosition(Vector3(0f, plane, 0f))
                        setEulerAngles(EulerAngles(0f, 0f, 90f))
                    }
                    SectionAxis.Z_FORE_AFT -> {
                        setPosition(Vector3(0f, 0f, plane))
                        setEulerAngles(EulerAngles(0f, 90f, 0f))
                    }
                }
            }
        }
    }

    // 3. Update 3D Measurement Pins & World-Space Floating Callout Cards
    state.measurementPins.forEach { pin ->
        val pinVisible = state.shouldShowPin(pin)
        val pinColor = if (pin.status == ConstraintStatus.WARNING) {
            Color4(1.0f, 0.56f, 0.08f, 0.96f)
        } else {
            Color4(0.08f, 0.92f, 0.58f, 0.96f)
        }

        holder.pinRigs[pin.id]?.let { pinRig ->
            pinRig.rootNode.enabled = pinVisible
            if (pinVisible) {
                pinRig.beaconMaterial.setBaseColor(pinColor)
                pinRig.anchorBeacon.components[TransformComponent::class.java]
                    ?.setPosition(pin.worldAnchorOffset.toVector3())
                pinRig.tipBeacon.components[TransformComponent::class.java]
                    ?.setPosition(pin.worldCalloutOffset.toVector3())
                val midpoint = (pin.worldAnchorOffset + pin.worldCalloutOffset) * 0.5f
                pinRig.stalkEntity.components[TransformComponent::class.java]?.apply {
                    setPosition(midpoint.toVector3())
                    val zTilt = if (pin.partId == PartId.LIDAR_DOME) -52f else 18f
                    setEulerAngles(EulerAngles(0f, 0f, zTilt))
                }
            }
        }

        holder.pinCalloutEntities[pin.id]?.let { calloutEntity ->
            calloutEntity.enabled = pinVisible
            if (pinVisible) {
                val worldCallout = pivotLocalToWorld(
                    local = pin.worldCalloutOffset,
                    pivotPos = pivotPos,
                    yawDeg = state.turntableYawDeg,
                    pitchDeg = state.turntablePitchDeg,
                    scale = clampedScale
                )
                val yCardShift = if (pin.partId == PartId.LIDAR_DOME) 0.045f else -0.045f
                calloutEntity.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(worldCallout.x, worldCallout.y + yCardShift, worldCallout.z + 0.06f))
                    setEulerAngles(EulerAngles(0f, 0f, 0f))
                }
            }
        }
    }

    // 4. Update active 3D selection reticle & 3D Gaze/Hover focus halo
    val selectedSlice = state.sectionSliceFor(state.selectedPartId)
    val selectedOffset = state.worldOffsetFor(state.selectedPartId)
    holder.selectionReticle?.apply {
        enabled = selectedSlice.visible
        if (selectedSlice.visible) {
            components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(selectedOffset.x, selectedOffset.y - 0.07f, selectedOffset.z))
            }
        }
    }

    val hoveredPartId = state.hoveredPartId
    holder.gazeFocusHalo?.apply {
        if (hoveredPartId != null && state.sectionSliceFor(hoveredPartId).visible) {
            val hoverOffset = state.worldOffsetFor(hoveredPartId)
            enabled = true
            components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(hoverOffset.x, hoverOffset.y - 0.055f, hoverOffset.z))
            }
        } else {
            enabled = false
        }
    }
}

private fun pivotLocalToWorld(
    local: Vec3,
    pivotPos: Vec3,
    yawDeg: Float,
    pitchDeg: Float,
    scale: Float
): Vec3 {
    val scaled = local * scale
    val yawRad = Math.toRadians(yawDeg.toDouble())
    val pitchRad = Math.toRadians(pitchDeg.toDouble())
    val cosY = cos(yawRad).toFloat()
    val sinY = sin(yawRad).toFloat()
    val cosX = cos(pitchRad).toFloat()
    val sinX = sin(pitchRad).toFloat()

    val rx = scaled.x * cosY + scaled.z * sinY
    val rzYaw = -scaled.x * sinY + scaled.z * cosY
    val ry = scaled.y * cosX - rzYaw * sinX
    val rz = scaled.y * sinX + rzYaw * cosX

    return Vec3(pivotPos.x + rx, pivotPos.y + ry, pivotPos.z + rz)
}

private fun resolvePartFromTappedEntity(
    entity: Entity?,
    lookup: Map<Long, PartId>
): PartId? {
    var cursor: Entity? = entity
    var depth = 0
    while (cursor != null && depth < 16) {
        lookup[cursor.id]?.let { return it }
        cursor = cursor.getParent()
        depth++
    }
    return null
}

private fun resolveSurfaceCandidateId(
    entity: Entity?,
    lookup: Map<Long, String>
): String? {
    var cursor: Entity? = entity
    var depth = 0
    while (cursor != null && depth < 16) {
        lookup[cursor.id]?.let { return it }
        cursor = cursor.getParent()
        depth++
    }
    return null
}

private fun isEntityInSet(
    entity: Entity?,
    ids: Set<Long>
): Boolean {
    var cursor: Entity? = entity
    var depth = 0
    while (cursor != null && depth < 16) {
        if (cursor.id in ids) return true
        cursor = cursor.getParent()
        depth++
    }
    return false
}

private fun Vec3.toVector3(): Vector3 = Vector3(x, y, z)

private fun RgbaColor.toColor4(): Color4 = Color4(r, g, b, a)
