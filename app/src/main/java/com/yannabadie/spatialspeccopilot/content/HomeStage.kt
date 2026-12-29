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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
import com.pico.spatial.ui.foundation.content.AttachmentPanelBuilder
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
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AI_HEALTH_TIMEOUT_MS
import com.yannabadie.spatialspeccopilot.copilot.ai.AiAskStart
import com.yannabadie.spatialspeccopilot.copilot.ai.AiEvent
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFeature
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPreferences
import com.yannabadie.spatialspeccopilot.copilot.ai.ConsentGate
import com.yannabadie.spatialspeccopilot.copilot.ai.geminiIsOn
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRelayResult
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRelayLog
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRequestSerializer
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.runHealthCheck
import com.yannabadie.spatialspeccopilot.copilot.ai.ChangeRequestParse
import com.yannabadie.spatialspeccopilot.copilot.ai.ChangeRequestParser
import com.yannabadie.spatialspeccopilot.copilot.ai.HttpsAiRelayTransport
import com.yannabadie.spatialspeccopilot.copilot.ai.ProposalVerifier
import com.yannabadie.spatialspeccopilot.copilot.ai.RecordedProposals
import com.yannabadie.spatialspeccopilot.copilot.ai.reduceAiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.startAiAsk
import com.yannabadie.spatialspeccopilot.copilot.ai.takesSentences
import com.yannabadie.spatialspeccopilot.model.AssemblyPartSpec
import com.yannabadie.spatialspeccopilot.model.AssetProbe
import com.yannabadie.spatialspeccopilot.model.AiExchange
import com.yannabadie.spatialspeccopilot.model.AiGhostPolicy
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AvionicsGrabPolicy
import com.yannabadie.spatialspeccopilot.model.BusyHand
import com.yannabadie.spatialspeccopilot.model.CardSpot
import com.yannabadie.spatialspeccopilot.model.aiLogSource
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.LookDownGuidePolicy
import com.yannabadie.spatialspeccopilot.model.LookDownGuideState
import com.yannabadie.spatialspeccopilot.model.MainPanel
import com.yannabadie.spatialspeccopilot.model.MainScreenLayout
import com.yannabadie.spatialspeccopilot.model.MeasurementPinSpec
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.PartMeshMode
import com.yannabadie.spatialspeccopilot.model.PartRenderScalePolicy
import com.yannabadie.spatialspeccopilot.model.CockpitLayout
import com.yannabadie.spatialspeccopilot.model.CockpitPanelId
import com.yannabadie.spatialspeccopilot.model.CockpitPanelLayout
import com.yannabadie.spatialspeccopilot.model.FloorArrowPolicy
import com.yannabadie.spatialspeccopilot.model.HeadPose
import com.yannabadie.spatialspeccopilot.model.PanelPlace
import com.yannabadie.spatialspeccopilot.model.PanelStance
import com.yannabadie.spatialspeccopilot.model.PanelStancePolicy
import com.yannabadie.spatialspeccopilot.model.PartGlide
import com.yannabadie.spatialspeccopilot.model.PartGlidePolicy
import com.yannabadie.spatialspeccopilot.model.PrimitiveKind
import com.yannabadie.spatialspeccopilot.model.RgbaColor
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SignOnTheWay
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.UsdzAssetCatalog
import com.yannabadie.spatialspeccopilot.model.UsdzPartAssetSpec
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.model.ViewerPosePolicy
import com.yannabadie.spatialspeccopilot.scene.PicoSdkSpatialSurfaceProvider
import com.yannabadie.spatialspeccopilot.scene.SceneAccessWatch
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SceneSurfacePlacementController
import com.yannabadie.spatialspeccopilot.scene.SpatialDragMode
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfaceProbeConfig
import com.yannabadie.spatialspeccopilot.scene.ViewerPoseTracker
import com.yannabadie.spatialspeccopilot.scene.toSpatialInputModality
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG_STAGE = "SpatialSpecStage"
private const val LONGEST_GLIDE_STEP_SECONDS = 1f / 30f
private const val ATTACHMENT_HEADER = "stage_header"
private const val ATTACHMENT_VERDICT = "verdict_3d"
private const val ATTACHMENT_ONBOARDING = "onboarding_banner"
private const val ATTACHMENT_SIGNOFF_CARD = "signoff_confirmation_card"
private const val ATTACHMENT_LOOK_DOWN_GUIDE = "look_down_guide"
private const val ATTACHMENT_GAZE_BAR = "gaze_surface_bar"
private const val ATTACHMENT_INSPECTOR = "inspector_panel"
private const val ATTACHMENT_COPILOT = "copilot_panel"
private const val ATTACHMENT_PIN_AVN = "pin_avn_callout"
private const val ATTACHMENT_PIN_OPT = "pin_opt_callout"

/** The panels of the screen without the engineer's tools. Its sign is the one of the cockpit. */
private val MAIN_ATTACHMENTS = mapOf(
    MainPanel.CARD to "main_card", MainPanel.CABLE_LABEL to "main_cable_label", MainPanel.LIDAR_LABEL to "main_lidar_label",
    MainPanel.PULL to "main_pull", MainPanel.EDGE_LABEL to "main_edge_label", MainPanel.SLIDE to "main_slide"
)
private const val AI_CLIENT_TIMEOUT_MS = HttpsAiRelayTransport.TOTAL_TIMEOUT_MS

/** Drag events in pixels, the unit of `SpatialDragValue.dragAmount` (SDK 6.3.4 reference): one scale, whatever the size of the event. */
internal object SpatialGestureMapper {
    /** PICO OS: 0.8 mm per dp (`persist.pixel.to.meter.ddm`), two pixels per dp (`persist.pixel.to.meter.density`). */
    const val METERS_PER_PIXEL = 0.0004f
    private const val ORBIT_DEGREES_PER_PIXEL = 0.18f

    fun mapDragToOrbitDeg(dx: Float, dy: Float): Pair<Float, Float> {
        if (!dx.isFinite() || !dy.isFinite()) return 0f to 0f
        val deltaYaw = (dx * ORBIT_DEGREES_PER_PIXEL).coerceIn(-22.0f, 22.0f)
        val deltaPitch = (-dy * ORBIT_DEGREES_PER_PIXEL * 0.65f).coerceIn(-14.0f, 14.0f)
        return deltaYaw to deltaPitch
    }

    fun mapDragToSurfaceMeters(dx: Float, dy: Float, dz: Float): Pair<Float, Float> {
        if (!dx.isFinite() || !dy.isFinite() || !dz.isFinite()) return 0f to 0f
        val effectiveZ = if (abs(dz) >= abs(dy) * 0.45f) dz else -dy
        val deltaX = (dx * METERS_PER_PIXEL).coerceIn(-0.08f, 0.08f)
        val deltaZ = (effectiveZ * METERS_PER_PIXEL).coerceIn(-0.08f, 0.08f)
        return deltaX to deltaZ
    }
}

/** One drag event, in pixels. */
internal data class DragStep(val x: Float, val y: Float, val z: Float) {
    operator fun plus(other: DragStep) = DragStep(x + other.x, y + other.y, z + other.z)
}

/**
 * The last movement of a drag is measured on the hand that has just opened. On the PICO Emulator the simulated hand opens at once: this
 * movement is 300 to 460 pixels long, and the part used to jump by eight centimetres when it was let go. A long step therefore waits for
 * the next event, and is dropped if the gesture ends there. Nothing else is lost: what waited is applied with the next step.
 */
internal class DragReleaseGuard {
    private var waiting: DragStep? = null

    /** The number of this drag. The reducer counts its whole way, and starts again with the next number. */
    var drag = 0
        private set

    private var held: Pull? = null

    /** What the hand of this drag holds. [first] tells it at the first step: what changes under the hand on the way does not change it. */
    fun holds(first: () -> Pull): Pull = held ?: first().also { held = it }

    /** What to apply now, or null when there is nothing yet. */
    fun next(step: DragStep): DragStep? {
        val before = waiting
        val long = maxOf(abs(step.x), abs(step.y), abs(step.z)) > LONG_STEP_PIXELS
        waiting = if (long) step else null
        return when {
            long -> before
            before != null -> before + step
            else -> step
        }
    }

    fun end() {
        waiting = null
        held = null
        drag++
    }

    companion object {
        /** Four centimetres on the model, eighteen degrees of turntable. */
        const val LONG_STEP_PIXELS = 100f
    }
}

/**
 * What a pinch does, from what it hits. Two invisible targets cover the whole table in use: its deck, and its marker among the tables
 * found. A pinch that misses a part falls on one of them, and must not move the model: the button of the panel centres it, a drag slides it.
 */
internal object TapPolicy {
    fun actions(
        hitPart: PartId?,
        hitCandidateId: String?,
        hitTabletop: Boolean,
        state: SpatialSpecState,
        modality: SpatialInputModality
    ): List<SpatialAction> {
        val tableInUse = state.isSurfaceLocked && (hitTabletop || hitCandidateId == state.detectedSurface.surfaceId)
        return when {
            hitPart != null -> listOf(SpatialAction.UpdateHoverFocus(hitPart, modality), SpatialAction.SelectPart(hitPart))
            tableInUse -> emptyList()
            hitCandidateId != null -> listOf(SpatialAction.SelectSurfaceCandidate(hitCandidateId))
            hitTabletop -> listOf(SpatialAction.SnapToSurface())
            else -> emptyList()
        }
    }
}

/** What a hand holds from the moment it closes until it opens. */
internal enum class Pull { MODULE, BAY, TURN, NOTHING }

/**
 * What a drag does, from what it started on. As for a pinch, the marker of the table in use counts as the table: it covers the deck. `toHead`
 * goes from the model to the head of the person, null when the headset does not give it.
 */
internal object DragPolicy {
    /**
     * On its table the whole module slides, whatever part the hand took, and the black box alone comes out. While this place is refused the box
     * slides the module too: the hand that takes it means to follow the arrow. To turn the module is one of the engineer's tools.
     */
    fun pull(hitPart: PartId?, hitCandidateId: String?, hitTabletop: Boolean, hitNothing: Boolean, state: SpatialSpecState): Pull {
        val onTable = hitTabletop || (state.isSurfaceLocked && hitCandidateId == state.detectedSurface.surfaceId)
        val slides = if (state.engineerTools) state.spatialDragMode == SpatialDragMode.SURFACE_SLIDE else hitPart != null
        return when {
            onTable || (hitPart != null && state.refusedHere) -> Pull.MODULE
            hitPart == PartId.AVIONICS_BAY -> Pull.BAY
            state.isSurfaceLocked && slides -> Pull.MODULE
            state.engineerTools && (hitPart != null || hitNothing) -> Pull.TURN
            else -> Pull.NOTHING
        }
    }

    /** One step of the drag. Null when it moves nothing. */
    fun step(pull: Pull, step: DragStep, toHead: Vec3?, state: SpatialSpecState, modality: SpatialInputModality, drag: Int): SpatialAction? = when (pull) {
        Pull.BAY -> {
            // The drag is measured in the room, the bay slides along the model, which the turntable may have turned the other way.
            val along = if (cos(Math.toRadians(state.turntableYawDeg.toDouble())) < 0.0) -step.x else step.x
            val (dx, dy) = SpatialGestureMapper.mapDragToSurfaceMeters(along, step.y, 0f)
            SpatialAction.ManuallyMoveAvionics(dx, dy, modality, drag).takeIf { dx != 0f || dy != 0f }
        }
        Pull.MODULE -> {
            val way = alongTheTable(step, toHead)
            val (dx, dz) = SpatialGestureMapper.mapDragToSurfaceMeters(way.x, 0f, way.z)
            SpatialAction.TranslateOnSurface(dx, dz, modality, drag).takeIf { dx != 0f || dz != 0f }
        }
        Pull.TURN -> {
            val (yaw, pitch) = SpatialGestureMapper.mapDragToOrbitDeg(toTheRight(step, toHead), step.y)
            SpatialAction.ManipulateOrbit(yaw, pitch, modality).takeIf { yaw != 0f || pitch != 0f }
        }
        Pull.NOTHING -> null
    }

    /**
     * The way of the hand along the table. Raised, it pushes the model away from the person, where a ray that rises meets the table; lowered, it
     * brings it back. A hand that itself goes away or comes back in the room is followed as it goes: its height does not count.
     */
    private fun alongTheTable(step: DragStep, toHead: Vec3?): DragStep {
        val distance = toHead?.let { hypot(it.x, it.z) } ?: 0f
        val (awayX, awayZ) = if (toHead == null || distance < 0.05f) 0f to -1f else -toHead.x / distance to -toHead.z / distance
        val pushed = step.x * awayX + step.z * awayZ
        val raised = if (abs(pushed) >= abs(step.y) * 0.45f) 0f else -step.y - pushed
        return DragStep(step.x + raised * awayX, 0f, step.z + raised * awayZ)
    }

    /** A drag is measured along the axes of the room. This is its part to the right of the person: the x axis in front of the model, its opposite behind it. */
    private fun toTheRight(step: DragStep, toHead: Vec3?): Float {
        val away = toHead?.let { hypot(it.x, it.z) } ?: 0f
        return if (toHead == null || away < 0.05f) step.x else (step.x * toHead.z - step.z * toHead.x) / away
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

private class AiGhostRig(
    val partId: PartId,
    val entity: ModelEntity,
    val material: UnlitMaterial,
    val frameMaterial: UnlitMaterial
)

private class SceneRigHolder {
    var stageRoot: Entity? = null
    var viewContent: SpatialViewContent? = null
    var assemblyPivot: Entity? = null
    var headerEntity: Entity? = null
    var verdictEntity: Entity? = null
    var onboardingEntity: Entity? = null
    var signOffCardEntity: Entity? = null
    var lookDownGuideEntity: Entity? = null
    var gazeBarEntity: Entity? = null
    var inspectorEntity: Entity? = null
    var copilotEntity: Entity? = null
    var selectionReticle: ModelEntity? = null
    var gazeFocusHalo: ModelEntity? = null
    var sectionPlaneRig: SectionPlaneRig? = null
    var tabletopSurfaceRig: TabletopSurfaceRig? = null
    var guidanceArrowRig: ContourLineRig? = null
    val aiGhostRigs: MutableMap<PartId, AiGhostRig> = mutableMapOf()
    val partRigs: MutableMap<PartId, PartNodeRig> = mutableMapOf()
    /** The parts still on their way in the drawing after `Apply`, and the ghosts that wait where they arrive. */
    val partGlides: MutableMap<PartId, PartGlide> = mutableMapOf()
    val arrivalGhosts: MutableSet<PartId> = mutableSetOf()
    /** The parts that the ring of the selection and the halo of the gaze go with, and where these two stand around them. */
    var ringed: Pair<PartId, Vec3>? = null
    var haloed: Pair<PartId, Vec3>? = null
    /** The pins shown, where they stand once their parts are there, and the way from the model to the room for their cards. */
    var pins: List<MeasurementPinSpec> = emptyList()
    var toRoom: (Vec3) -> Vec3 = { it }
    val pinRigs: MutableMap<String, Pin3dRig> = mutableMapOf()
    val pinCalloutEntities: MutableMap<String, Entity> = mutableMapOf()
    val entityIdToPart: MutableMap<Long, PartId> = mutableMapOf()
    val tabletopEntityIds: MutableSet<Long> = mutableSetOf()
    val surfaceCandidateMarkers: MutableList<SurfaceCandidateMarker> = mutableListOf()
    val candidateMarkerSurfaceIds: MutableMap<Long, String> = mutableMapOf()
    var panelLayout: CockpitLayout? = null
    /** From where the panels on a table are placed; none in the air, and until the head is known. */
    var panelStance: PanelStance? = null
    /** The point that each dimension card belongs to. */
    val cardPoints: MutableMap<String, Vec3> = mutableMapOf()

    /** What is shown without the engineer's tools, and null while they are out. The card keeps its place as long as it hides nothing there. */
    var mainStage: MainStage? = null
    var mainMarks: MainMarksRig? = null
    val mainPanels: MutableMap<MainPanel, Entity> = mutableMapOf()
    var cardSpot: CardSpot? = null
    var isInitialized: Boolean = false

    fun panel(id: CockpitPanelId): Entity? = when (id) {
        CockpitPanelId.HEADER -> headerEntity
        CockpitPanelId.VERDICT -> verdictEntity
        CockpitPanelId.ONBOARDING -> onboardingEntity
        CockpitPanelId.SIGN_OFF -> signOffCardEntity
        CockpitPanelId.GAZE_BAR -> gazeBarEntity
        CockpitPanelId.INSPECTOR -> inspectorEntity
        CockpitPanelId.COPILOT -> copilotEntity
    }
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
    val planner = copilotClient ?: remember(context) {
        CopilotPlannerFactory.createPlanner(context, false)
    }
    var specState by remember { mutableStateOf(SpatialSpecState()) }
    var autoSnapAfterProbe by remember { mutableStateOf(false) }
    var isPlanning by remember { mutableStateOf(false) }
    var copilotJob by remember { mutableStateOf<Job?>(null) }
    var isScaleGestureActive by remember { mutableStateOf(false) }
    val releaseGuard = remember { DragReleaseGuard() }
    val busyHand = remember { BusyHand() }
    // The only state of the head: found or lost. Where it is changes at every sample and is read from viewerPoseTracker.
    var viewerPoseKnown by remember { mutableStateOf(false) }
    var lookDownGuideVisible by remember { mutableStateOf(false) }
    var hmdRestartNonce by remember { mutableStateOf(0) }
    var needsHmdRestartOnResume by remember { mutableStateOf(false) }
    val rigHolder = remember { SceneRigHolder() }
    var signOnTheWay by remember { mutableStateOf<SignOnTheWay?>(null) }
    var glideJob by remember { mutableStateOf<Job?>(null) }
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
    val aiRelay = remember { AiFeature.relayTransport() }
    val aiFakeRelay = remember { AiFeature.isFakeRelayVisible() }
    val recordedProposals = remember(context) {
        runCatching {
            context.assets.open(RecordedProposals.ASSET_PATH).use { RecordedProposals.load(it) }
        }.getOrDefault(emptyList())
    }
    val readyAnswers = remember(context) {
        runCatching {
            context.assets.open(RecordedProposals.READY_ANSWERS_PATH).use { RecordedProposals.load(it) }
        }.getOrDefault(emptyList())
    }
    var aiSession by remember {
        mutableStateOf(
            runCatching {
                val consent = AiPreferences.loadConsent(context)
                val judgeCode = AiPreferences.loadJudgeCode(context)
                AiSession(
                    phase = if (consent && aiRelay != null) AiPhase.READY else AiPhase.OFF,
                    judgeCode = judgeCode
                )
            }.getOrDefault(AiSession())
        )
    }
    val aiTransport = remember { aiRelay?.let { relay -> ConsentGate(relay) { aiSession.geminiIsOn } } }
    var aiJob by remember { mutableStateOf<Job?>(null) }
    var aiHealthJob by remember { mutableStateOf<Job?>(null) }
    var panelsShown by remember { mutableStateOf(true) }
    var aiSentRequestJson by remember { mutableStateOf<String?>(null) }
    var promptDraft by remember { mutableStateOf("") }
    var mainPath by remember { mutableStateOf(MainPath()) }
    // The search that is going on, by its number: a new one starts before the end of the old one is heard.
    var searchGoingOn by remember { mutableStateOf<Int?>(null) }

    /** Its late answer must not replace what came after: a cancelled request, a refusal, a judge code, a network that slept too. */
    fun stopServiceCheck() {
        aiHealthJob?.cancel()
        aiHealthJob = null
    }

    fun interruptAi() {
        aiJob?.cancel()
        aiJob = null
        if (aiSession.phase == AiPhase.WAITING) {
            aiSession = reduceAiSession(aiSession, AiEvent.Interrupted)
        }
    }

    DisposableEffect(lifecycleOwner, audioController, hmdTrackingProvider) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> audioController.onLifecyclePause()
                Lifecycle.Event.ON_STOP -> {
                    audioController.onLifecyclePause()
                    interruptAi()
                    stopServiceCheck()
                    // Real background/sleep: invalidate the pose and restart tracking on resume.
                    // (Permission dialogs only pause, they must not restart/invalidate the HMD stream.)
                    needsHmdRestartOnResume = true
                    viewerPoseKnown = false
                    viewerPoseTracker.poseAvailable = false
                    // The end of a two-handed gesture may never be heard: without this, no drag would move anything after the sleep.
                    isScaleGestureActive = false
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
        val revBSwitched = (action is SpatialAction.SetDesignVariant &&
            action.variant == DesignVariant.REV_B_MITIGATED) ||
            (action == SpatialAction.ToggleDesignVariant &&
                previous.designVariant == DesignVariant.REV_A_BASELINE)
        if (action == SpatialAction.ResetWorkspace || revBSwitched) {
            interruptAi()
        }
        val effectiveAction: SpatialAction = if (action is SpatialAction.RequestSignOffExport) {
            val dispatchResult = com.yannabadie.spatialspeccopilot.model.SignOffExportDispatchHandler.handle(previous) { stateToWrite ->
                signOffExporter.exportToFilesDir(stateToWrite, context.filesDir)
            }
            if (dispatchResult.isWarning) {
                Log.w(TAG_STAGE, dispatchResult.logMessage)
            } else {
                Log.i(
                    TAG_STAGE,
                    dispatchResult.logMessage
                )
            }
            dispatchResult.action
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
            val decision = com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
                .diagnosisDecision(previous, next, effectiveAction)
            val previousSeq = previous.intentLog.firstOrNull()?.sequence ?: 0
            val decisionEntry = next.intentLog.firstOrNull { it.sequence > previousSeq }
            val caseId = decisionEntry?.caseId
                ?: proposal?.caseId
                ?: next.activeGeometryCaseId
                ?: "none"
            val diagnosisSource = decisionEntry?.source ?: aiLogSource(proposal?.ai).source
            Log.i(
                TAG_STAGE,
                "DIAGNOSIS action=${effectiveAction.toDslString()} decision=$decision " +
                    "source=$diagnosisSource caseId=$caseId " +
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
                    "surfaceId=${next.detectedSurface.surfaceId} anchorUuid=${next.detectedSurface.anchorUuid ?: "none"} tableY=${next.detectedSurface.elevationYMeters} " +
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
        val glides = if (effectiveAction == SpatialAction.ConfirmCopilotProposal) PartGlidePolicy.starts(previous, next) else emptyMap()
        signOnTheWay = SignOnTheWay.next(signOnTheWay, previous, next, glides)
        if (glides.isNotEmpty()) {
            rigHolder.partGlides.putAll(glides)
            // One way at a time: the new one takes along what was still on its way.
            glideJob?.cancel()
            glideJob = coroutineScope.launch {
                glideParts(rigHolder)
                signOnTheWay = null
            }
        }
        val sceneVerdict = com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy.evaluate(next)
        Log.i(
            TAG_STAGE,
            "SCENE_VERDICT tone=${sceneVerdict.tone.name} visible=${sceneVerdict.visible} " +
                "isolation=${next.isolatedPartIds.joinToString("+") { it.name }.ifEmpty { "none" }} " +
                "section=${next.sectionCutEnabled} scale=${next.assemblyScale} " +
                "action=${effectiveAction.toDslString()} pending=${next.pendingProposal != null} activeCase=${next.activeGeometryCaseId ?: "none"}"
        )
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
            specState.knowsATable -> {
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

    // Refused, then allowed later in the system settings: do as after `Allow`.
    LaunchedEffect(specState.surfacePermissionState) {
        val given = SceneAccessWatch.awaitGranted(
            known = { specState.surfacePermissionState },
            active = { lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) },
            access = hasSpatialPermissionNow
        )
        if (given) {
            Log.i(TAG_STAGE, "PERMISSION_GRANTED_MEANWHILE -> search for the table, as after Allow")
            autoSnapAfterProbe = true
            dispatch(SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.GRANTED))
        }
    }

    LaunchedEffect(surfaceController, specState.surfaceProbeConfig, specState.surfaceScanNonce) {
        if (specState.surfacePermissionState == SurfacePermissionState.DENIED) {
            autoSnapAfterProbe = false
            searchGoingOn = null
            return@LaunchedEffect
        }
        surfaceProvider.probeConfig = specState.surfaceProbeConfig
        searchGoingOn = specState.surfaceScanNonce.takeIf { hasSpatialPermissionNow() }
        val outcome = surfaceController.resolveHorizontalSurface()
        searchGoingOn = null
        if (specState.surfacePermissionState == SurfacePermissionState.DENIED) {
            autoSnapAfterProbe = false
            return@LaunchedEffect
        }
        if (!hasSpatialPermissionNow() && (
                specState.surfacePermissionState == SurfacePermissionState.GRANTED ||
                    outcome.capabilities.hasSpatialDataPermission
                )
        ) {
            autoSnapAfterProbe = false
            dispatch(SpatialAction.SurfacePermissionLost)
            return@LaunchedEffect
        }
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
            if (specState.surfacePermissionState != SurfacePermissionState.DENIED && hasSpatialPermissionNow()) {
                dispatch(SpatialAction.SnapToSurface(outcome.surface))
            }
        }
    }

    LaunchedEffect(
        surfaceProvider,
        specState.isSurfaceLocked,
        specState.detectedSurface.surfaceId,
        specState.detectedSurface.source,
        specState.detectedSurface.anchorUuid,
        specState.surfacePermissionState
    ) {
        if (!specState.isSurfaceLocked || !specState.detectedSurface.isDetected) {
            return@LaunchedEffect
        }
        val uuid = specState.detectedSurface.anchorUuid ?: return@LaunchedEffect
        val source = specState.detectedSurface.source
        val surfaceId = specState.detectedSurface.surfaceId
        val effectKey = "surface=$surfaceId|source=${source.name}|anchor=$uuid|" +
            "permission=${specState.surfacePermissionState.name}"
        com.yannabadie.spatialspeccopilot.scene.runAnchorPresenceWatch(
            effectKey = effectKey,
            ownership = surfaceProvider.trackingOwnership,
            stop = { name -> surfaceProvider.stopTrackingManager(name) },
            verify = { surfaceProvider.verifyAnchorPresence(uuid, source, effectKey) },
            cadenceMs = 5_000L,
            clockMs = { SystemClock.elapsedRealtime() },
            onPresence = { presence ->
                if (BuildConfig.DEBUG) {
                    Log.i(
                        TAG_STAGE,
                        "ANCHOR_PRESENCE surfaceId=$surfaceId source=${source.name} anchorUuid=$uuid " +
                            "present=${presence.present} verificationOk=${presence.verificationOk} " +
                            "state=${presence.state.name} origin=${presence.origin}"
                    )
                    if (presence.startedTrackingManagers.isNotEmpty()) {
                        Log.i(
                            TAG_STAGE,
                            "ANCHOR_PRESENCE_TRACKING started managers=" +
                                presence.startedTrackingManagers.sorted().joinToString(",")
                        )
                    }
                }
            },
            onHold = { presence ->
                if (BuildConfig.DEBUG) {
                    Log.i(
                        TAG_STAGE,
                        "ANCHOR_PRESENCE_HOLD surfaceId=$surfaceId anchorUuid=$uuid " +
                            "poseKept=true origin=${presence.origin}"
                    )
                }
            },
            onAbsent = {
                if (specState.isSurfaceLocked && specState.detectedSurface.surfaceId == surfaceId) {
                    if (!hasSpatialPermissionNow()) {
                        Log.i(TAG_STAGE, "PERMISSION_REVOKED surfaceId=$surfaceId -> PERMISSION_REQUIRED (not TABLE_LOST)")
                        dispatch(SpatialAction.SurfacePermissionLost)
                    } else {
                        dispatch(SpatialAction.SurfaceLost)
                    }
                }
            },
            onStopped = { report ->
                if (BuildConfig.DEBUG) {
                    Log.i(
                        TAG_STAGE,
                        "ANCHOR_PRESENCE_TRACKING stopped managers=${report.stopped.sorted().joinToString(",")}"
                    )
                    if (report.failed.isNotEmpty()) {
                        Log.i(
                            TAG_STAGE,
                            "ANCHOR_PRESENCE_TRACKING stop failed managers=${report.failed.sorted().joinToString(",")}"
                        )
                    }
                }
            }
        )
    }

    LaunchedEffect(hmdTrackingProvider, hmdRestartNonce) {
        viewerPoseKnown = false
        viewerPoseTracker.pitchDegrees = Float.NaN
        viewerPoseTracker.poseAvailable = false
        runCatching { hmdTrackingProvider.stop() }
        if (!specState.surfaceViewerPoseAvailable) {
            // keep reducer aligned with missing pose from the start of each tracking session
        } else {
            dispatch(
                SpatialAction.UpdateViewerPose(viewerPoseTracker.contentXMeters, viewerPoseTracker.contentZMeters, false)
            )
        }
        val started = runCatching { hmdTrackingProvider.start() }
        Log.i(
            TAG_STAGE,
            "HMD_PROVIDER started=${started.isSuccess} support=${runCatching { hmdTrackingProvider.supportState.name }.getOrDefault("UNAVAILABLE")} " +
                "state=${runCatching { hmdTrackingProvider.state.name }.getOrDefault("UNAVAILABLE")} restartNonce=$hmdRestartNonce"
        )
        var lastSent: Vec3? = null
        var lastHeading = 0f
        var poseWasAvailable = false
        var glide: Job? = null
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
                    val rawRotation = data.hmdPose.rotation
                    val convertedRotation = if (stageRoot != null) {
                        runCatching { stageRoot.convertRotationFrom(rawRotation, null) }.getOrNull() ?: rawRotation
                    } else {
                        rawRotation
                    }
                    val forwardVector = if (convertedRotation.isFinite()) {
                        runCatching { convertedRotation.rotateVector(Vector3(0f, 0f, -1f)) }.getOrNull()
                    } else {
                        null
                    }
                    val here = Vec3(converted.x, converted.y, converted.z)
                    val forward = forwardVector?.takeIf { it.isFinite() }?.let { Vec3(it.x, it.y, it.z) }
                    val pitch = forward?.let(LookDownGuidePolicy::pitchDegreesFromForward) ?: Float.NaN
                    viewerPoseTracker.contentXMeters = converted.x
                    viewerPoseTracker.contentYMeters = converted.y
                    viewerPoseTracker.contentZMeters = converted.z
                    if (forward != null) viewerPoseTracker.forward = forward
                    viewerPoseTracker.pitchDegrees = pitch
                    viewerPoseTracker.poseAvailable = true
                    viewerPoseKnown = true
                    // The panels around a module on a table face the eye. They go after it here, without drawing the stage again.
                    val stance = rigHolder.panelStance
                    val pivot = rigHolder.panelLayout?.pivot
                    if (stance != null && pivot != null && glide?.isActive != true &&
                        PanelStancePolicy.mustMove(stance, viewerPoseTracker.head, pivot, busyHand.isBusy(SystemClock.elapsedRealtime()))
                    ) {
                        glide = launch { glidePanels(rigHolder, viewerPoseTracker, busyHand) }
                    }
                    // So does the arrow that leads to a table too far.
                    if (specState.surfaceFarTable != null) {
                        rigHolder.guidanceArrowRig?.let { updateGuidanceArrowRig(it, specState, viewerPoseTracker.head) }
                    }
                    val heading = ViewerPosePolicy.headingDegrees(viewerPoseTracker.forward, last = lastHeading)
                    if (!poseWasAvailable || ViewerPosePolicy.movedEnough(lastSent, here, specState) ||
                        ViewerPosePolicy.turnedEnough(lastHeading, heading, specState)
                    ) {
                        val last = lastSent
                        if (!poseWasAvailable || last == null ||
                            abs(here.x - last.x) > 0.04f ||
                            abs(here.y - last.y) > 0.04f ||
                            abs(here.z - last.z) > 0.04f
                        ) {
                            Log.i(
                                TAG_STAGE,
                                "HMD_POSE raw=(${String.format(Locale.US, "%.3f,%.3f,%.3f", raw.x, raw.y, raw.z)}) " +
                                    "content=(${String.format(Locale.US, "%.3f,%.3f,%.3f", converted.x, converted.y, converted.z)}) " +
                                    "pitch=${String.format(Locale.US, "%.1f", pitch)} poseAvailable=true"
                            )
                        }
                        poseWasAvailable = true
                        lastSent = here
                        lastHeading = heading
                        dispatch(SpatialAction.UpdateViewerPose(converted.x, converted.z, true, heading))
                    }
                }
            }.onFailure { err ->
                Log.w(TAG_STAGE, "HMD_POSE stream failed: ${err.message}")
            }
        } finally {
            viewerPoseKnown = false
            viewerPoseTracker.pitchDegrees = Float.NaN
            lookDownGuideVisible = false
            viewerPoseTracker.poseAvailable = false
            Log.i(
                TAG_STAGE,
                "HMD_POSE unavailable poseAvailable=false · look-down guide suspended and 2.5 m range rule suspended until pose returns"
            )
            if (isActive) {
                dispatch(
                    SpatialAction.UpdateViewerPose(viewerPoseTracker.contentXMeters, viewerPoseTracker.contentZMeters, false)
                )
            }
            runCatching { hmdTrackingProvider.stop() }
        }
    }

    // One guide per seating: it is possible again when the model leaves the table, changes table or after `Rescan`.
    LaunchedEffect(
        specState.isSurfaceLocked,
        specState.detectedSurface.isDetected,
        specState.detectedSurface.surfaceId,
        specState.surfaceScanNonce
    ) {
        lookDownGuideVisible = false
        val seated = specState.isSurfaceLocked && specState.detectedSurface.isDetected
        if (!seated) {
            updateLookDownGuideEntity(rigHolder, visible = false, head = viewerPoseTracker.head)
            return@LaunchedEffect
        }
        var policyState = LookDownGuideState()
        try {
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                val head = viewerPoseTracker.head
                val next = LookDownGuidePolicy.next(
                    current = policyState,
                    nowMs = now,
                    state = specState,
                    head = head,
                    poseAvailable = viewerPoseKnown,
                    pitchDegrees = viewerPoseTracker.pitchDegrees
                )
                if (next.visible != policyState.visible) {
                    Log.i(
                        TAG_STAGE,
                        "LOOK_DOWN_GUIDE visible=${next.visible} " +
                            "pitch=${String.format(Locale.US, "%.1f", viewerPoseTracker.pitchDegrees)} " +
                            "seated=${specState.isSurfaceLocked && specState.detectedSurface.isDetected} poseKnown=$viewerPoseKnown"
                    )
                    lookDownGuideVisible = next.visible
                }
                policyState = next
                updateLookDownGuideEntity(rigHolder, visible = next.visible, head = head)
                delay(16L)
            }
        } finally {
            lookDownGuideVisible = false
            updateLookDownGuideEntity(rigHolder, visible = false, head = viewerPoseTracker.head)
        }
    }

    val runCopilotPrompt: (String, CopilotScenarioId?) -> Unit = runPrompt@{ prompt, hint ->
        if (prompt.isBlank() || !aiSession.takesSentences(isPlanning)) return@runPrompt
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
                    // Never the sentence itself, in any build: PRIVACY.md says so.
                    Log.i(
                        TAG_STAGE,
                        "Copilot prompt not recognized (no changes), ${request.prompt.length} characters, " +
                            "${SystemClock.elapsedRealtime() - started}ms"
                    )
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

    suspend fun computeComparison(
        exchange: AiExchange,
        proposal: DiagnosisProposal?,
        snapshot: SpatialSpecState
    ) {
        val offline = runCatching {
            OfflineGeometryCopilotClient().generatePlan(
                SpatialCopilotRequest.fromState(snapshot, exchange.sentence)
            )
        }.getOrNull() ?: return
        val comparison = AiCardText.comparison(snapshot, offline, proposal, exchange.sentence)
        aiSession = reduceAiSession(aiSession, AiEvent.Compared(comparison))
    }

    fun dispatchRecorded(exchange: AiExchange, stateAtReplay: SpatialSpecState) {
        val before = aiSession
        val next = reduceAiSession(before, AiEvent.RecordedChosen(exchange))
        if (next == before && before.phase == AiPhase.WAITING) return
        aiSession = next
        val entry = (recordedProposals + readyAnswers).firstOrNull { it.exchange() == exchange } ?: return
        val action = entry.replay(stateAtReplay) ?: return
        dispatch(action)
        if (aiSession.wantsComparison) {
            coroutineScope.launch {
                computeComparison(exchange, action.proposal, stateAtReplay)
            }
        }
    }

    val handleAiEvent: (AiCardEvent) -> Unit = handler@{ event ->
        when (event) {
            AiCardEvent.TurnOnPressed -> {
                aiSession = reduceAiSession(aiSession, AiEvent.TurnOnPressed)
            }

            AiCardEvent.ConsentGiven -> {
                AiPreferences.saveConsent(context, true)
                aiSession = reduceAiSession(aiSession, AiEvent.ConsentGiven)
                val transport = aiTransport
                if (transport != null) {
                    val judgeCodePresent = aiSession.judgeCode != null
                    stopServiceCheck()
                    aiHealthJob = coroutineScope.launch {
                        val failure = runHealthCheck(transport, judgeCodePresent, AI_HEALTH_TIMEOUT_MS)
                        aiSession = reduceAiSession(aiSession, AiEvent.ServiceChecked(failure))
                    }
                }
            }

            AiCardEvent.ConsentDeclined -> {
                AiPreferences.saveConsent(context, false)
                aiSession = reduceAiSession(aiSession, AiEvent.ConsentDeclined)
            }

            AiCardEvent.TurnedOff -> {
                aiJob?.cancel()
                aiJob = null
                stopServiceCheck()
                AiPreferences.saveConsent(context, false)
                aiSession = reduceAiSession(aiSession, AiEvent.TurnedOff)
                aiSentRequestJson = null
                if (latestState.pendingProposal?.ai != null) dispatch(SpatialAction.DismissCopilotProposal)
            }

            is AiCardEvent.LevelChosen -> {
                aiSession = reduceAiSession(aiSession, AiEvent.LevelChosen(event.level))
            }

            is AiCardEvent.JudgeCodeSaved -> {
                stopServiceCheck()
                AiPreferences.saveJudgeCode(context, event.code)
                aiSession = reduceAiSession(aiSession, AiEvent.JudgeCodeSaved(event.code))
            }

            is AiCardEvent.AskPressed -> {
                val transport = aiTransport ?: return@handler
                when (val start = startAiAsk(aiSession, AiEvent.AskPressed(event.requestJson, event.nowMs))) {
                    is AiAskStart.NotSent -> aiSession = start.session
                    is AiAskStart.Send -> {
                        stopServiceCheck()
                        aiSession = start.session
                        aiSentRequestJson = event.requestJson
                        val attempt = aiSession.attempt
                        val level = aiSession.level
                        val judgeCode = aiSession.judgeCode
                        val sentence = runCatching {
                            PureKotlinJson.parse(event.requestJson)
                                .asObjectOrThrow("request")
                                .requireString("sentence")
                        }.getOrDefault("")
                        aiJob?.cancel()
                        aiJob = coroutineScope.launch {
                            val startedAtMs = SystemClock.elapsedRealtime()
                            val result = try {
                                withTimeoutOrNull(AI_CLIENT_TIMEOUT_MS) {
                                    transport.propose(event.requestJson, judgeCode)
                                } ?: AiRelayResult.Failure(AiFailure.TimedOutClient)
                            } catch (cancelled: CancellationException) {
                                Log.i(
                                    TAG_STAGE,
                                    AiRelayLog.line(
                                        attempt = attempt,
                                        outcome = "CANCELLED",
                                        http = null,
                                        elapsedMs = SystemClock.elapsedRealtime() - startedAtMs,
                                        requestId = null,
                                        verdict = null
                                    )
                                )
                                throw cancelled
                            } catch (_: Throwable) {
                                AiRelayResult.Failure(AiFailure.ServiceUnreachable)
                            }
                            val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
                            when (result) {
                                is AiRelayResult.Failure -> {
                                    Log.i(
                                        TAG_STAGE,
                                        AiRelayLog.line(
                                            attempt = attempt,
                                            outcome = AiRelayLog.outcome(result.failure),
                                            http = null,
                                            elapsedMs = elapsedMs,
                                            requestId = null,
                                            verdict = null
                                        )
                                    )
                                    aiSession = reduceAiSession(
                                        aiSession,
                                        AiEvent.Failed(attempt, result.failure)
                                    )
                                }
                                is AiRelayResult.Answer -> {
                                    when (val parsed = ChangeRequestParser.parse(result.envelope.modelOutput)) {
                                        is ChangeRequestParse.Invalid -> {
                                            Log.i(
                                                TAG_STAGE,
                                                AiRelayLog.line(
                                                    attempt = attempt,
                                                    outcome = "INVALID_PROPOSAL",
                                                    http = 200,
                                                    elapsedMs = elapsedMs,
                                                    requestId = result.envelope.requestId,
                                                    verdict = null
                                                )
                                            )
                                            aiSession = reduceAiSession(
                                                aiSession,
                                                AiEvent.Failed(attempt, AiFailure.InvalidProposal)
                                            )
                                        }
                                        is ChangeRequestParse.Ok -> {
                                            val exchange = AiExchange(
                                                source = AiSource.entries.first { it.wire == "LIVE" },
                                                sentence = sentence,
                                                level = level,
                                                requestJson = event.requestJson,
                                                envelope = result.envelope,
                                                capturedAtUtc = Instant.now()
                                                    .truncatedTo(ChronoUnit.SECONDS).toString()
                                            )
                                            val accepted = reduceAiSession(
                                                aiSession,
                                                AiEvent.Answered(attempt, exchange)
                                            )
                                            if (accepted != aiSession) {
                                                aiSession = accepted
                                                val verification = ProposalVerifier.verify(
                                                    sentence,
                                                    level,
                                                    parsed.value
                                                )
                                                val stateAtAnswer = latestState
                                                val action = AiProposalBuilder.build(
                                                    state = stateAtAnswer,
                                                    exchange = exchange,
                                                    request = parsed.value,
                                                    verification = verification
                                                )
                                                Log.i(
                                                    TAG_STAGE,
                                                    AiRelayLog.line(
                                                        attempt = attempt,
                                                        outcome = "OK",
                                                        http = 200,
                                                        elapsedMs = elapsedMs,
                                                        requestId = result.envelope.requestId,
                                                        verdict = action.proposal.ai?.verdict?.name
                                                    )
                                                )
                                                dispatch(action)
                                                if (aiSession.wantsComparison) {
                                                    computeComparison(
                                                        exchange,
                                                        action.proposal,
                                                        stateAtAnswer
                                                    )
                                                }
                                            } else {
                                                Log.i(
                                                    TAG_STAGE,
                                                    AiRelayLog.line(
                                                        attempt = attempt,
                                                        outcome = "IGNORED",
                                                        http = 200,
                                                        elapsedMs = elapsedMs,
                                                        requestId = result.envelope.requestId,
                                                        verdict = null
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AiCardEvent.Cancel -> {
                aiJob?.cancel()
                aiJob = null
                aiSession = reduceAiSession(aiSession, AiEvent.Interrupted)
            }

            is AiCardEvent.SameSentenceOffline -> {
                val cleaned = AiRequestSerializer.cleanSentence(event.sentence)
                if (cleaned.isNotEmpty()) {
                    coroutineScope.launch {
                        val snapshot = latestState
                        val offline = runCatching {
                            OfflineGeometryCopilotClient().generatePlan(
                                SpatialCopilotRequest.fromState(snapshot, cleaned)
                            )
                        }.getOrNull() ?: return@launch
                        val comparison = AiCardText.comparison(
                            snapshot,
                            offline,
                            snapshot.pendingProposal,
                            cleaned
                        )
                        aiSession = reduceAiSession(aiSession, AiEvent.Compared(comparison))
                    }
                }
            }

            is AiCardEvent.RecordedChosen -> {
                val entry = (recordedProposals + readyAnswers).firstOrNull { it.id == event.id } ?: return@handler
                dispatchRecorded(entry.exchange(), latestState)
            }

            AiCardEvent.ApplyProposal -> {
                aiJob?.cancel()
                aiJob = null
                dispatch(SpatialAction.ConfirmCopilotProposal)
                aiSession = reduceAiSession(aiSession, AiEvent.ProposalClosed)
                aiSentRequestJson = null
            }

            AiCardEvent.DismissProposal -> {
                dispatch(SpatialAction.DismissCopilotProposal)
                aiSession = reduceAiSession(aiSession, AiEvent.ProposalClosed)
                aiSentRequestJson = null
            }

            AiCardEvent.CloseProposal -> {
                dispatch(SpatialAction.DismissCopilotProposal)
                aiSession = reduceAiSession(aiSession, AiEvent.ProposalClosed)
                aiSentRequestJson = null
            }
        }
    }

    val mainInputs = MainInputs(specState, aiSession, mainPath, searching = searchGoingOn != null, liveAvailable = aiTransport != null)

    /** The only way out for a sentence of the card. It goes through the same handler as the button of the tools. */
    fun sendFromTheCard(sentence: String) {
        val request = MainScreen.request(mainInputs, sentence) ?: return
        handleAiEvent(AiCardEvent.LevelChosen(DesignLevel.ALLOW_REDESIGN))
        handleAiEvent(AiCardEvent.AskPressed(request, SystemClock.elapsedRealtime()))
    }

    val pressMain: (MainPress) -> Unit = { press ->
        when (press) {
            MainPress.Place -> if (hasSpatialPermissionNow()) requestSnapSurface() else requestScenePermission()
            MainPress.SearchAgain -> requestRescan()
            MainPress.StayWithoutTable -> if (specState.isSurfaceLocked) dispatch(SpatialAction.FloatInStage)
            MainPress.AskTheAi -> if (!aiSession.geminiIsOn) handleAiEvent(AiCardEvent.TurnOnPressed)
            is MainPress.Choose -> if (MainScreen.asksLive(mainInputs)) {
                sendFromTheCard(press.request.sentence)
            } else {
                handleAiEvent(AiCardEvent.RecordedChosen(press.request.recordedId))
            }
            MainPress.ChooseTooMuch -> handleAiEvent(AiCardEvent.RecordedChosen(MainScreen.TOO_MUCH_ID))
            is MainPress.Correct -> {
                handleAiEvent(AiCardEvent.CloseProposal)
                if (!aiSession.geminiIsOn) handleAiEvent(AiCardEvent.TurnOnPressed)
            }
            MainPress.Send -> sendFromTheCard(mainPath.draft)
            MainPress.TurnOn -> handleAiEvent(AiCardEvent.ConsentGiven)
            MainPress.NotNow -> handleAiEvent(AiCardEvent.ConsentDeclined)
            MainPress.TurnOff -> handleAiEvent(AiCardEvent.TurnedOff)
            MainPress.Cancel -> handleAiEvent(AiCardEvent.Cancel)
            MainPress.Apply -> handleAiEvent(AiCardEvent.ApplyProposal)
            MainPress.Close -> handleAiEvent(AiCardEvent.CloseProposal)
            MainPress.ShowWhole -> MainScreen.wholeAgain(specState).forEach { dispatch(it) }
            MainPress.ShowWhatFits -> MainScreen.whatFits(specState)?.second?.forEach { dispatch(it) }
            MainPress.FirstDesign -> dispatch(SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE))
            MainPress.StartAgain -> MainScreen.fromTheStart(specState).forEach { dispatch(it) }
            MainPress.Save -> dispatch(SpatialAction.RequestSignOffExport)
            MainPress.SavedSeen -> dispatch(SpatialAction.DismissSignOffCard)
            MainPress.Replay, MainPress.Write, MainPress.TryLive, MainPress.Back, MainPress.ConsentDetails -> Unit
        }
        mainPath = mainPath.after(press)
    }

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

    val avnPin = specState.measurementPins.first { it.partId == PartId.AVIONICS_BAY }
    val optPin = specState.measurementPins.first { it.partId == PartId.LIDAR_DOME }
    val geminiCardOpen = aiSession.phase != AiPhase.OFF || specState.pendingProposal?.ai != null
    val tools = specState.engineerTools
    val mainStage = if (tools) null else MainStage.of(mainInputs)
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
                        TapPolicy.actions(
                            hitPart = hitPart,
                            hitCandidateId = hitCandidate,
                            hitTabletop = isEntityInSet(tapValue.targetEntity, rigHolder.tabletopEntityIds),
                            state = latestState,
                            modality = modality
                        ).forEach { currentDispatch(it) }
                    }
                )
            }
            .pointerInput(context) {
                detectSpatialDragGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    // The end of the drag before may never have been heard.
                    onDragStart = { _, _ -> releaseGuard.end() },
                    onDragEnd = {
                        releaseGuard.end()
                        busyHand.lets(SystemClock.elapsedRealtime())
                        settleTheCard(rigHolder)
                    },
                    onDragCancel = {
                        releaseGuard.end()
                        busyHand.lets(SystemClock.elapsedRealtime())
                        settleTheCard(rigHolder)
                    },
                    onDrag = { dragValue ->
                        busyHand.presses(SystemClock.elapsedRealtime())
                        if (isScaleGestureActive) return@detectSpatialDragGesture
                        val step = releaseGuard.next(DragStep(dragValue.dragAmount.x, dragValue.dragAmount.y, dragValue.dragAmount.z))
                            ?: return@detectSpatialDragGesture
                        val pull = releaseGuard.holds {
                            DragPolicy.pull(
                                hitPart = resolvePartFromTappedEntity(dragValue.targetEntity, rigHolder.entityIdToPart),
                                hitCandidateId = resolveSurfaceCandidateId(dragValue.targetEntity, rigHolder.candidateMarkerSurfaceIds),
                                hitTabletop = isEntityInSet(dragValue.targetEntity, rigHolder.tabletopEntityIds),
                                hitNothing = dragValue.targetEntity == null,
                                state = latestState
                            )
                        }
                        DragPolicy.step(
                            pull = pull,
                            step = step,
                            toHead = rigHolder.panelLayout?.pivot?.takeIf { viewerPoseTracker.poseAvailable }?.let { viewerPoseTracker.head.position - it },
                            state = latestState,
                            modality = dragValue.interactionKind.toSpatialInputModality(),
                            drag = releaseGuard.drag
                        )?.let { currentDispatch(it) }
                    }
                )
            }
            .pointerInput(context) {
                detectSpatialScaleGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onScaleStart = {
                        // Without the tools the module keeps its true size, and the first hand goes on with what it holds.
                        if (latestState.engineerTools) {
                            isScaleGestureActive = true
                            // A step of the first hand still waiting would be added to the drag that follows this gesture.
                            releaseGuard.end()
                        }
                    },
                    onScaleEnd = {
                        isScaleGestureActive = false
                        busyHand.lets(SystemClock.elapsedRealtime())
                    },
                    onScaleCancel = {
                        isScaleGestureActive = false
                        busyHand.lets(SystemClock.elapsedRealtime())
                    },
                    onScale = { scaleValue ->
                        busyHand.presses(SystemClock.elapsedRealtime())
                        val factor = scaleValue.scaleValue
                        if (isScaleGestureActive && factor.isFinite() && abs(factor - 1.0f) > 0.004f) {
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
            applyStateToRig(
                state = specState,
                holder = rigHolder,
                head = if (viewerPoseKnown) viewerPoseTracker.head else null,
                lookDownGuideVisible = lookDownGuideVisible,
                panelsShown = panelsShown,
                geminiCardOpen = geminiCardOpen,
                main = mainStage,
                handBusy = busyHand.isBusy(SystemClock.elapsedRealtime())
            )
        },
        attachments = {
            pressablePanel(id = MAIN_ATTACHMENTS.getValue(MainPanel.CARD), hand = busyHand, shown = !tools) {
                mainStage?.let { MainCardPanel(it.card, mainPath, aiSession.startedAtMs, pressMain, { text -> mainPath = mainPath.copy(draft = text) }, { on -> dispatch(SpatialAction.SetEngineerTools(on)) }) }
            }
            for ((index, panel) in listOf(MainPanel.CABLE_LABEL, MainPanel.LIDAR_LABEL).withIndex()) {
                AttachmentPanel(id = MAIN_ATTACHMENTS.getValue(panel)) {
                    mainStage?.labels?.getOrNull(index)?.let { GapLabelPanel(it, panel) } ?: NothingHere()
                }
            }
            AttachmentPanel(id = MAIN_ATTACHMENTS.getValue(MainPanel.EDGE_LABEL)) {
                mainStage?.scene?.edge?.let { EdgeLabelPanel(it.distance) } ?: NothingHere()
            }
            for ((panel, words) in listOf(MainPanel.PULL to MainScreen.PULL, MainPanel.SLIDE to MainScreen.SLIDE)) {
                AttachmentPanel(id = MAIN_ATTACHMENTS.getValue(panel)) {
                    if (mainStage != null && panel in mainStage.shown) PillPanel(panel, words) else NothingHere()
                }
            }
            pressablePanel(id = ATTACHMENT_HEADER, hand = busyHand, shown = tools) {
                StageHeaderBanner(state = specState, onAction = dispatch)
            }
            AttachmentPanel(id = ATTACHMENT_VERDICT) {
                SceneVerdict3DPanel(verdict = mainStage?.sign ?: signOnTheWay?.before ?: SceneVerdictPolicy.evaluate(specState))
            }
            pressablePanel(id = ATTACHMENT_ONBOARDING, hand = busyHand, shown = tools) {
                SpatialOnboardingBanner(
                    onRequestPermission = requestScenePermission,
                    onDismiss = { dispatch(SpatialAction.DismissOnboarding) }
                )
            }
            pressablePanel(id = ATTACHMENT_SIGNOFF_CARD, hand = busyHand, shown = tools) {
                SignOffBriefConfirmationCard(
                    brief = specState.lastSignOffBrief ?: defaultPreviewSignOff,
                    onDismiss = { dispatch(SpatialAction.DismissSignOffCard) }
                )
            }
            AttachmentPanel(id = ATTACHMENT_LOOK_DOWN_GUIDE) {
                LookDownGuidePanel(shown = lookDownGuideVisible)
            }
            pressablePanel(id = ATTACHMENT_GAZE_BAR, hand = busyHand, shown = tools) {
                GazeAndSurfaceControlBar(
                    state = specState,
                    onAction = dispatch,
                    onRequestScenePermission = requestScenePermission,
                    onScanSurface = requestSnapSurface,
                    panelsShown = panelsShown,
                    onPanelsShownChange = { panelsShown = it }
                )
            }
            pressablePanel(id = ATTACHMENT_INSPECTOR, hand = busyHand, shown = tools) {
                InspectorPanel(
                    state = specState,
                    onAction = dispatch,
                    onRequestScenePermission = requestScenePermission,
                    onScanSurface = requestSnapSurface,
                    onRescanSurface = requestRescan
                )
            }
            pressablePanel(id = ATTACHMENT_COPILOT, hand = busyHand, shown = tools) {
                CopilotPanel(
                    state = specState,
                    scenarios = planner.presetScenarios,
                    onAction = dispatch,
                    onRunScenario = runScenario,
                    onRunPrompt = { promptText -> runCopilotPrompt(promptText, null) },
                    isPlanning = isPlanning,
                    onExportSignOff = { dispatch(SpatialAction.RequestSignOffExport) },
                    aiState = AiCardState(
                        session = aiSession,
                        liveAvailable = aiTransport != null,
                        fakeRelay = aiFakeRelay,
                        recorded = recordedProposals,
                        isPlanning = isPlanning,
                        sentRequestJson = aiSentRequestJson
                    ),
                    onAiEvent = handleAiEvent,
                    promptDraft = promptDraft,
                    onPromptDraft = { promptDraft = it }
                )
            }
            pressablePanel(id = ATTACHMENT_PIN_AVN, hand = busyHand, shown = tools) {
                MeasurementPinCalloutCard(
                    pin = avnPin,
                    onSelectPart = { dispatch(SpatialAction.SelectPart(avnPin.partId)) }
                )
            }
            pressablePanel(id = ATTACHMENT_PIN_OPT, hand = busyHand, shown = tools) {
                MeasurementPinCalloutCard(
                    pin = optPin,
                    onSelectPart = { dispatch(SpatialAction.SelectPart(optPin.partId)) }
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

            // Pending Gemini proposal ghosts: created once after the five parts, children of the
            // pivot, with transparent unlit material and no collision or interaction.
            listOf(PartId.AVIONICS_BAY, PartId.LIDAR_DOME).forEach { ghostPartId ->
                val dims = SpatialSpecCatalog.requirePart(
                    ghostPartId,
                    DesignVariant.REV_A_BASELINE
                ).dimensionsMeters
                val ghostMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                    setBaseColor(AiGhostPolicy.VERIFIED_COLOR.toColor4())
                    setOpacity(AiGhostPolicy.VERIFIED_COLOR.a)
                    setDepthWrite(false)
                }
                val ghostEntity = ModelEntity(
                    MeshResource.createBox(dims.toVector3(), 0.008f),
                    ghostMaterial
                ).apply {
                    setName("ai_ghost_${ghostPartId.name.lowercase(Locale.US)}")
                    enabled = false
                }
                val frameMaterial = UnlitMaterial.create(BlendingMode.OPAQUE).apply {
                    setBaseColor(AiGhostPolicy.VERIFIED_COLOR.copy(a = 1f).toColor4())
                }
                AiGhostPolicy.edges(dims).forEach { (centre, size) ->
                    val bar = ModelEntity(MeshResource.createBox(size.toVector3(), 0.0005f), frameMaterial)
                    bar.components[TransformComponent::class.java]?.setPosition(centre.toVector3())
                    ghostEntity.addChild(bar)
                }
                pivot.addChild(ghostEntity)
                rigHolder.aiGhostRigs[ghostPartId] = AiGhostRig(
                    partId = ghostPartId,
                    entity = ghostEntity,
                    material = ghostMaterial,
                    frameMaterial = frameMaterial
                )
            }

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

            rigHolder.mainMarks = MainMarksRig(pivot, content)
            for ((panel, id) in MAIN_ATTACHMENTS) {
                attachments.entity(id = id)?.apply {
                    enabled = false
                    content.addEntity(this)
                    rigHolder.mainPanels[panel] = this
                }
            }

            // Place synchronized spatial PicoTheme cockpit panels with frustum comfort margin
            attachments.entity(id = ATTACHMENT_HEADER)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.02f, 2.05f, -1.48f))
                    setEulerAngles(defaultPanelEuler(CockpitPanelId.HEADER))
                }
                content.addEntity(this)
                rigHolder.headerEntity = this
            }

            attachments.entity(id = ATTACHMENT_VERDICT)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.02f, 1.85f, -1.48f))
                    setEulerAngles(defaultPanelEuler(CockpitPanelId.VERDICT))
                    setScaleVector(Vector3(1.35f, 1.35f, 1.35f))
                }
                enabled = false
                content.addEntity(this)
                rigHolder.verdictEntity = this
            }

            attachments.entity(id = ATTACHMENT_ONBOARDING)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.02f, 1.85f, -1.48f))
                    setEulerAngles(defaultPanelEuler(CockpitPanelId.ONBOARDING))
                }
                enabled = specState.showOnboarding && !specState.showSignOffCard
                content.addEntity(this)
                rigHolder.onboardingEntity = this
            }

            attachments.entity(id = ATTACHMENT_SIGNOFF_CARD)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.02f, 1.88f, -1.48f))
                    setEulerAngles(defaultPanelEuler(CockpitPanelId.SIGN_OFF))
                }
                enabled = specState.showSignOffCard && specState.lastSignOffBrief != null
                content.addEntity(this)
                rigHolder.signOffCardEntity = this
            }

            attachments.entity(id = ATTACHMENT_LOOK_DOWN_GUIDE)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0f, 1.40f, -1.43f))
                }
                enabled = false
                content.addEntity(this)
                rigHolder.lookDownGuideEntity = this
            }

            attachments.entity(id = ATTACHMENT_GAZE_BAR)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.02f, 0.92f, -1.48f))
                    setEulerAngles(defaultPanelEuler(CockpitPanelId.GAZE_BAR))
                }
                content.addEntity(this)
                rigHolder.gazeBarEntity = this
            }

            attachments.entity(id = ATTACHMENT_INSPECTOR)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.62f, 1.43f, -1.48f))
                    setEulerAngles(defaultPanelEuler(CockpitPanelId.INSPECTOR))
                }
                content.addEntity(this)
                rigHolder.inspectorEntity = this
            }

            attachments.entity(id = ATTACHMENT_COPILOT)?.apply {
                components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0.56f, 1.43f, -1.48f))
                    setEulerAngles(defaultPanelEuler(CockpitPanelId.COPILOT))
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
            applyStateToRig(
                state = specState,
                holder = rigHolder,
                head = if (viewerPoseKnown) viewerPoseTracker.head else null,
                lookDownGuideVisible = lookDownGuideVisible,
                panelsShown = panelsShown,
                geminiCardOpen = geminiCardOpen,
                main = mainStage,
                handBusy = busyHand.isBusy(SystemClock.elapsedRealtime())
            )
            Log.i(
                TAG_STAGE,
                "STAGE_USABLE_READY usdzParts=${loadedUsdzParts.size} panels=6 guidanceArrow=${rigHolder.guidanceArrowRig?.root != null}"
            )
        }
    )
}

/** What a panel holds while it is not shown: nothing to read, nothing to press, for a person or for a screen reader. */
@Composable
private fun NothingHere() = Box(Modifier.size(1.dp))

/** A panel with something to press. It tells [hand] of each press, which the stage does not hear. */
private fun AttachmentPanelBuilder.pressablePanel(id: String, hand: BusyHand, shown: Boolean, content: @Composable () -> Unit) {
    AttachmentPanel(id = id) {
        if (!shown) return@AttachmentPanel NothingHere()
        Box(
            propagateMinConstraints = true,
            modifier = Modifier.pointerInput(hand) {
                awaitPointerEventScope {
                    while (true) {
                        val pointers = awaitPointerEvent(PointerEventPass.Initial).changes
                        val now = SystemClock.elapsedRealtime()
                        if (pointers.any { it.pressed }) hand.presses(now) else if (pointers.any { it.previousPressed }) hand.lets(now)
                    }
                }
            }
        ) {
            content()
        }
    }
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
    state: SpatialSpecState,
    head: HeadPose?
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
    val (start, tip) = FloorArrowPolicy.place(
        viewer = head?.position ?: Vec3(state.surfaceViewerX, 0f, state.surfaceViewerZ),
        headingDegrees = head?.let { ViewerPosePolicy.headingDegrees(it.forward, last = state.surfaceViewerHeadingDeg) }
            ?: state.surfaceViewerHeadingDeg,
        table = far
    )
    val baseX = start.x
    val baseZ = start.z
    val tipX = tip.x
    val tipZ = tip.z
    val length = kotlin.math.hypot((tipX - baseX).toDouble(), (tipZ - baseZ).toDouble()).toFloat()
    val ux = (tipX - baseX) / length
    val uz = (tipZ - baseZ) / length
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
            setPosition(Vector3((ax + bx) * 0.5f, start.y, (az + bz) * 0.5f))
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

    // Explicit collision box per part: the USDZ collision shapes did not register on the emulator
    // slice. The avionics bay uses an enlarged grab zone so direct drag reliably reaches it.
    val grabSize = AvionicsGrabPolicy.grabZoneSize(spec.id, spec.dimensionsMeters)
    val grabMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0f, 0f, 0f, 0f))
        setOpacity(0f)
        setDepthWrite(false)
    }
    val grabZone = ModelEntity(
        MeshResource.createBox(grabSize.toVector3(), 0.004f),
        grabMaterial
    ).apply {
        setName("${spec.code}_grab_zone")
        components.set(
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createBox(grabSize.toVector3())),
                physicsMaterial = PhysicsMaterialResource(),
                collisionResponseMode = CollisionResponseMode.COLLIDER_FULL,
                collisionFilter = CollisionFilter.COLLISION_FILTER_DEFAULT,
                collisionInfoDetailLevel = CollisionInfoDetailLevel.BRIEF
            )
        )
        components.set(InteractableComponent())
        components.set(HoverEffectComponent())
    }
    rootNode.addChild(grabZone)
    entityLookup[grabZone.id] = spec.id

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

private fun applyStateToRig(
    state: SpatialSpecState,
    holder: SceneRigHolder,
    head: HeadPose?,
    lookDownGuideVisible: Boolean = false,
    panelsShown: Boolean = true,
    geminiCardOpen: Boolean = false,
    main: MainStage? = null,
    handBusy: Boolean = false
) {
    if (!holder.isInitialized) return
    holder.mainStage = main

    // Among the tools, the module, its sign and the command bar always stay: the bar holds the chip that brings the rest back.
    val sidePanelsShown = main == null && CockpitPanelLayout.sidePanelsShown(panelsShown, seated = state.isSurfaceLocked)
    holder.gazeBarEntity?.enabled = main == null
    holder.headerEntity?.enabled = sidePanelsShown
    holder.inspectorEntity?.enabled = sidePanelsShown
    holder.copilotEntity?.enabled = sidePanelsShown

    holder.onboardingEntity?.enabled = main == null && state.showOnboarding && !state.showSignOffCard
    holder.signOffCardEntity?.enabled = main == null && state.showSignOffCard && state.lastSignOffBrief != null

    val pivotPos = state.effectivePivotMeters
    val clampedScale = SceneSurfaceCatalog.clampScale(state.assemblyScale)
    holder.assemblyPivot?.components?.get(TransformComponent::class.java)?.apply {
        setPosition(pivotPos.toVector3())
        setEulerAngles(EulerAngles(state.turntablePitchDeg, state.turntableYawDeg, 0f))
        setScaleVector(Vector3(clampedScale, clampedScale, clampedScale))
    }

    // Panels and command bar go where the module goes. On a table they also go after the head, by themselves (see glidePanels).
    holder.verdictEntity?.enabled = main?.sign?.visible ?: SceneVerdictPolicy.evaluate(state).visible
    holder.panelLayout = CockpitLayout(pivot = pivotPos, seated = state.isSurfaceLocked, reading = geminiCardOpen)
    holder.panelStance = if (state.isSurfaceLocked) holder.panelStance ?: head?.let { PanelStance(it) } else null

    // 0. Update Horizontal CAD Tabletop & Magnetic Snap Reticle
    holder.tabletopSurfaceRig?.let { tabletop ->
        // The reference tabletop is not a table of the room: only the tools show it.
        tabletop.rootNode.enabled = state.isSurfaceLocked && (main == null || state.detectedSurface.isDetected)
        tabletop.magneticReticleNode.enabled = main == null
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
            val reticleColor = if (state.surfaceSnappedToCenter || state.surfaceAutoPlaced) {
                Color4(0.08f, 0.94f, 0.60f, 0.96f)
            } else {
                Color4(0.16f, 0.88f, 1.0f, 0.94f)
            }
            tabletop.reticleMaterial.setBaseColor(reticleColor)
            // « NOT HERE » is written by the wall on the usable line. The table itself is as good as before.
            val contourColor = when (if (main != null && state.refusedHere) RoomPlanContourTone.DEFAULT else state.tableLineTone) {
                RoomPlanContourTone.AMBER -> Color4(1.0f, 0.68f, 0.10f, 1.0f)
                RoomPlanContourTone.RED -> Color4(0.94f, 0.16f, 0.16f, 1.0f)
                RoomPlanContourTone.DEFAULT -> if (main != null || state.surfaceSnappedToCenter || state.surfaceAutoPlaced) {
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
        updateGuidanceArrowRig(arrowRig, state, head)
    }

    // Highlight all valid TABLE candidates; selected is emerald, hovered violet, others cyan.
    holder.candidateMarkerSurfaceIds.clear()
    holder.surfaceCandidateMarkers.forEachIndexed { index, marker ->
        val candidate = state.tablesToPinch.getOrNull(index)
        if (candidate == null) {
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
        val glide = holder.partGlides[partId]?.let { PartGlidePolicy.onItsWay(it, partId, state) }
        if (glide == null && holder.partGlides.remove(partId) != null) holder.arrivalGhosts -= partId
        val activeSpec = state.partSpecFor(partId)
        val sectionSlice = state.sectionSliceFor(partId)
        val partShown = state.isPartVisible(partId)
        rig.rootNode.enabled = partShown && sectionSlice.visible
        if (!partShown || !sectionSlice.visible) {
            rig.clearanceShell.enabled = false
            return@forEach
        }

        val isSelected = partId == state.selectedPartId
        val isHovered = partId == state.hoveredPartId
        val renderScale = PartRenderScalePolicy.localScale(state, partId)
        val slicedOffset = state.drawnOffsetFor(partId)
        val slicedScale = Vector3(renderScale.x, renderScale.y, renderScale.z)

        rig.rootNode.components[TransformComponent::class.java]?.apply {
            setPosition((glide?.place ?: slicedOffset).toVector3())
            setScaleVector(slicedScale)
        }

        val isWarn = activeSpec.worstStatus == ConstraintStatus.WARNING
        val emissive = when {
            isHovered -> Color4(0.28f, 0.16f, 0.56f, 1.0f)
            isSelected && isWarn -> Color4(0.55f, 0.24f, 0.04f, 1.0f)
            isSelected -> Color4(0.06f, 0.42f, 0.34f, 1.0f)
            else -> Color4(0.0f, 0.0f, 0.0f, 1.0f)
        }
        val feedback = com.yannabadie.spatialspeccopilot.model.PartHighlightPolicy.evaluate(
            mode = rig.meshMode,
            isSelected = isSelected,
            isHovered = isHovered
        )
        if (feedback.usesMaterialEmissive) {
            rig.primaryMaterial?.setEmissiveColor(emissive)
        }

        val showEnvelope = main == null && state.shouldShowClearanceFor(partId)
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

    // 1b. Update pending Gemini proposal ghosts (position and colour come from the pure policy)
    val ghostsByPart = AiGhostPolicy.evaluate(state).associateBy { it.partId }
    holder.aiGhostRigs.forEach { (partId, rig) ->
        val ghost = ghostsByPart[partId]
        if (ghost == null) {
            // Approved: the ghost waits for its part, and goes when the part is there.
            val arriving = rig.entity.enabled && partId in holder.partGlides
            rig.entity.enabled = arriving
            if (arriving) {
                holder.arrivalGhosts += partId
                rig.entity.components[TransformComponent::class.java]?.setPosition(state.displayOffsetFor(partId).toVector3())
            }
            return@forEach
        }
        holder.arrivalGhosts -= partId
        rig.entity.enabled = true
        rig.entity.components[TransformComponent::class.java]?.apply {
            setPosition(ghost.position.toVector3())
            setEulerAngles(EulerAngles(0f, 0f, 0f))
            setScaleVector(Vector3(1f, 1f, 1f))
        }
        rig.material.setBaseColor(ghost.color.toColor4())
        rig.material.setOpacity(ghost.color.a)
        rig.frameMaterial.setBaseColor(ghost.color.copy(a = 1f).toColor4())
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
    val pins = if (main == null) state.measurementPins.filter(state::shouldShowPin) else emptyList()
    holder.pins = pins
    holder.toRoom = { local -> pivotLocalToWorld(local, pivotPos, state.turntableYawDeg, state.turntablePitchDeg, clampedScale) }
    for ((id, rig) in holder.pinRigs) {
        val pin = pins.firstOrNull { it.id == id }
        rig.rootNode.enabled = pin != null
        holder.pinCalloutEntities[id]?.enabled = pin != null
        if (pin != null) {
            rig.beaconMaterial.setBaseColor(
                if (pin.status == ConstraintStatus.WARNING) Color4(1.0f, 0.56f, 0.08f, 0.96f) else Color4(0.08f, 0.92f, 0.58f, 0.96f)
            )
        }
    }
    placePins(holder)
    if (main == null) {
        holder.mainMarks?.hide()
        holder.mainPanels.values.forEach { it.enabled = false }
    } else {
        holder.mainMarks?.show(main.gaps, main.scene, main.scene.invites, onTable = main.scene.table != null)
        for ((panel, entity) in holder.mainPanels) entity.enabled = panel in main.shown
        if (!handBusy || holder.cardSpot == null) holder.cardSpot = MainScreenLayout.spot(main.scene, holder.panelStance?.eye, holder.cardSpot)
    }
    placePanels(holder)

    // 4. Update active 3D selection reticle & 3D Gaze/Hover focus halo
    val selectedSlice = state.sectionSliceFor(state.selectedPartId)
    val selectedPartShown = state.isPartVisible(state.selectedPartId)
    val selectedOffset = state.displayOffsetFor(state.selectedPartId)
    holder.ringed = state.selectedPartId to selectedOffset + Vec3(0f, -0.07f, 0f)
    holder.selectionReticle?.enabled = main == null && selectedPartShown && selectedSlice.visible

    val hoveredPartId = state.hoveredPartId
    holder.haloed = hoveredPartId?.takeIf { main == null && state.isPartVisible(it) && state.sectionSliceFor(it).visible }
        ?.let { it to state.displayOffsetFor(it) + Vec3(0f, -0.055f, 0f) }
    holder.gazeFocusHalo?.enabled = holder.haloed != null
    placeRings(holder)

    updateLookDownGuideEntity(
        holder,
        visible = lookDownGuideVisible && state.isSurfaceLocked && state.detectedSurface.isDetected,
        head = head
    )
}

/** The ring of the selected part and the halo of the part under the gaze go with the drawing of their parts. */
private fun placeRings(holder: SceneRigHolder) {
    fun ModelEntity?.standWith(mark: Pair<PartId, Vec3>?) {
        val (part, place) = mark ?: return
        val left = holder.partGlides[part]?.left ?: Vec3(0f, 0f, 0f)
        this?.components?.get(TransformComponent::class.java)?.setPosition((place + left).toVector3())
    }
    holder.selectionReticle.standWith(holder.ringed)
    holder.gazeFocusHalo.standWith(holder.haloed)
}

/** So do the pins, and the points that their cards belong to. */
private fun placePins(holder: SceneRigHolder) {
    for (shown in holder.pins) {
        val pin = PartGlidePolicy.drawn(shown, holder.partGlides)
        val onTop = pin.partId == PartId.LIDAR_DOME
        holder.pinRigs[pin.id]?.apply {
            anchorBeacon.components[TransformComponent::class.java]?.setPosition(pin.worldAnchorOffset.toVector3())
            tipBeacon.components[TransformComponent::class.java]?.setPosition(pin.worldCalloutOffset.toVector3())
            stalkEntity.components[TransformComponent::class.java]?.apply {
                setPosition(((pin.worldAnchorOffset + pin.worldCalloutOffset) * 0.5f).toVector3())
                setEulerAngles(EulerAngles(0f, 0f, if (onTop) -52f else 18f))
            }
        }
        holder.cardPoints[pin.id] = holder.toRoom(pin.worldCalloutOffset) + Vec3(0f, if (onTop) 0.045f else -0.045f, 0f)
    }
}

/** After `Apply`, draws the parts on their way to their new places, a step at each frame. The state changed before the first step. */
private suspend fun glideParts(holder: SceneRigHolder) {
    var last = withFrameNanos { it }
    while (holder.partGlides.isNotEmpty()) {
        withFrameNanos { now ->
            // The frame that follows the press is long: the way must not be over before it is seen.
            val step = minOf((now - last) / 1_000_000_000f, LONGEST_GLIDE_STEP_SECONDS)
            last = now
            for ((part, glide) in holder.partGlides.toMap()) {
                val next = glide.copy(seconds = glide.seconds + step)
                holder.partRigs[part]?.rootNode?.components?.get(TransformComponent::class.java)?.setPosition(next.place.toVector3())
                if (next.landed) {
                    holder.partGlides -= part
                    if (holder.arrivalGhosts.remove(part)) holder.aiGhostRigs[part]?.entity?.enabled = false
                } else {
                    holder.partGlides[part] = next
                }
            }
            placeRings(holder)
            if (holder.pins.isNotEmpty()) {
                placePins(holder)
                placePanels(holder)
            }
        }
    }
}

/** Takes the panels to their places for the head, a step at each frame, until they rest. The stage is not drawn again for it. */
private suspend fun glidePanels(holder: SceneRigHolder, viewer: ViewerPoseTracker, hand: BusyHand) {
    var last = withFrameNanos { it }
    var moving = true
    while (moving) {
        moving = withFrameNanos { now ->
            val stance = holder.panelStance ?: return@withFrameNanos false
            val pivot = holder.panelLayout?.pivot ?: return@withFrameNanos false
            val busy = hand.isBusy(SystemClock.elapsedRealtime())
            val next = PanelStancePolicy.next(stance, viewer.head, pivot, seconds = (now - last) / 1_000_000_000f, handBusy = busy)
            last = now
            holder.panelStance = next
            placePanels(holder)
            !next.resting
        }
    }
    settleTheCard(holder)
}

/** Puts the panels and the dimension cards that are shown at their places for the stance of the panels. */
private fun placePanels(holder: SceneRigHolder) {
    val layout = holder.panelLayout ?: return
    val eye = holder.panelStance?.eye
    fun Entity?.standAt(place: PanelPlace) {
        this?.takeIf { it.enabled }?.components?.get(TransformComponent::class.java)?.apply {
            val (pitch, yaw, roll) = place.euler
            setPosition(place.position.toVector3())
            setEulerAngles(EulerAngles(pitch, yaw, roll))
            setScaleVector(Vector3(place.scale, place.scale, place.scale))
        }
    }
    holder.mainStage?.let { main ->
        val places = MainScreenLayout.places(main.scene, eye, holder.cardSpot ?: CardSpot.BESIDE_RIGHT)
        for ((panel, place) in places) (if (panel == MainPanel.SIGN) holder.verdictEntity else holder.mainPanels[panel]).standAt(place)
        holder.mainMarks?.face(main.scene, eye)
        holder.mainMarks?.tie(main.points.mapNotNull { (panel, point) -> places[panel]?.let { Thread(it.position, point) } })
        return
    }
    for ((id, place) in CockpitPanelLayout.places(layout, eye)) holder.panel(id).standAt(place)
    for ((id, point) in holder.cardPoints) holder.pinCalloutEntities[id].standAt(CockpitPanelLayout.card(point, layout.pivot, eye))
}

/** The hand has let go, or the panels have come to rest: the card leaves its place if it hides something there. */
private fun settleTheCard(holder: SceneRigHolder) {
    val main = holder.mainStage ?: return
    holder.cardSpot = MainScreenLayout.spot(main.scene, holder.panelStance?.eye, holder.cardSpot)
    placePanels(holder)
}

private fun updateLookDownGuideEntity(holder: SceneRigHolder, visible: Boolean, head: HeadPose?) {
    val entity = holder.lookDownGuideEntity ?: return
    val pose = if (visible && head != null) LookDownGuidePolicy.panelPose(eye = head.position, forward = head.forward) else null
    if (pose == null) {
        entity.enabled = false
        return
    }
    entity.components?.get(TransformComponent::class.java)?.apply {
        setPosition(Vector3(pose.center.x, pose.center.y, pose.center.z))
        setEulerAngles(EulerAngles(pose.pitchDegrees, pose.yawDegrees, 0f))
        setScaleVector(
            Vector3(LookDownGuidePolicy.PANEL_SCALE, LookDownGuidePolicy.PANEL_SCALE, LookDownGuidePolicy.PANEL_SCALE)
        )
    }
    entity.enabled = true
}

private fun defaultPanelEuler(panel: CockpitPanelId): EulerAngles {
    val (pitch, yaw, roll) = CockpitPanelLayout.defaultEuler(panel)
    return EulerAngles(pitch, yaw, roll)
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
