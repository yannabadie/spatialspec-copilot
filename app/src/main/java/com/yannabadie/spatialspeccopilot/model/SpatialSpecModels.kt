package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.audio.SpatialAudioCue
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneRuntimeCapabilities
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SpatialDragMode
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfaceProbeConfig
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** @property plainName what a person calls the part, inside a sentence. */
enum class PartId(val plainName: String) {
    BASE_RING("berthing collar"),
    CORE_MANIFOLD("core manifold"),
    AVIONICS_BAY("avionics bay"),
    THERMAL_RADIATOR("thermal radiator"),
    LIDAR_DOME("LiDAR turret")
}

enum class PrimitiveKind {
    TORUS,
    CYLINDER,
    CHAMFERED_BOX,
    RADIATOR_FIN,
    SENSOR_CONE
}

enum class ConstraintStatus {
    PASS,
    WARNING
}

enum class DesignVariant(
    val shortCode: String,
    val badgeLabel: String,
    val description: String
) {
    REV_A_BASELINE(
        shortCode = "REV A",
        badgeLabel = "Rev A — 2 Advisory",
        description = "Original layout: ${GapNames.CABLE} 19.5 mm (needs 30) and ${GapNames.LIDAR} 5.0 mm (needs 25)."
    ),
    REV_B_MITIGATED(
        shortCode = "REV B",
        badgeLabel = "Rev B — Mitigated 0 Advisory",
        description = "Outboard -42 mm avionics bracket + +32 mm LiDAR riser collar (0 advisories)."
    );

    /** "Rev A" in sentences; [shortCode] stays for tags and logs. */
    val plainName: String
        get() = "Rev ${shortCode.last()}"
}

enum class SectionAxis(
    val shortLabel: String,
    val displayTitle: String
) {
    X_LATERAL(shortLabel = "X · Lat", displayTitle = "X-Axis (Port / Starboard)"),
    Y_AXIAL(shortLabel = "Y · Axial", displayTitle = "Y-Axis (Axial Stack)"),
    Z_FORE_AFT(shortLabel = "Z · Fore", displayTitle = "Z-Axis (Fore / Aft)")
}

enum class SectionPartState {
    FULL,
    SLICED,
    MASKED
}

data class SectionSliceResult(
    val state: SectionPartState,
    val visible: Boolean,
    val scaleFraction: Float,
    val localAxisShiftMeters: Float
)

/** The five scenarios. A typed command carries the [CopilotScenarioId] it resembles, never its [intentId]. */
enum class CopilotScenarioId(val intentId: String) {
    FULL_CLEARANCE_AUDIT("INT-AUDIT-01"),
    ISOLATE_CRITICAL_GAPS("INT-ISO-02"),
    AVIONICS_THERMAL_SECTION("INT-SEC-03"),
    SIMULATE_REV_B_MITIGATION("INT-REVB-04"),
    NOMINAL_STAGE_RESET("INT-RST-05")
}

enum class CopilotExecutionMode(val badgeLabel: String) {
    LIVE_GEMINI("LIVE · GEMINI (DEBUG RELAY)"),
    OFFLINE_DETERMINISTIC("OFFLINE · PRESET"),
    OFFLINE_COMPUTED("OFFLINE · COMPUTED")
}

data class Vec3(
    val x: Float,
    val y: Float,
    val z: Float
) {
    operator fun plus(other: Vec3): Vec3 = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3): Vec3 = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(scalar: Float): Vec3 = Vec3(x * scalar, y * scalar, z * scalar)

    fun formatMeters(): String =
        String.format(Locale.US, "(%+.2f, %+.2f, %+.2f) m", x, y, z)
}

/**
 * A hand that pulls the model on its table, or the [bay] on the model: where the pull began, and the place it has [asked] for since. The
 * magnet, the edges and the stops cut the place, never the way.
 */
data class HandPull(val drag: Int, val bay: Boolean, val from: Vec3, val asked: Vec3)

data class RgbaColor(
    val r: Float,
    val g: Float,
    val b: Float,
    val a: Float = 1.0f
)

data class PartConstraint(
    val id: String,
    val label: String,
    val requiredMm: Float,
    val measuredMm: Float,
    val note: String
) {
    val marginMm: Float
        get() = measuredMm - requiredMm

    val status: ConstraintStatus
        get() = if (measuredMm >= requiredMm - GeometryDiagnosisEngineConstants.CLEARANCE_TOLERANCE_MM) {
            ConstraintStatus.PASS
        } else {
            ConstraintStatus.WARNING
        }

    fun formattedMargin(): String {
        val rounded = (marginMm * 10f).roundToInt() / 10f
        val sign = if (rounded >= 0f) "+" else "-"
        return "$sign${abs(rounded)} mm"
    }
}

data class AssemblyPartSpec(
    val id: PartId,
    val code: String,
    val name: String,
    val shortLabel: String,
    val subsystem: String,
    val alloy: String,
    val massKg: Float,
    val keyRatingLabel: String,
    val keyRatingValue: String,
    val primitiveKind: PrimitiveKind,
    val dimensionsMeters: Vec3,
    val basePosition: Vec3,
    val explosionVector: Vec3,
    val clearanceEnvelopeScale: Vec3,
    val baseColor: RgbaColor,
    val metallic: Float,
    val roughness: Float,
    val constraints: List<PartConstraint>
) {
    val worstStatus: ConstraintStatus
        get() = if (constraints.any { it.status == ConstraintStatus.WARNING }) {
            ConstraintStatus.WARNING
        } else {
            ConstraintStatus.PASS
        }

    val primaryClearance: PartConstraint
        get() = constraints.minByOrNull { it.marginMm } ?: constraints.first()

    fun positionAt(explodeFactor: Float): Vec3 {
        val clamped = explodeFactor.coerceIn(0f, 1f)
        return basePosition + (explosionVector * clamped)
    }

    fun halfExtentsMeters(): Vec3 = when (primitiveKind) {
        PrimitiveKind.TORUS -> Vec3(0.19f, 0.045f, 0.19f)
        PrimitiveKind.CYLINDER -> Vec3(dimensionsMeters.x * 0.5f, dimensionsMeters.y * 0.5f, dimensionsMeters.z * 0.5f)
        PrimitiveKind.SENSOR_CONE -> Vec3(dimensionsMeters.x * 0.5f, dimensionsMeters.y * 0.5f, dimensionsMeters.z * 0.5f)
        PrimitiveKind.CHAMFERED_BOX, PrimitiveKind.RADIATOR_FIN -> Vec3(
            dimensionsMeters.x * 0.5f,
            dimensionsMeters.y * 0.5f,
            dimensionsMeters.z * 0.5f
        )
    }
}

data class MeasurementPinSpec(
    val id: String,
    val partId: PartId,
    val partCode: String,
    val partShortLabel: String,
    val constraintId: String,
    val constraintLabel: String,
    val requiredMm: Float,
    val measuredMm: Float,
    val marginMm: Float,
    val formattedMargin: String,
    val status: ConstraintStatus,
    val anchorLocalOffset: Vec3,
    val calloutLocalOffset: Vec3,
    val worldAnchorOffset: Vec3,
    val worldCalloutOffset: Vec3
)

data class CopilotIntentLogEntry(
    val sequence: Int,
    val intentId: String,
    /** Null for a proposal, asked, approved or closed: no scenario was run. */
    val scenarioId: CopilotScenarioId?,
    val providerId: String,
    val executionMode: CopilotExecutionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
    val userPrompt: String,
    val dslStatements: List<String>,
    val resultingVariant: DesignVariant,
    val resultingAdvisories: Int,
    val source: String = "PRESET",
    val caseId: String? = null,
    val inputHash: String? = null,
    val findingsSummary: String? = null,
    val decision: String = "APPLIED",
    val ai: AiProvenance? = null
) {
    val dslSummary: String
        get() = dslStatements.joinToString(" -> ")
}

/**
 * One [step] of what a hand pulls: the model on its table, or the bay on the model. [drag] numbers the drag that the step belongs to: the
 * magnet, the edges and the stops then apply to the whole drag. Without a number, as from a button or a sentence, the step stays on its own.
 */
sealed interface PullStep : SpatialAction {
    val drag: Int?
    val step: Vec3
}

sealed interface SpatialAction {
    fun toDslString(): String

    data class SelectPart(val partId: PartId) : SpatialAction {
        override fun toDslString(): String = "SELECT_PART(${partId.name})"
    }

    data object ToggleExplodedView : SpatialAction {
        override fun toDslString(): String = "TOGGLE_EXPLODE()"
    }

    data class SetExplodeFactor(val factor: Float) : SpatialAction {
        override fun toDslString(): String =
            String.format(Locale.US, "SET_EXPLODE(%.2f)", factor.coerceIn(0f, 1f))
    }

    data object ToggleClearanceZones : SpatialAction {
        override fun toDslString(): String = "TOGGLE_CLEARANCE_ZONES()"
    }

    data class SetClearanceZones(val visible: Boolean) : SpatialAction {
        override fun toDslString(): String =
            "SET_CLEARANCE_ZONES(${if (visible) "ON" else "OFF"})"
    }

    data object ToggleMeasurementPins : SpatialAction {
        override fun toDslString(): String = "TOGGLE_PINS()"
    }

    data class SetMeasurementPins(val visible: Boolean) : SpatialAction {
        override fun toDslString(): String =
            "SET_PINS(${if (visible) "ON" else "OFF"})"
    }

    data object ToggleSectionCut : SpatialAction {
        override fun toDslString(): String = "TOGGLE_SECTION_CUT()"
    }

    data class SetSectionCut(
        val enabled: Boolean,
        val axis: SectionAxis? = null,
        val depth: Float? = null
    ) : SpatialAction {
        override fun toDslString(): String {
            val stateTag = if (enabled) "ON" else "OFF"
            val axisPart = axis?.let { ", axis=${it.name}" } ?: ""
            val depthPart = depth?.let {
                String.format(Locale.US, ", depth=%.2f", it.coerceIn(0f, 1f))
            } ?: ""
            return "SET_SECTION_CUT($stateTag$axisPart$depthPart)"
        }
    }

    data class SetSectionAxis(val axis: SectionAxis) : SpatialAction {
        override fun toDslString(): String = "SET_SECTION_AXIS(${axis.name})"
    }

    data class SetSectionDepth(val depth: Float) : SpatialAction {
        override fun toDslString(): String =
            String.format(Locale.US, "SET_SECTION_DEPTH(%.2f)", depth.coerceIn(0f, 1f))
    }

    data object ToggleDesignVariant : SpatialAction {
        override fun toDslString(): String = "TOGGLE_VARIANT()"
    }

    data class SetDesignVariant(val variant: DesignVariant) : SpatialAction {
        override fun toDslString(): String = "SET_VARIANT(${variant.name})"
    }

    data object FocusTightestClearance : SpatialAction {
        override fun toDslString(): String = "FOCUS_CRITICAL_GAP()"
    }

    data class RotateTurntable(val deltaYawDeg: Float) : SpatialAction {
        override fun toDslString(): String =
            String.format(Locale.US, "ROTATE_YAW(%+.0f)", deltaYawDeg)
    }

    data class SetTurntableYaw(val yawDeg: Float) : SpatialAction {
        override fun toDslString(): String =
            String.format(Locale.US, "SET_YAW(%.0f)", yawDeg)
    }

    data class ExecuteCopilotPlan(
        val intentId: String,
        val scenarioId: CopilotScenarioId,
        val providerId: String,
        val executionMode: CopilotExecutionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
        val userPrompt: String,
        val headline: String,
        val rationale: String,
        val steps: List<SpatialAction>,
        /** Nobody typed how wide the module opens: the table may say less. */
        val opensToFit: Boolean = intentId == scenarioId.intentId
    ) : SpatialAction {
        override fun toDslString(): String =
            "EXEC_PLAN($intentId, steps=${steps.size})"
    }

    data class ProposeCopilotPlan(
        val proposal: DiagnosisProposal,
        val caseSpec: GeometryCaseSpec,
        val overrides: Map<String, Float> = emptyMap()
    ) : SpatialAction {
        override fun toDslString(): String =
            "PROPOSE_DIAGNOSIS(${proposal.caseId}, status=${proposal.status.name}, rules=${proposal.findings.size})"
    }

    data object ConfirmCopilotProposal : SpatialAction {
        override fun toDslString(): String = "CONFIRM_DIAGNOSIS()"
    }

    data object DismissCopilotProposal : SpatialAction {
        override fun toDslString(): String = "DISMISS_DIAGNOSIS()"
    }

    data class SetGeometryCaseOverrides(
        val overrides: Map<String, Float>
    ) : SpatialAction {
        override fun toDslString(): String =
            "SET_CASE_OVERRIDES(${overrides.entries.joinToString(",") { "${it.key}=${it.value}" }})"
    }

    data class ReportUnrecognizedPrompt(
        val prompt: String,
        val headline: String? = null,
        val advisory: String? = null
    ) : SpatialAction {
        override fun toDslString(): String = "PROMPT_NOT_RECOGNIZED"
    }

    data object DismissOnboarding : SpatialAction {
        override fun toDslString(): String = "DISMISS_ONBOARDING()"
    }

    data object ShowOnboarding : SpatialAction {
        override fun toDslString(): String = "SHOW_ONBOARDING()"
    }

    data class SyncMeshLoadStatus(val usdzParts: Set<PartId>) : SpatialAction {
        override fun toDslString(): String = "SYNC_MESH_STATUS(${usdzParts.size}/5)"
    }

    data class UpdateHoverFocus(
        val partId: PartId?,
        val modality: SpatialInputModality = SpatialInputModality.GAZE_PINCH
    ) : SpatialAction {
        override fun toDslString(): String =
            "HOVER_FOCUS(${partId?.name ?: "NONE"}, ${modality.name})"
    }

    data class ManipulateOrbit(
        val deltaYawDeg: Float,
        val deltaPitchDeg: Float,
        val modality: SpatialInputModality = SpatialInputModality.HAND_RAY_PINCH
    ) : SpatialAction {
        override fun toDslString(): String =
            String.format(Locale.US, "ORBIT_ASSEMBLY(%+.0f, %+.0f)", deltaYawDeg, deltaPitchDeg)
    }

    data class SetTurntablePitch(val pitchDeg: Float) : SpatialAction {
        override fun toDslString(): String =
            String.format(Locale.US, "SET_PITCH(%.0f)", SceneSurfaceCatalog.clampPitch(pitchDeg))
    }

    data class ScaleAssemblyBy(
        val multiplier: Float,
        val modality: SpatialInputModality = SpatialInputModality.HAND_DIRECT_PINCH
    ) : SpatialAction {
        override fun toDslString(): String =
            String.format(Locale.US, "SCALE_BY(%.2fx)", multiplier)
    }

    data class SetAssemblyScale(val scale: Float) : SpatialAction {
        override fun toDslString(): String =
            String.format(Locale.US, "SET_SCALE(%.2fx)", SceneSurfaceCatalog.clampScale(scale))
    }

    data class SyncDetectedSurface(val surface: DetectedHorizontalSurface) : SpatialAction {
        override fun toDslString(): String =
            "SYNC_SURFACE(${surface.surfaceId}, ${surface.mode.name})"
    }

    data class SyncSurfaceProbeOutcome(
        val capabilities: SceneRuntimeCapabilities,
        val surface: DetectedHorizontalSurface,
        val fallbackReason: String? = null,
        val discoveryState: SurfaceDiscoveryState = SurfaceDiscoveryState.NO_DATA,
        val tableCandidates: List<DetectedHorizontalSurface> = emptyList(),
        val rejectedTableDistanceMeters: Float? = null,
        val farTable: DetectedHorizontalSurface? = null
    ) : SpatialAction {
        override fun toDslString(): String =
            "SURFACE_PROBE(${capabilities.probeConfig}, planes=${capabilities.detectedNativePlanes}, " +
                "meshes=${capabilities.detectedNativeMeshes}, source=${surface.source.name})"
    }

    data class SetSurfaceProbeConfig(
        val config: SurfaceProbeConfig,
        val rescan: Boolean = true
    ) : SpatialAction {
        override fun toDslString(): String = "SURFACE_PROBE_CONFIG(${config.displayName})"
    }

    data object RequestSurfaceScan : SpatialAction {
        override fun toDslString(): String = "SURFACE_SCAN()"
    }

    data object SurfaceLost : SpatialAction {
        override fun toDslString(): String = "SURFACE_LOST()"
    }

    data object SurfacePermissionLost : SpatialAction {
        override fun toDslString(): String = "SURFACE_PERMISSION_LOST()"
    }

    data class UpdateSurfacePermissionState(
        val state: SurfacePermissionState
    ) : SpatialAction {
        override fun toDslString(): String = "SURFACE_PERMISSION(${state.name})"
    }

    data class SelectSurfaceCandidate(
        val surfaceId: String
    ) : SpatialAction {
        override fun toDslString(): String = "SELECT_SURFACE_CANDIDATE($surfaceId)"
    }

    data class UpdateSurfaceCandidateHover(
        val surfaceId: String?
    ) : SpatialAction {
        override fun toDslString(): String = "HOVER_SURFACE_CANDIDATE(${surfaceId ?: "NONE"})"
    }

    data object ToggleInspectorDetails : SpatialAction {
        override fun toDslString(): String = "TOGGLE_INSPECTOR_DETAILS()"
    }

    data object ToggleAdvancedDrawer : SpatialAction {
        override fun toDslString(): String = "TOGGLE_ADVANCED()"
    }

    data class UpdateViewerPose(
        val xMeters: Float,
        val zMeters: Float,
        val poseAvailable: Boolean = true,
        /** Where the head looks, in degrees to the right of the front of the stage. Without it the state keeps the last one. */
        val headingDegrees: Float? = null
    ) : SpatialAction {
        override fun toDslString(): String =
            String.format(Locale.US, "VIEWER_POSE(%.3f, %.3f, %s)", xMeters, zMeters, poseAvailable)
    }

    data class SnapToSurface(val surface: DetectedHorizontalSurface? = null) : SpatialAction {
        override fun toDslString(): String =
            "SNAP_TO_SURFACE(${surface?.mode?.name ?: "DETECTED"})"
    }

    data object FloatInStage : SpatialAction {
        override fun toDslString(): String = "FLOAT_IN_STAGE()"
    }

    data object ToggleSurfacePlacement : SpatialAction {
        override fun toDslString(): String = "TOGGLE_SURFACE()"
    }

    data class TranslateOnSurface(
        val deltaXMeters: Float,
        val deltaZMeters: Float,
        val modality: SpatialInputModality = SpatialInputModality.HAND_RAY_PINCH,
        override val drag: Int? = null
    ) : PullStep {
        override val step get() = Vec3(deltaXMeters, 0f, deltaZMeters)

        override fun toDslString(): String =
            String.format(Locale.US, "SLIDE_SURFACE(%+.2f, %+.2f)", deltaXMeters, deltaZMeters)
    }

    data class SetSurfaceOffset(
        val offsetXMeters: Float,
        val offsetZMeters: Float
    ) : SpatialAction {
        override fun toDslString(): String =
            String.format(Locale.US, "SET_SURFACE_OFFSET(%+.2f, %+.2f)", offsetXMeters, offsetZMeters)
    }

    data class SetIsolation(
        val partIds: List<PartId>
    ) : SpatialAction {
        override fun toDslString(): String =
            if (partIds.isEmpty()) {
                "CLEAR_ISOLATION()"
            } else {
                "SET_ISOLATION(${partIds.joinToString("+") { it.name }})"
            }
    }

    /** The panels, the cuts, the scale and the turning: put away until somebody asks for them. */
    data class SetEngineerTools(val on: Boolean) : SpatialAction {
        override fun toDslString(): String = "SET_ENGINEER_TOOLS($on)"
    }

    data class SetSpatialDragMode(val mode: SpatialDragMode) : SpatialAction {
        override fun toDslString(): String = "SET_DRAG_MODE(${mode.name})"
    }

    data class ManuallyMoveAvionics(
        val deltaXMeters: Float,
        val deltaYMeters: Float,
        val modality: SpatialInputModality = SpatialInputModality.HAND_RAY_PINCH,
        override val drag: Int? = null
    ) : PullStep {
        override val step get() = Vec3(deltaXMeters, deltaYMeters, 0f)

        override fun toDslString(): String =
            String.format(Locale.US, "MOVE_AVIONICS(%+.3f, %+.3f)", deltaXMeters, deltaYMeters)
    }

    data object ToggleAudioMute : SpatialAction {
        override fun toDslString(): String = "TOGGLE_AUDIO_MUTE()"
    }

    data class SetAudioMuted(val muted: Boolean) : SpatialAction {
        override fun toDslString(): String = "SET_AUDIO_MUTE(${if (muted) "ON" else "OFF"})"
    }

    data object ToggleAmbientAudio : SpatialAction {
        override fun toDslString(): String = "TOGGLE_AMBIENT_AUDIO()"
    }

    data class SetAmbientAudio(val enabled: Boolean) : SpatialAction {
        override fun toDslString(): String = "SET_AMBIENT_AUDIO(${if (enabled) "ON" else "OFF"})"
    }

    data class TriggerAudioTestCue(val cue: SpatialAudioCue) : SpatialAction {
        override fun toDslString(): String = "SFX_TEST(${cue.cueId})"
    }

    data object RequestSignOffExport : SpatialAction {
        override fun toDslString(): String = "EXPORT_SIGNOFF()"
    }

    data class CompleteSignOffExport(val brief: EngineeringSignOffBrief) : SpatialAction {
        override fun toDslString(): String = "EXPORT_SIGNOFF()"
    }

    data class FailSignOffExport(val message: String) : SpatialAction {
        override fun toDslString(): String = "EXPORT_SIGNOFF_FAILED()"
    }

    data object DismissSignOffCard : SpatialAction {
        override fun toDslString(): String = "DISMISS_SIGNOFF()"
    }

    data object ResetWorkspace : SpatialAction {
        override fun toDslString(): String = "RESET_STAGE()"
    }
}

data class ClearanceAuditSummary(
    val variant: DesignVariant = DesignVariant.REV_A_BASELINE,
    val totalParts: Int,
    val passingParts: Int,
    val warningParts: Int,
    val totalMassKg: Float,
    val tightestPartId: PartId,
    val tightestPartCode: String,
    val tightestMarginMm: Float
)

object SpatialSpecCatalog {
    const val ASSEMBLY_ID: String = "ORBITAL-DOCK-M4"
    const val ASSEMBLY_TITLE: String = "Modular Orbital Berthing & Avionics Coupler"

    private val revAParts: List<AssemblyPartSpec> = listOf(
        AssemblyPartSpec(
            id = PartId.BASE_RING,
            code = "M4-STR-010",
            name = "Structural Berthing Collar",
            shortLabel = "Collar",
            subsystem = "Primary Structure",
            alloy = "Ti-6Al-4V Grade 5",
            massKg = 14.8f,
            keyRatingLabel = "Axial Latch Load",
            keyRatingValue = "42.0 kN",
            primitiveKind = PrimitiveKind.TORUS,
            dimensionsMeters = Vec3(0.242f, 0.0598f, 0.242f),
            basePosition = Vec3(0.0f, -0.16f, 0.0f),
            explosionVector = Vec3(0.0f, -0.15f, 0.0f),
            clearanceEnvelopeScale = Vec3(0.48f, 0.09f, 0.48f),
            baseColor = RgbaColor(0.36f, 0.41f, 0.49f, 1.0f),
            metallic = 0.82f,
            roughness = 0.28f,
            constraints = listOf(
                PartConstraint(
                    id = "CLR-STR-01",
                    label = "Capture Petal Radial Keep-Out",
                    requiredMm = 35.0f,
                    measuredMm = 42.0f,
                    note = "Nominal umbilical capture envelope verified."
                ),
                PartConstraint(
                    id = "CLR-STR-02",
                    label = "Flange Shear Bolt Access",
                    requiredMm = 22.0f,
                    measuredMm = 28.5f,
                    note = "EVA torque tool socket clearance clear."
                )
            )
        ),
        AssemblyPartSpec(
            id = PartId.CORE_MANIFOLD,
            code = "M4-FLD-104",
            name = "Cryogenic Fluid & Power Core",
            shortLabel = "Core",
            subsystem = "Propellant & Bus",
            alloy = "Al-7075-T6 Hard Anodized",
            massKg = 9.4f,
            keyRatingLabel = "Proof Pressure",
            keyRatingValue = "2.4 MPa",
            primitiveKind = PrimitiveKind.CYLINDER,
            dimensionsMeters = Vec3(0.140f, 0.2264f, 0.140f),
            basePosition = Vec3(0.0f, -0.01f, 0.0f),
            explosionVector = Vec3(0.0f, 0.0f, 0.0f),
            clearanceEnvelopeScale = Vec3(0.24f, 0.26f, 0.24f),
            baseColor = RgbaColor(0.18f, 0.47f, 0.82f, 1.0f),
            metallic = 0.68f,
            roughness = 0.30f,
            constraints = listOf(
                PartConstraint(
                    id = "CLR-FLD-01",
                    label = "Quick-Disconnect Service Corridor",
                    requiredMm = 40.0f,
                    measuredMm = 46.0f,
                    note = "Central datum hub meets purge valve clearance."
                ),
                PartConstraint(
                    id = "CLR-FLD-02",
                    label = "Cryo MLI Thermal Stand-Off",
                    requiredMm = 18.0f,
                    measuredMm = 23.0f,
                    note = "Multi-layer insulation gap intact."
                )
            )
        ),
        AssemblyPartSpec(
            id = PartId.AVIONICS_BAY,
            code = "M4-AVN-210",
            name = "Redundant Flight Avionics Bus",
            shortLabel = "Avionics",
            subsystem = "Guidance & Power",
            alloy = "CFRP + Cu EMI Shield",
            massKg = 5.2f,
            keyRatingLabel = "Peak Thermal Load",
            keyRatingValue = "68 W",
            primitiveKind = PrimitiveKind.CHAMFERED_BOX,
            dimensionsMeters = Vec3(0.141f, 0.120f, 0.113f),
            basePosition = Vec3(-0.16f, 0.01f, 0.02f),
            explosionVector = Vec3(-0.15f, 0.02f, 0.04f),
            clearanceEnvelopeScale = Vec3(0.165f, 0.185f, 0.195f),
            baseColor = RgbaColor(0.86f, 0.56f, 0.16f, 1.0f),
            metallic = 0.74f,
            roughness = 0.32f,
            constraints = listOf(
                PartConstraint(
                    id = "CLR-AVN-01",
                    label = "HV Harness Bend Radius",
                    requiredMm = GeometryBaseCatalog.AVN_CORE_REQUIRED_MM,
                    measuredMm = 19.5f,
                    note = "Tight bend (-10.5 mm) against Core Manifold port bulkhead (USDZ AABB gap 19.5 mm vs 30 mm required)."
                ),
                PartConstraint(
                    id = "CLR-AVN-02",
                    label = "Cold-Plate Extraction Travel",
                    requiredMm = 25.0f,
                    measuredMm = 31.0f,
                    note = "Lateral rail extraction path unobstructed."
                )
            )
        ),
        AssemblyPartSpec(
            id = PartId.THERMAL_RADIATOR,
            code = "M4-THM-305",
            name = "Starboard Loop Heat-Pipe Fin",
            shortLabel = "Radiator",
            subsystem = "Thermal Control",
            alloy = "Al-6061 Optical White",
            massKg = 3.6f,
            keyRatingLabel = "Heat Rejection",
            keyRatingValue = "240 W",
            primitiveKind = PrimitiveKind.RADIATOR_FIN,
            dimensionsMeters = Vec3(0.0495f, 0.186f, 0.159f),
            basePosition = Vec3(0.127f, 0.015f, -0.01f),
            explosionVector = Vec3(0.15f, 0.03f, 0.03f),
            clearanceEnvelopeScale = Vec3(0.19f, 0.22f, 0.09f),
            baseColor = RgbaColor(0.84f, 0.89f, 0.94f, 1.0f),
            metallic = 0.35f,
            roughness = 0.22f,
            constraints = listOf(
                PartConstraint(
                    id = "CLR-THM-01",
                    label = "RCS Plume Impingement Keep-Out",
                    requiredMm = 50.0f,
                    measuredMm = 54.0f,
                    note = "Radiator optical coating outside thruster cone."
                )
            )
        ),
        AssemblyPartSpec(
            id = PartId.LIDAR_DOME,
            code = "M4-OPT-402",
            name = "Optical Rendezvous Sensor Turret",
            shortLabel = "LiDAR",
            subsystem = "Rendezvous & Docking",
            alloy = "Inconel 718 / Sapphire",
            massKg = 4.1f,
            keyRatingLabel = "Field of Regard",
            keyRatingValue = "120 deg",
            primitiveKind = PrimitiveKind.SENSOR_CONE,
            dimensionsMeters = Vec3(0.130f, 0.170f, 0.130f),
            basePosition = Vec3(0.0f, 0.16f, 0.0f),
            explosionVector = Vec3(0.0f, 0.15f, 0.02f),
            clearanceEnvelopeScale = Vec3(0.22f, 0.24f, 0.22f),
            baseColor = RgbaColor(0.14f, 0.74f, 0.68f, 1.0f),
            metallic = 0.60f,
            roughness = 0.24f,
            constraints = listOf(
                PartConstraint(
                    id = "CLR-OPT-01",
                    label = "Optical Baffle FOV Cone Margin",
                    requiredMm = GeometryBaseCatalog.OPT_AVN_REQUIRED_MM,
                    measuredMm = 5.0f,
                    note = "Advisory (-20.0 mm): optical baffle grazes FOV edge (USDZ AABB gap 5.0 mm vs 25 mm required)."
                ),
                PartConstraint(
                    id = "CLR-OPT-02",
                    label = "Shutter Actuator Axial Travel",
                    requiredMm = 15.0f,
                    measuredMm = 19.5f,
                    note = "Dust cover actuation stroke clear."
                )
            )
        )
    )

    private val revBParts: List<AssemblyPartSpec> = revAParts.map { part ->
        when (part.id) {
            PartId.AVIONICS_BAY -> part.copy(
                // Real Rev B CAD offset: -42 mm outboard (-X) and -18 mm lower bracket mount (-Y)
                basePosition = Vec3(-0.202f, -0.008f, 0.02f),
                constraints = listOf(
                    PartConstraint(
                        id = "CLR-AVN-01",
                        label = "HV Harness Bend Radius",
                        requiredMm = GeometryBaseCatalog.AVN_CORE_REQUIRED_MM,
                        measuredMm = 61.5f,
                        note = "Rev B 90-deg low-profile backshell + 42 mm outboard step clears bulkhead (+31.5 mm)."
                    ),
                    part.constraints[1]
                )
            )

            PartId.LIDAR_DOME -> part.copy(
                // Real Rev B CAD offset: +32 mm axial pedestal riser (+Y) clears 120 deg optical cone
                basePosition = Vec3(0.0f, 0.192f, 0.0f),
                massKg = 4.3f,
                constraints = listOf(
                    PartConstraint(
                        id = "CLR-OPT-01",
                        label = "Optical Baffle FOV Cone Margin",
                        requiredMm = GeometryBaseCatalog.OPT_AVN_REQUIRED_MM,
                        measuredMm = 55.0f,
                        note = "Rev B +32 mm riser collar lifts 120 deg FOV cone clear of avionics bus (+30.0 mm)."
                    ),
                    part.constraints[1]
                )
            )

            else -> part
        }
    }

    val parts: List<AssemblyPartSpec>
        get() = revAParts

    private val partsByVariant: Map<DesignVariant, Map<PartId, AssemblyPartSpec>> = mapOf(
        DesignVariant.REV_A_BASELINE to revAParts.associateBy { it.id },
        DesignVariant.REV_B_MITIGATED to revBParts.associateBy { it.id }
    )

    fun partsForVariant(variant: DesignVariant): List<AssemblyPartSpec> = when (variant) {
        DesignVariant.REV_A_BASELINE -> revAParts
        DesignVariant.REV_B_MITIGATED -> revBParts
    }

    fun requirePart(
        id: PartId,
        variant: DesignVariant = DesignVariant.REV_A_BASELINE
    ): AssemblyPartSpec =
        partsByVariant[variant]?.get(id) ?: error("Unknown assembly part: $id for $variant")

    fun computeAuditSummary(
        variant: DesignVariant = DesignVariant.REV_A_BASELINE
    ): ClearanceAuditSummary {
        val activeParts = partsForVariant(variant)
        val passing = activeParts.count { it.worstStatus == ConstraintStatus.PASS }
        val warnings = activeParts.count { it.worstStatus == ConstraintStatus.WARNING }
        val totalMass = activeParts.fold(0f) { acc, part -> acc + part.massKg }
        val tightestPair = activeParts
            .flatMap { part -> part.constraints.map { part to it } }
            .minByOrNull { (_, constraint) -> constraint.marginMm }
            ?: error("Assembly catalog has no constraints")

        return ClearanceAuditSummary(
            variant = variant,
            totalParts = activeParts.size,
            passingParts = passing,
            warningParts = warnings,
            totalMassKg = (totalMass * 10f).roundToInt() / 10f,
            tightestPartId = tightestPair.first.id,
            tightestPartCode = tightestPair.first.code,
            tightestMarginMm = tightestPair.second.marginMm
        )
    }
}
