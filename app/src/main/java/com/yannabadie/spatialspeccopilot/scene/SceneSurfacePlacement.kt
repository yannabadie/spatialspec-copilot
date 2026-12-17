package com.yannabadie.spatialspeccopilot.scene

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Transform
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.mesh.MeshAnchor
import com.pico.spatial.sense.mesh.MeshTrackingManager
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.pico.spatial.tracking.eye.EyeTrackingProvider
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.yannabadie.spatialspeccopilot.BuildConfig
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.Vec3
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

const val MESH_TABLE_SURFACE_LABEL: String = "MESH_TABLE_SURFACE"

enum class SpatialInputModality(val badgeLabel: String) {
    GAZE_PINCH("GAZE + PINCH"),
    HAND_DIRECT_PINCH("HAND PINCH"),
    HAND_RAY_PINCH("HAND RAY"),
    HAND_POKE("HAND POKE"),
    RAY_POINTER("RAY POINTER"),
    PANEL_UI("SPATIAL UI"),
    ADB_AUTOMATION("AUTOMATED INPUT")
}

fun InteractionKind.toSpatialInputModality(): SpatialInputModality = when (this) {
    InteractionKind.GazePinch -> SpatialInputModality.GAZE_PINCH
    InteractionKind.DirectPinch -> SpatialInputModality.HAND_DIRECT_PINCH
    InteractionKind.RayBasedPinch -> SpatialInputModality.HAND_RAY_PINCH
    InteractionKind.Poke -> SpatialInputModality.HAND_POKE
    InteractionKind.Pointer -> SpatialInputModality.RAY_POINTER
    InteractionKind.Unknown -> SpatialInputModality.RAY_POINTER
}

enum class SurfacePlacementMode(
    val badgeLabel: String,
    val shortLabel: String
) {
    FLOATING_STAGE(
        badgeLabel = "STAGE · FLOATING",
        shortLabel = "Floating Stage"
    ),
    DEVICE_SPATIAL_SURFACE(
        badgeLabel = "SURFACE · PICO SCENE",
        shortLabel = "Native Surface"
    ),
    REFERENCE_FALLBACK(
        badgeLabel = "SURFACE · REFERENCE ONLY (NOT DETECTED)",
        shortLabel = "Reference tabletop"
    )
}

enum class SurfaceDiscoveryState(val label: String) {
    TABLE_READY("TABLE READY"),
    TABLE_TOO_FAR("TABLE TOO FAR"),
    FLOOR_ONLY("FLOOR ONLY"),
    OTHER_LABELS("NO TABLE LABEL"),
    NO_DATA("NO SCENE DATA"),
    PERMISSION_REQUIRED("SCENE PERMISSION REQUIRED"),
    UNSUPPORTED("UNSUPPORTED PLATFORM"),
    ERROR("SCENE PROBE ERROR"),
    TABLE_LOST("TABLE LOST — RESCAN")
}

enum class SpatialDragMode(val shortLabel: String) {
    ORBIT_3D("Orbit 3D"),
    SURFACE_SLIDE("Slide XZ")
}

data class NativeAnchorEvidence(
    val source: SurfaceSource,
    val anchorUuid: String,
    val semanticLabels: List<String>,
    val rawAnchorPositionMeters: Vec3,
    val stageAnchorPositionMeters: Vec3,
    val tableTopYMeters: Float,
    val widthMeters: Float,
    val depthMeters: Float,
    val heightMethod: String,
    val planeOrientation: String? = null,
    val vertexCount: Int = 0,
    val indexCount: Int = 0,
    val ySpreadMeters: Float = 0f,
    val distanceFromViewerMeters: Float = 0f,
    val evidenceLine: String = ""
)

data class DetectedHorizontalSurface(
    val surfaceId: String,
    val mode: SurfacePlacementMode,
    val semanticLabel: String,
    val elevationYMeters: Float,
    val centerXMeters: Float,
    val centerZMeters: Float,
    val widthMeters: Float,
    val depthMeters: Float,
    val anchorUuid: String? = null,
    val source: SurfaceSource = SurfaceSource.REFERENCE_FALLBACK,
    val evidence: NativeAnchorEvidence? = null,
    val contourXZ: List<SurfaceContourPoint> = emptyList()
) {
    val isDetected: Boolean
        get() = source != SurfaceSource.REFERENCE_FALLBACK && anchorUuid != null

    val badgeLabel: String
        get() = when (source) {
            SurfaceSource.PLANE_ANCHOR ->
                String.format(
                    Locale.US,
                    "SURFACE · PICO PLANE · %s · y=%+.2f m",
                    semanticLabel,
                    elevationYMeters
                )
            SurfaceSource.MESH_ANCHOR ->
                String.format(
                    Locale.US,
                    "SURFACE · PICO MESH · %s · y=%+.2f m",
                    semanticLabel,
                    elevationYMeters
                )
            SurfaceSource.REFERENCE_FALLBACK ->
                "SURFACE · REFERENCE ONLY (NOT DETECTED)"
        }

    val methodLabel: String
        get() = evidence?.heightMethod ?: if (source == SurfaceSource.REFERENCE_FALLBACK) {
            "REFERENCE_TABLETOP"
        } else {
            "UNKNOWN"
        }

    val shortAnchorUuid: String
        get() = anchorUuid?.take(8)?.uppercase(Locale.US) ?: "NONE"

    val distanceFromViewerMeters: Float
        get() = evidence?.distanceFromViewerMeters?.takeIf { it > 0f }
            ?: hypot(centerXMeters.toDouble(), centerZMeters.toDouble()).toFloat()

    fun distanceFromViewerMeters(viewerX: Float, viewerZ: Float): Float =
        hypot((centerXMeters - viewerX).toDouble(), (centerZMeters - viewerZ).toDouble()).toFloat()

    fun formatDimensions(): String =
        String.format(Locale.US, "%.2f x %.2f m @ y=%+.2f m", widthMeters, depthMeters, elevationYMeters)
}

data class NativePlaneCandidate(
    val anchorUuid: String,
    val semanticLabel: String,
    val isHorizontalUpward: Boolean,
    val positionX: Float,
    val positionY: Float,
    val positionZ: Float,
    val widthMeters: Float,
    val depthMeters: Float,
    val source: SurfaceSource = SurfaceSource.PLANE_ANCHOR,
    val heightMethod: String = "PLANE_TRANSFORM_Y",
    val evidence: NativeAnchorEvidence? = null,
    val planeOrientation: String? = null,
    val vertexCount: Int = 0,
    val indexCount: Int = 0,
    val contourXZ: List<SurfaceContourPoint> = emptyList(),
    val viewerDistanceMeters: Float? = null,
    val viewerDistanceKnown: Boolean = true
) {
    val distanceFromViewerMeters: Float
        get() = viewerDistanceMeters
            ?: hypot(positionX.toDouble(), positionZ.toDouble()).toFloat()

    /** Null when the real HMD pose is unavailable: do not apply the 2.5 m range rule. */
    val knownViewerDistanceMeters: Float?
        get() = if (viewerDistanceKnown) distanceFromViewerMeters else null

    val isTableLabel: Boolean
        get() = semanticLabel.equals("TABLE", ignoreCase = true)

    val isMeshTableTopLabel: Boolean
        get() = semanticLabel == MESH_TABLE_SURFACE_LABEL
}

data class SceneRuntimeCapabilities(
    val isSpatialPlatform: Boolean,
    val isSpatialEmulator: Boolean,
    val hasSpatialDataPermission: Boolean,
    val planeTrackingState: String,
    val meshTrackingState: String,
    val eyeTrackingSupport: String,
    val handTrackingSupport: String,
    val hmdTrackingSupport: String,
    val detectedNativePlanes: Int,
    val detectedNativeMeshes: Int,
    val spatialDataPermissionRequested: Boolean = false,
    val runtimeSpatialVersion: String = "UNKNOWN",
    val probeConfig: String = SurfaceProbeConfig.BOTH.displayName,
    val observedMs: Long = 0L,
    val fallbackReason: String? = null,
    val anchorsCollected: List<NativeAnchorEvidence> = emptyList(),
    val discoveryState: SurfaceDiscoveryState = SurfaceDiscoveryState.NO_DATA,
    val tableAnchorsDetected: Int = 0,
    val floorAnchorsDetected: Int = 0,
    val otherAnchorsDetected: Int = 0,
    val nearestTableDistanceMeters: Float? = null
) {
    fun toDiagnosticLine(): String =
        "spatialPlatform=$isSpatialPlatform, emulator=$isSpatialEmulator, " +
            "perm=${if (hasSpatialDataPermission) "GRANTED" else "DENIED"}, " +
            "permRequested=$spatialDataPermissionRequested, planeState=$planeTrackingState, " +
            "meshState=$meshTrackingState, config=$probeConfig, observedMs=$observedMs, " +
            "runtime=$runtimeSpatialVersion, eye=$eyeTrackingSupport, hand=$handTrackingSupport, " +
            "hmd=$hmdTrackingSupport, planes=$detectedNativePlanes, meshes=$detectedNativeMeshes, " +
            "tables=$tableAnchorsDetected, floors=$floorAnchorsDetected, other=$otherAnchorsDetected, " +
            "nearestTable=${nearestTableDistanceMeters?.let { String.format(Locale.US, "%.2f", it) } ?: "n/a"} m, " +
            "discovery=${discoveryState.name}" +
            (fallbackReason?.let { ", fallbackReason=$it" } ?: "")
}

data class SurfaceOffsetSnapResult(
    val offsetXMeters: Float,
    val offsetZMeters: Float,
    val snappedToCenter: Boolean
)

data class SurfaceDetectionOutcome(
    val capabilities: SceneRuntimeCapabilities,
    val surface: DetectedHorizontalSurface,
    val usedEmulatorFallback: Boolean,
    val diagnostic: String,
    val fallbackReason: String? = null,
    val discoveryState: SurfaceDiscoveryState = SurfaceDiscoveryState.NO_DATA,
    val tableCandidates: List<DetectedHorizontalSurface> = emptyList(),
    val rejectedTableDistanceMeters: Float? = null,
    val farTable: DetectedHorizontalSurface? = null
)

fun interface SpatialSurfaceProvider {
    suspend fun probeAndDetectHorizontalSurface(): SurfaceDetectionOutcome
}

object SceneSurfaceCatalog {
    const val PERMISSION_SPATIAL_DATA: String = "com.picovr.permission.SPATIAL_DATA"

    const val MIN_ASSEMBLY_SCALE: Float = 0.65f
    const val MAX_ASSEMBLY_SCALE: Float = 1.65f
    const val DEFAULT_ASSEMBLY_SCALE: Float = 1.00f

    const val MIN_TURNTABLE_PITCH_DEG: Float = -26.0f
    const val MAX_TURNTABLE_PITCH_DEG: Float = 36.0f
    const val DEFAULT_TURNTABLE_PITCH_DEG: Float = 10.0f
    const val SURFACE_LOCKED_PITCH_DEG: Float = 0.0f

    const val FLOATING_PIVOT_X: Float = -0.02f
    const val FLOATING_PIVOT_Y: Float = 1.43f
    const val FLOATING_PIVOT_Z: Float = -1.40f

    const val EMULATOR_TABLETOP_Y: Float = 1.14f
    const val EMULATOR_TABLETOP_WIDTH_M: Float = 0.66f
    const val EMULATOR_TABLETOP_DEPTH_M: Float = 0.46f

    const val REFERENCE_TABLETOP_SURFACE_ID: String = "REFERENCE-CAD-TABLETOP-01"

    // M4-STR-010 collar foot sits at -0.190 m in pivot space (USDZ local z min -0.0299 m + basePosition -0.16 m).
    const val BASE_COLLAR_BOTTOM_CLEARANCE_M: Float = GeometryBaseCatalog.COLLAR_FOOT_BELOW_PIVOT_M

    const val MAX_SURFACE_OFFSET_X_M: Float = 0.24f
    const val MAX_SURFACE_OFFSET_Z_M: Float = 0.16f
    const val MAGNETIC_SNAP_RADIUS_M: Float = 0.032f

    const val MAX_TABLE_DISTANCE_M: Float = 2.50f
    const val MIN_TABLE_WIDTH_M: Float = 0.30f
    const val MIN_TABLE_DEPTH_M: Float = 0.22f

    val referenceFallbackTabletop: DetectedHorizontalSurface = DetectedHorizontalSurface(
        surfaceId = REFERENCE_TABLETOP_SURFACE_ID,
        mode = SurfacePlacementMode.REFERENCE_FALLBACK,
        semanticLabel = "REFERENCE_TABLETOP",
        elevationYMeters = EMULATOR_TABLETOP_Y,
        centerXMeters = FLOATING_PIVOT_X,
        centerZMeters = FLOATING_PIVOT_Z,
        widthMeters = EMULATOR_TABLETOP_WIDTH_M,
        depthMeters = EMULATOR_TABLETOP_DEPTH_M,
        anchorUuid = null,
        source = SurfaceSource.REFERENCE_FALLBACK,
        evidence = null,
        contourXZ = listOf(
            SurfaceContourPoint(FLOATING_PIVOT_X - EMULATOR_TABLETOP_WIDTH_M * 0.5f, FLOATING_PIVOT_Z - EMULATOR_TABLETOP_DEPTH_M * 0.5f),
            SurfaceContourPoint(FLOATING_PIVOT_X + EMULATOR_TABLETOP_WIDTH_M * 0.5f, FLOATING_PIVOT_Z - EMULATOR_TABLETOP_DEPTH_M * 0.5f),
            SurfaceContourPoint(FLOATING_PIVOT_X + EMULATOR_TABLETOP_WIDTH_M * 0.5f, FLOATING_PIVOT_Z + EMULATOR_TABLETOP_DEPTH_M * 0.5f),
            SurfaceContourPoint(FLOATING_PIVOT_X - EMULATOR_TABLETOP_WIDTH_M * 0.5f, FLOATING_PIVOT_Z + EMULATOR_TABLETOP_DEPTH_M * 0.5f)
        )
    )

    val defaultEmulatorTabletop: DetectedHorizontalSurface
        get() = referenceFallbackTabletop

    fun clampScale(rawScale: Float): Float =
        rawScale.coerceIn(MIN_ASSEMBLY_SCALE, MAX_ASSEMBLY_SCALE)

    fun clampPitch(rawPitchDeg: Float): Float =
        rawPitchDeg.coerceIn(MIN_TURNTABLE_PITCH_DEG, MAX_TURNTABLE_PITCH_DEG)

    fun clampAndSnapSurfaceOffset(rawX: Float, rawZ: Float): SurfaceOffsetSnapResult {
        val clampedX = rawX.coerceIn(-MAX_SURFACE_OFFSET_X_M, MAX_SURFACE_OFFSET_X_M)
        val clampedZ = rawZ.coerceIn(-MAX_SURFACE_OFFSET_Z_M, MAX_SURFACE_OFFSET_Z_M)
        val radialDistance = hypot(clampedX.toDouble(), clampedZ.toDouble()).toFloat()
        return if (radialDistance <= MAGNETIC_SNAP_RADIUS_M) {
            SurfaceOffsetSnapResult(
                offsetXMeters = 0.0f,
                offsetZMeters = 0.0f,
                snappedToCenter = true
            )
        } else {
            SurfaceOffsetSnapResult(
                offsetXMeters = clampedX,
                offsetZMeters = clampedZ,
                snappedToCenter = false
            )
        }
    }

    /**
     * Only semantic TABLE anchors qualify as a table. No distance-minimum or height preference:
     * the living-room coffee table is ~0.43 m away and ~0.54 m high. Tables farther than
     * [MAX_TABLE_DISTANCE_M] are rejected explicitly (no display clamping / object teleport).
     * All other labels are reported as their own discovery states.
     */
    fun classifyTables(candidates: List<NativePlaneCandidate>): SurfaceTableClassification {
        val rawTableAnchors = candidates.filter { it.isTableLabel }
        val meshTableTops = candidates.filter { it.isMeshTableTopLabel }
        val tableAnchors = rawTableAnchors.map { anchor ->
            val alreadyModeledByMesh = anchor.source == SurfaceSource.MESH_ANCHOR ||
                rawTableAnchors.any { other ->
                    other !== anchor &&
                        other.source == SurfaceSource.MESH_ANCHOR &&
                        hypot(
                            (other.positionX - anchor.positionX).toDouble(),
                            (other.positionZ - anchor.positionZ).toDouble()
                        ) < 0.45 &&
                        kotlin.math.abs(other.positionY - anchor.positionY) < 0.15f
                }
            val match = if (alreadyModeledByMesh) {
                null
            } else {
                meshTableTops
                    .filter { top ->
                        val horizontalDistance = hypot(
                            (top.positionX - anchor.positionX).toDouble(),
                            (top.positionZ - anchor.positionZ).toDouble()
                        ).toFloat()
                        horizontalDistance <= 0.25f &&
                            kotlin.math.abs(top.positionY - anchor.positionY) <= 0.20f
                    }
                    .maxByOrNull { it.widthMeters * it.depthMeters }
            }
            if (match != null) {
                // The mesh gives the real upward tabletop; keep the TABLE semantic location/anchor id.
                match.copy(
                    anchorUuid = anchor.anchorUuid,
                    semanticLabel = "TABLE",
                    isHorizontalUpward = true
                )
            } else {
                anchor
            }
        }
        val floorAnchors = candidates.filter { it.semanticLabel.equals("FLOOR", ignoreCase = true) }
        val otherAnchors = candidates.filter {
            !it.isTableLabel && !it.isMeshTableTopLabel &&
                !it.semanticLabel.equals("FLOOR", ignoreCase = true)
        }
        val validTables = tableAnchors.filter { candidate ->
            candidate.isHorizontalUpward &&
                candidate.widthMeters >= MIN_TABLE_WIDTH_M &&
                candidate.depthMeters >= MIN_TABLE_DEPTH_M
        }
        val usableTables = tableAnchors.filter { candidate ->
            candidate.widthMeters >= MIN_TABLE_WIDTH_M &&
                candidate.depthMeters >= MIN_TABLE_DEPTH_M
        }
        val nearestTableDistance = tableAnchors
            .mapNotNull { it.knownViewerDistanceMeters }
            .minOrNull()
        if (validTables.isEmpty()) {
            // Only an upward horizontal tabletop can be a valid far-table guidance target.
            val nearestUsable = usableTables
                .filter { it.isHorizontalUpward }
                .minByOrNull { it.knownViewerDistanceMeters ?: Float.POSITIVE_INFINITY }
            val nearestUsableDistance = nearestUsable?.knownViewerDistanceMeters
            if (nearestUsable != null && nearestUsableDistance != null && nearestUsableDistance > MAX_TABLE_DISTANCE_M) {
                val farSurface = nearestUsable.toDetectedSurface()
                return SurfaceTableClassification(
                    accepted = emptyList(),
                    discoveryState = SurfaceDiscoveryState.TABLE_TOO_FAR,
                    tableAnchors = tableAnchors.size,
                    floorAnchors = floorAnchors.size,
                    otherAnchors = otherAnchors.size,
                    nearestTableDistanceMeters = nearestTableDistance,
                    rejectedTableDistanceMeters = nearestUsableDistance,
                    farTable = farSurface
                )
            }
            val discoveryState = when {
                tableAnchors.isNotEmpty() -> SurfaceDiscoveryState.OTHER_LABELS
                floorAnchors.isNotEmpty() -> SurfaceDiscoveryState.FLOOR_ONLY
                otherAnchors.isNotEmpty() -> SurfaceDiscoveryState.OTHER_LABELS
                else -> SurfaceDiscoveryState.NO_DATA
            }
            return SurfaceTableClassification(
                accepted = emptyList(),
                discoveryState = discoveryState,
                tableAnchors = tableAnchors.size,
                floorAnchors = floorAnchors.size,
                otherAnchors = otherAnchors.size,
                nearestTableDistanceMeters = nearestTableDistance,
                rejectedTableDistanceMeters = null,
                farTable = null
            )
        }
        val ranked = validTables.sortedWith(
            compareBy<NativePlaneCandidate> { it.knownViewerDistanceMeters ?: Float.POSITIVE_INFINITY }
                .thenBy { if (it.source == SurfaceSource.MESH_ANCHOR) 0 else 1 }
                .thenBy { it.anchorUuid }
        )
        val withinRange = ranked.filter {
            val distance = it.knownViewerDistanceMeters
            distance == null || distance <= MAX_TABLE_DISTANCE_M
        }
        if (withinRange.isEmpty()) {
            val nearestCandidate = ranked.first()
            val nearest = nearestCandidate.distanceFromViewerMeters
            val farSurface = nearestCandidate.toDetectedSurface()
            return SurfaceTableClassification(
                accepted = emptyList(),
                discoveryState = SurfaceDiscoveryState.TABLE_TOO_FAR,
                tableAnchors = tableAnchors.size,
                floorAnchors = floorAnchors.size,
                otherAnchors = otherAnchors.size,
                nearestTableDistanceMeters = nearestTableDistance,
                rejectedTableDistanceMeters = nearest,
                farTable = farSurface
            )
        }
        // Prefer the mesh (vertex-derived extent) over a plane describing the same table.
        val acceptedSurfaces = mutableListOf<DetectedHorizontalSurface>()
        val deduped = mutableListOf<NativePlaneCandidate>()
        withinRange.sortedWith(
            compareBy<NativePlaneCandidate> { if (it.source == SurfaceSource.MESH_ANCHOR) 0 else 1 }
                .thenBy { it.distanceFromViewerMeters }
        ).forEach { candidate ->
            val duplicate = deduped.any { existing ->
                hypot(
                    (existing.positionX - candidate.positionX).toDouble(),
                    (existing.positionZ - candidate.positionZ).toDouble()
                ) < 0.45 &&
                    kotlin.math.abs(existing.positionY - candidate.positionY) < 0.15f
            }
            if (!duplicate) {
                deduped += candidate
                acceptedSurfaces += candidate.toDetectedSurface()
            }
        }
        return SurfaceTableClassification(
            accepted = acceptedSurfaces,
            discoveryState = SurfaceDiscoveryState.TABLE_READY,
            tableAnchors = tableAnchors.size,
            floorAnchors = floorAnchors.size,
            otherAnchors = otherAnchors.size,
            nearestTableDistanceMeters = nearestTableDistance,
            rejectedTableDistanceMeters = null,
            farTable = null
        )
    }

    fun selectBestNativeHorizontalPlane(candidates: List<NativePlaneCandidate>): DetectedHorizontalSurface? =
        classifyTables(candidates).accepted.firstOrNull()

    private fun NativePlaneCandidate.toDetectedSurface(): DetectedHorizontalSurface {
        val source = source
        val evidence = evidence ?: NativeAnchorEvidence(
            source = source,
            anchorUuid = anchorUuid,
            semanticLabels = listOf(semanticLabel),
            rawAnchorPositionMeters = Vec3(positionX, positionY, positionZ),
            stageAnchorPositionMeters = Vec3(positionX, positionY, positionZ),
            tableTopYMeters = positionY,
            widthMeters = widthMeters,
            depthMeters = depthMeters,
            heightMethod = heightMethod,
            planeOrientation = planeOrientation,
            vertexCount = vertexCount,
            indexCount = indexCount,
            distanceFromViewerMeters = distanceFromViewerMeters,
            evidenceLine = "source=${source.name} uuid=$anchorUuid semantics=[$semanticLabel] " +
                "stage=(%.3f,%.3f,%.3f) bbox=(%.3f,%.3f) method=$heightMethod".format(
                    Locale.US,
                    positionX,
                    positionY,
                    positionZ,
                    widthMeters,
                    depthMeters
                )
        )
        val prefix = when (source) {
            SurfaceSource.MESH_ANCHOR -> "PICO-MESH"
            else -> "PICO-PLANE"
        }
        return DetectedHorizontalSurface(
            surfaceId = "$prefix-${anchorUuid.take(8).uppercase(Locale.US)}",
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = semanticLabel,
            elevationYMeters = positionY,
            centerXMeters = positionX,
            centerZMeters = positionZ,
            widthMeters = widthMeters,
            depthMeters = depthMeters,
            anchorUuid = anchorUuid,
            source = source,
            evidence = evidence,
            contourXZ = contourXZ
        )
    }
}

data class SurfaceTableClassification(
    val accepted: List<DetectedHorizontalSurface>,
    val discoveryState: SurfaceDiscoveryState,
    val tableAnchors: Int,
    val floorAnchors: Int,
    val otherAnchors: Int,
    val nearestTableDistanceMeters: Float?,
    val rejectedTableDistanceMeters: Float?,
    val farTable: DetectedHorizontalSurface? = null
)

class SceneSurfacePlacementController(
    private val surfaceProvider: SpatialSurfaceProvider
) {
    private val probeMutex = Mutex()

    suspend fun resolveHorizontalSurface(): SurfaceDetectionOutcome =
        probeMutex.withLock {
            try {
                surfaceProvider.probeAndDetectHorizontalSurface()
            } catch (err: Throwable) {
                if (err is CancellationException) throw err
                buildFallbackErrorOutcome(err)
            }
        }

    private fun buildFallbackErrorOutcome(err: Throwable): SurfaceDetectionOutcome {
            val fallbackCaps = SceneRuntimeCapabilities(
                isSpatialPlatform = false,
                isSpatialEmulator = true,
                hasSpatialDataPermission = false,
                planeTrackingState = "FALLBACK_ERROR",
                meshTrackingState = "FALLBACK_ERROR",
                eyeTrackingSupport = "UNKNOWN",
                handTrackingSupport = "UNKNOWN",
                hmdTrackingSupport = "UNKNOWN",
                detectedNativePlanes = 0,
                detectedNativeMeshes = 0,
                fallbackReason = "PROVIDER_ERROR: ${err.javaClass.simpleName}: ${err.message}"
            )
            return SurfaceDetectionOutcome(
                capabilities = fallbackCaps,
                surface = SceneSurfaceCatalog.referenceFallbackTabletop,
                usedEmulatorFallback = true,
                diagnostic = "SpatialSpecSurface DECISION source=REFERENCE_FALLBACK " +
                    "surfaceId=${SceneSurfaceCatalog.REFERENCE_TABLETOP_SURFACE_ID} " +
                    "detected=false reason=PROVIDER_ERROR (${err.javaClass.simpleName}: ${err.message})",
                fallbackReason = fallbackCaps.fallbackReason
            )
    }
}

class PicoSdkSpatialSurfaceProvider(
    private val context: Context,
    private val stageRootProvider: (() -> Entity?)? = null,
    private val viewerPoseTracker: ViewerPoseTracker? = null
) : SpatialSurfaceProvider {
    var probeConfig: SurfaceProbeConfig = SurfaceProbeConfig.BOTH
    var calmWindowMs: Long = 1_500L
    var maxWaitMs: Long = 15_000L
    private val probeMutex = Mutex()

    override suspend fun probeAndDetectHorizontalSurface(): SurfaceDetectionOutcome =
        probeMutex.withLock {
            probeAndDetectHorizontalSurfaceLocked()
        }

    private suspend fun probeAndDetectHorizontalSurfaceLocked(): SurfaceDetectionOutcome =
        withContext(Dispatchers.IO) {
            val startedMs = SystemClock.elapsedRealtime()
            val isSpatialPlatform = runCatching { SpatialBuild.isSpatialPlatform() }.getOrDefault(false)
            val fingerprint = Build.FINGERPRINT.orEmpty().lowercase(Locale.US)
            val product = Build.PRODUCT.orEmpty().lowercase(Locale.US)
            val model = Build.MODEL.orEmpty().lowercase(Locale.US)
            val isSpatialEmulator = fingerprint.contains("emulator") ||
                product.contains("emulator") ||
                product.contains("pico_spaceos_oversea_emulator") ||
                product.contains("sdk_gphone") ||
                model.contains("emulator")
            val runtimeVersion = readSpatialRuntimeVersion()
            val hasSpatialPermission = runCatching {
                ContextCompat.checkSelfPermission(
                    context,
                    SceneSurfaceCatalog.PERMISSION_SPATIAL_DATA
                ) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
            val eyeSupport = runCatching { EyeTrackingProvider().supportState.name }.getOrDefault("UNAVAILABLE")
            val handSupport = runCatching { HandTrackingProvider().supportState.name }.getOrDefault("UNAVAILABLE")
            val hmdSupport = runCatching { HMDTrackingProvider().supportState.name }.getOrDefault("UNAVAILABLE")
            val initialPlaneState = runCatching { PlaneTrackingManager.state.name }.getOrDefault("UNAVAILABLE")
            val initialMeshState = runCatching { MeshTrackingManager.state.name }.getOrDefault("UNAVAILABLE")
            var stageRoot = runCatching { stageRootProvider?.invoke() }.getOrNull()
            if (stageRoot == null) {
                val waitStart = SystemClock.elapsedRealtime()
                while (stageRoot == null && SystemClock.elapsedRealtime() - waitStart < 1_000L) {
                    delay(50L)
                    stageRoot = runCatching { stageRootProvider?.invoke() }.getOrNull()
                }
            }
            val config = probeConfig
            val calmMs = calmWindowMs.coerceIn(200L, 5_000L)
            val maxWait = maxWaitMs.coerceIn(1_000L, 60_000L)
            if (viewerPoseTracker != null) {
                val poseWaitStart = SystemClock.elapsedRealtime()
                while (!viewerPoseTracker.poseAvailable &&
                    SystemClock.elapsedRealtime() - poseWaitStart < 1_200L
                ) {
                    delay(40L)
                }
            }
            val coordOffset = withContext(Dispatchers.Main.immediate) {
                runCatching { stageRoot?.convertPositionFrom(Vector3(0f, 0f, 0f), null) }.getOrNull()
            }
            Log.i(
                TAG_SURFACE,
                "COORD_CONVERSION rootId=${stageRoot?.id ?: -1} " +
                    "rawOriginContent=(${fmt3(coordOffset?.x ?: 0f)},${fmt3(coordOffset?.y ?: 0f)}," +
                    "${fmt3(coordOffset?.z ?: 0f)}) " +
                    "viewer=(${fmt3(viewerPoseTracker?.contentXMeters ?: 0f)}," +
                    "${fmt3(viewerPoseTracker?.contentYMeters ?: 0f)}," +
                    "${fmt3(viewerPoseTracker?.contentZMeters ?: 0f)}) " +
                    "viewerPoseAvailable=${viewerPoseTracker?.poseAvailable ?: false}"
            )

            var planeStateAfter = initialPlaneState
            var meshStateAfter = initialMeshState
            var observedPlanes = 0
            var observedMeshes = 0
            var observedMs = 0L
            var candidates = emptyList<NativePlaneCandidate>()
            var evidenceCollected = emptyList<NativeAnchorEvidence>()
            var probeError: String? = null

            if (isSpatialPlatform && hasSpatialPermission) {
                val start = SystemClock.elapsedRealtime()
                val result = runCatching {
                    collectAnchors(stageRoot, config, calmMs, maxWait)
                }
                observedMs += SystemClock.elapsedRealtime() - start
                result.onSuccess { collection ->
                    observedPlanes = collection.planeAnchorsObserved
                    observedMeshes = collection.meshAnchorsObserved
                    planeStateAfter = collection.planeStateAfter
                    meshStateAfter = collection.meshStateAfter
                    candidates = collection.candidates
                    evidenceCollected = collection.evidence
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    planeStateAfter = runCatching { PlaneTrackingManager.state.name }.getOrDefault(planeStateAfter)
                    meshStateAfter = runCatching { MeshTrackingManager.state.name }.getOrDefault(meshStateAfter)
                    probeError = "PROBE_ERROR: ${err.javaClass.simpleName}: ${err.message}"
                    Log.w(TAG_SURFACE, "Spatial tracking probe failed: ${err.message}")
                }
            }

            val classification = SceneSurfaceCatalog.classifyTables(candidates)
            val bestNative = classification.accepted.firstOrNull()
            val discoveryState = when {
                !isSpatialPlatform -> SurfaceDiscoveryState.UNSUPPORTED
                !hasSpatialPermission -> SurfaceDiscoveryState.PERMISSION_REQUIRED
                probeError != null && candidates.isEmpty() -> SurfaceDiscoveryState.ERROR
                else -> classification.discoveryState
            }
            val fallbackReason: String? = if (bestNative != null) null else {
                buildFallbackReason(
                    discoveryState = discoveryState,
                    isSpatialPlatform = isSpatialPlatform,
                    hasSpatialPermission = hasSpatialPermission,
                    observedPlanes = observedPlanes,
                    observedMeshes = observedMeshes,
                    classification = classification,
                    probeError = probeError
                )
            }
            val totalObservedMs = (SystemClock.elapsedRealtime() - startedMs).coerceAtLeast(observedMs)
            val capabilities = SceneRuntimeCapabilities(
                isSpatialPlatform = isSpatialPlatform,
                isSpatialEmulator = isSpatialEmulator,
                hasSpatialDataPermission = hasSpatialPermission,
                planeTrackingState = planeStateAfter,
                meshTrackingState = meshStateAfter,
                eyeTrackingSupport = eyeSupport,
                handTrackingSupport = handSupport,
                hmdTrackingSupport = hmdSupport,
                detectedNativePlanes = observedPlanes,
                detectedNativeMeshes = observedMeshes,
                runtimeSpatialVersion = runtimeVersion,
                probeConfig = config.displayName,
                observedMs = totalObservedMs,
                fallbackReason = fallbackReason,
                anchorsCollected = evidenceCollected.take(64),
                discoveryState = discoveryState,
                tableAnchorsDetected = classification.tableAnchors,
                floorAnchorsDetected = classification.floorAnchors,
                otherAnchorsDetected = classification.otherAnchors,
                nearestTableDistanceMeters = classification.nearestTableDistanceMeters
            )

            Log.i(
                TAG_SURFACE,
                "PROBE config=${config.displayName} platform=$isSpatialPlatform emulator=$isSpatialEmulator " +
                    "perm=${if (hasSpatialPermission) "GRANTED" else "DENIED"} " +
                    "planeState=$planeStateAfter meshState=$meshStateAfter observedMs=$totalObservedMs " +
                    "calmMs=$calmMs maxWaitMs=$maxWait planes=$observedPlanes meshes=$observedMeshes " +
                    "tables=${classification.tableAnchors} floors=${classification.floorAnchors} " +
                    "other=${classification.otherAnchors} tableCandidates=${classification.accepted.size} " +
                    "nearestTable=${classification.nearestTableDistanceMeters?.let { fmt3(it) } ?: "n/a"} m " +
                    "discovery=${discoveryState.name} runtime=$runtimeVersion rootId=${stageRoot?.id ?: -1} " +
                    "fallbackReason=${fallbackReason ?: "NONE"}"
            )

            val outcome = if (bestNative != null) {
                SurfaceDetectionOutcome(
                    capabilities = capabilities,
                    surface = bestNative,
                    usedEmulatorFallback = false,
                    diagnostic = "SpatialSpecSurface DECISION source=${bestNative.source.name} " +
                        "surfaceId=${bestNative.surfaceId} tableTopY=${fmt3(bestNative.elevationYMeters)} " +
                        "center=(${fmt3(bestNative.centerXMeters)},${fmt3(bestNative.centerZMeters)}) " +
                        "size=(${fmt3(bestNative.widthMeters)},${fmt3(bestNative.depthMeters)}) " +
                        "method=${bestNative.methodLabel} anchorUuid=${bestNative.anchorUuid} " +
                        "detected=true discovery=${discoveryState.name} " +
                        "candidates=${classification.accepted.size} " +
                        "distance=${fmt3(bestNative.distanceFromViewerMeters)} m " +
                        "[${capabilities.toDiagnosticLine()}]",
                    fallbackReason = null,
                    discoveryState = discoveryState,
                    tableCandidates = classification.accepted,
                    rejectedTableDistanceMeters = null,
                    farTable = null
                )
            } else {
                val reason = fallbackReason ?: discoveryState.name
                val fallback = SceneSurfaceCatalog.referenceFallbackTabletop
                SurfaceDetectionOutcome(
                    capabilities = capabilities,
                    surface = fallback,
                    usedEmulatorFallback = true,
                    diagnostic = "SpatialSpecSurface DECISION source=REFERENCE_FALLBACK " +
                        "surfaceId=${fallback.surfaceId} tableTopY=${fmt3(fallback.elevationYMeters)} " +
                        "center=(${fmt3(fallback.centerXMeters)},${fmt3(fallback.centerZMeters)}) " +
                        "size=(${fmt3(fallback.widthMeters)},${fmt3(fallback.depthMeters)}) " +
                        "method=REFERENCE_TABLETOP detected=false discovery=${discoveryState.name} " +
                        "reason=$reason [${capabilities.toDiagnosticLine()}]",
                    fallbackReason = reason,
                    discoveryState = discoveryState,
                    tableCandidates = emptyList(),
                    rejectedTableDistanceMeters = classification.rejectedTableDistanceMeters,
                    farTable = classification.farTable
                )
            }
            Log.i(TAG_SURFACE, outcome.diagnostic)
            outcome
        }

    /**
     * Lightweight tracking check used while seated on a native TABLE. Returns false only when
     * tracking is RUNNING and the anchored UUID is no longer present (scene switch / anchor
     * removal). Tracking errors return true to avoid false "table lost" events.
     */
    suspend fun verifyAnchorPresent(anchorUuid: String, source: SurfaceSource): Boolean =
        withContext(Dispatchers.IO) {
            probeMutex.withLock {
                val uuid = anchorUuid.trim()
                if (uuid.isEmpty()) return@withLock true
                val hasPermission = runCatching {
                    ContextCompat.checkSelfPermission(
                        context,
                        SceneSurfaceCatalog.PERMISSION_SPATIAL_DATA
                    ) == PackageManager.PERMISSION_GRANTED
                }.getOrDefault(true)
                if (!hasPermission) return@withLock false
                val wantMesh = source == SurfaceSource.MESH_ANCHOR
                val found = AtomicBoolean(false)
                val removed = AtomicBoolean(false)
                val meshSub = if (wantMesh) runCatching {
                    MeshTrackingManager.subscribeAnchorUpdate { update: AnchorUpdate<MeshAnchor> ->
                        if (update.anchor.anchorUUID.toString() == uuid) {
                            if (update.event == AnchorUpdate.Event.REMOVED) {
                                removed.set(true)
                            } else {
                                found.set(true)
                            }
                        }
                    }
                }.getOrNull() else null
                val planeSub = if (!wantMesh) runCatching {
                    PlaneTrackingManager.subscribeAnchorUpdate { update: AnchorUpdate<PlaneAnchor> ->
                        if (update.anchor.anchorUUID.toString() == uuid) {
                            if (update.event == AnchorUpdate.Event.REMOVED) {
                                removed.set(true)
                            } else {
                                found.set(true)
                            }
                        }
                    }
                }.getOrNull() else null
                var meshStarted = false
                var planeStarted = false
                try {
                    // Start both managers as the probe does: the emulator populates anchors only when
                    // the tracking service is fully up (one manager alone can return RUNNING + empty).
                    runCatching { MeshTrackingManager.start() }.onSuccess { meshStarted = true }
                    runCatching { PlaneTrackingManager.start() }.onSuccess { planeStarted = true }
                    val deadline = SystemClock.elapsedRealtime() + 3_000L
                    var missingSince = 0L
                    while (SystemClock.elapsedRealtime() < deadline) {
                        if (removed.get()) return@withLock false
                        if (found.get()) return@withLock true
                        val sourceState = runCatching {
                            if (wantMesh) MeshTrackingManager.state.name else PlaneTrackingManager.state.name
                        }.getOrDefault("")
                        if (sourceState == "RUNNING") {
                            val matched = if (wantMesh) {
                                runCatching { MeshTrackingManager.loadAllAnchors() }.getOrNull().orEmpty()
                                    .any { it.anchorUUID.toString() == uuid }
                            } else {
                                runCatching { PlaneTrackingManager.loadAllAnchors() }.getOrNull().orEmpty()
                                    .any { it.anchorUUID.toString() == uuid }
                            }
                            if (matched) return@withLock true
                            val hasAny = if (wantMesh) {
                                runCatching { MeshTrackingManager.loadAllAnchors() }.getOrNull().orEmpty().isNotEmpty()
                            } else {
                                runCatching { PlaneTrackingManager.loadAllAnchors() }.getOrNull().orEmpty().isNotEmpty()
                            }
                            if (hasAny) {
                                val now = SystemClock.elapsedRealtime()
                                if (missingSince == 0L) missingSince = now
                                if (now - missingSince >= 600L) return@withLock false
                            }
                        }
                        delay(80L)
                    }
                    // Missing evidence (empty loader / manager not ready) is never a false "lost".
                    true
                } catch (err: Throwable) {
                    if (err is CancellationException) throw err
                    true
                } finally {
                    runCatching { meshSub?.cancel() }
                    runCatching { planeSub?.cancel() }
                    if (meshStarted) runCatching { MeshTrackingManager.stop() }
                    if (planeStarted) runCatching { PlaneTrackingManager.stop() }
                }
            }
        }

    private fun buildFallbackReason(
        discoveryState: SurfaceDiscoveryState,
        isSpatialPlatform: Boolean,
        hasSpatialPermission: Boolean,
        observedPlanes: Int,
        observedMeshes: Int,
        classification: SurfaceTableClassification,
        probeError: String?
    ): String = when (discoveryState) {
        SurfaceDiscoveryState.TABLE_TOO_FAR -> String.format(
            Locale.US,
            "TABLE_TOO_FAR: nearest TABLE anchor %.2f m exceeds %.2f m limit; object not moved, reference tabletop kept",
            classification.rejectedTableDistanceMeters ?: classification.nearestTableDistanceMeters ?: 0f,
            SceneSurfaceCatalog.MAX_TABLE_DISTANCE_M
        )
        SurfaceDiscoveryState.FLOOR_ONLY ->
            "FLOOR_ONLY: only FLOOR semantic anchors found (${classification.floorAnchors}); no TABLE anchor"
        SurfaceDiscoveryState.OTHER_LABELS -> if (classification.tableAnchors > 0) {
            String.format(
                Locale.US,
                "NO_VALID_TABLE: %d TABLE anchor(s) found but none horizontal-upward with usable size " +
                    "(nearest %.2f m)",
                classification.tableAnchors,
                classification.nearestTableDistanceMeters ?: 0f
            )
        } else {
            "NO_TABLE_LABEL: no TABLE semantic anchor among ${classification.otherAnchors} other anchors"
        }
        SurfaceDiscoveryState.PERMISSION_REQUIRED ->
            SurfaceAnchorAnalyzer.decideFallbackReason(isSpatialPlatform, hasSpatialPermission, observedPlanes, observedMeshes)
        SurfaceDiscoveryState.UNSUPPORTED ->
            SurfaceAnchorAnalyzer.decideFallbackReason(isSpatialPlatform, hasSpatialPermission, observedPlanes, observedMeshes)
        SurfaceDiscoveryState.ERROR -> probeError ?: "PROBE_ERROR"
        SurfaceDiscoveryState.TABLE_READY, SurfaceDiscoveryState.NO_DATA ->
            SurfaceAnchorAnalyzer.decideFallbackReason(isSpatialPlatform, hasSpatialPermission, observedPlanes, observedMeshes)
        SurfaceDiscoveryState.TABLE_LOST ->
            "TABLE_LOST: previously anchored TABLE is no longer tracked; tap Rescan"
    }

    private data class ProbeCollection(
        val planeAnchorsObserved: Int,
        val meshAnchorsObserved: Int,
        val candidates: List<NativePlaneCandidate>,
        val evidence: List<NativeAnchorEvidence>,
        val planeStateAfter: String,
        val meshStateAfter: String
    )

    private suspend fun collectAnchors(
        stageRoot: Entity?,
        config: SurfaceProbeConfig,
        calmMs: Long,
        maxWaitMs: Long
    ): ProbeCollection {
        val viewerX = viewerPoseTracker?.contentXMeters ?: 0f
        val viewerZ = viewerPoseTracker?.contentZMeters ?: 0f
        val viewerPoseAvailable = viewerPoseTracker?.poseAvailable == true
        val wantPlanes = config == SurfaceProbeConfig.PLANES_ONLY || config == SurfaceProbeConfig.BOTH
        val wantMeshes = config == SurfaceProbeConfig.MESH_ONLY || config == SurfaceProbeConfig.BOTH
        val observedPlanes = ConcurrentHashMap<String, PlaneAnchor>()
        val observedMeshes = ConcurrentHashMap<String, MeshAnchor>()
        val lastChangeMs = AtomicLong(0L)

        fun markChange() {
            lastChangeMs.set(SystemClock.elapsedRealtime())
        }

        val planeSub = if (wantPlanes) runCatching {
            PlaneTrackingManager.subscribeAnchorUpdate { update: AnchorUpdate<PlaneAnchor> ->
                if (update.event == AnchorUpdate.Event.ADDED ||
                    update.event == AnchorUpdate.Event.UPDATED ||
                    update.event == AnchorUpdate.Event.LOADED
                ) {
                    observedPlanes[update.anchor.anchorUUID.toString()] = update.anchor
                    markChange()
                }
            }
        }.getOrNull() else null
        val meshSub = if (wantMeshes) runCatching {
            MeshTrackingManager.subscribeAnchorUpdate { update: AnchorUpdate<MeshAnchor> ->
                if (update.event == AnchorUpdate.Event.ADDED ||
                    update.event == AnchorUpdate.Event.UPDATED ||
                    update.event == AnchorUpdate.Event.LOADED
                ) {
                    observedMeshes[update.anchor.anchorUUID.toString()] = update.anchor
                    markChange()
                }
            }
        }.getOrNull() else null

        var meshStarted = false
        var planeStarted = false
        try {
            // Mesh is started before PlaneTrackingManager (mesh carries per-vertex semantic labels).
            if (wantMeshes) {
                runCatching { MeshTrackingManager.start() }.onSuccess { meshStarted = true }
            }
            if (wantPlanes) {
                runCatching { PlaneTrackingManager.start() }.onSuccess { planeStarted = true }
            }
            val deadline = SystemClock.elapsedRealtime() + maxWaitMs
            var lastBulkLoadMs = 0L
            while (SystemClock.elapsedRealtime() < deadline) {
                val now = SystemClock.elapsedRealtime()
                // loadAllAnchors() is only meaningful once the manager state is RUNNING.
                if (now - lastBulkLoadMs >= 350L) {
                    lastBulkLoadMs = now
                    if (meshStarted && runCatching { MeshTrackingManager.state.name }.getOrDefault("") == "RUNNING") {
                        val loaded = runCatching { MeshTrackingManager.loadAllAnchors() }.getOrNull().orEmpty()
                        var changed = false
                        loaded.forEach { anchor ->
                            val key = anchor.anchorUUID.toString()
                            if (observedMeshes.put(key, anchor) == null) changed = true
                        }
                        if (changed) markChange()
                    }
                    if (planeStarted && runCatching { PlaneTrackingManager.state.name }.getOrDefault("") == "RUNNING") {
                        val loaded = runCatching { PlaneTrackingManager.loadAllAnchors() }.getOrNull().orEmpty()
                        var changed = false
                        loaded.forEach { anchor ->
                            val key = anchor.anchorUUID.toString()
                            if (observedPlanes.put(key, anchor) == null) changed = true
                        }
                        if (changed) markChange()
                    }
                }
                val tableSeen = observedMeshes.values.any { anchor ->
                    anchor.semantics.any { it == SemanticLabelType.TABLE }
                } || observedPlanes.values.any { anchor ->
                    anchor.semantics == SemanticLabelType.TABLE
                }
                val lastChange = lastChangeMs.get()
                if (tableSeen && lastChange > 0L && now - lastChange >= calmMs) {
                    break
                }
                delay(50L)
            }
            val planeStateAfter = runCatching { PlaneTrackingManager.state.name }.getOrDefault("UNKNOWN")
            val meshStateAfter = runCatching { MeshTrackingManager.state.name }.getOrDefault("UNKNOWN")
            val candidates = mutableListOf<NativePlaneCandidate>()
            val evidence = mutableListOf<NativeAnchorEvidence>()

            observedPlanes.values.sortedBy { it.anchorUUID.toString() }.forEach { anchor ->
                val rawPos = anchor.transform.position
                val convertedTransform = convertAnchorTransform(stageRoot, anchor.transform)
                val converted = convertedTransform.position
                val raw = Vec3(rawPos.x, rawPos.y, rawPos.z)
                val stage = Vec3(converted.x, converted.y, converted.z)
                val bboxWidth = anchor.boundingBoxSize.x
                val bboxDepth = anchor.boundingBoxSize.y
                val semantics = listOf(anchor.semantics.name)
                val orientation = anchor.planeOrientation.name
                val planeVerticesStage = transformVerticesToStage(anchor.vertices, convertedTransform)
                val ySpread = if (planeVerticesStage.size >= 2) {
                    planeVerticesStage.maxOf { it.y } - planeVerticesStage.minOf { it.y }
                } else 0f
                val vertexExtentsValid = planeVerticesStage.size >= 3 &&
                    (planeVerticesStage.maxOf { it.x } - planeVerticesStage.minOf { it.x }) > 0.05f &&
                    (planeVerticesStage.maxOf { it.z } - planeVerticesStage.minOf { it.z }) > 0.05f
                val width = if (vertexExtentsValid) {
                    planeVerticesStage.maxOf { it.x } - planeVerticesStage.minOf { it.x }
                } else bboxWidth
                val depth = if (vertexExtentsValid) {
                    planeVerticesStage.maxOf { it.z } - planeVerticesStage.minOf { it.z }
                } else bboxDepth
                val centerX = if (vertexExtentsValid) {
                    (planeVerticesStage.maxOf { it.x } + planeVerticesStage.minOf { it.x }) * 0.5f
                } else stage.x
                val centerZ = if (vertexExtentsValid) {
                    (planeVerticesStage.maxOf { it.z } + planeVerticesStage.minOf { it.z }) * 0.5f
                } else stage.z
                val topY = if (planeVerticesStage.size >= 3) {
                    planeVerticesStage.maxOf { it.y }
                } else stage.y
                val method = if (vertexExtentsValid) "PLANE_VERTEX_BOUNDS" else "PLANE_TRANSFORM_Y"
                val isUpward = anchor.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD &&
                    (planeVerticesStage.size < 3 || ySpread <= 0.05f)
                val distance = hypot(
                    (centerX - viewerX).toDouble(),
                    (centerZ - viewerZ).toDouble()
                ).toFloat()
                val contour = if (planeVerticesStage.size >= 3) {
                    SurfaceAnchorAnalyzer.contourFromVertices(planeVerticesStage)
                } else {
                    emptyList()
                }
                val line = "SpatialSpecSurface ANCHOR source=PlaneAnchor uuid=${anchor.anchorUUID} " +
                    "semantics=$semantics orientation=$orientation raw=${raw.formatMeters()} " +
                    "stage=${stage.formatMeters()} width=${fmt3(width)} depth=${fmt3(depth)} " +
                    "bbox=(${fmt3(bboxWidth)},${fmt3(bboxDepth)}) topY=${fmt3(topY)} " +
                    "verts=${anchor.vertices.size} indices=${anchor.indices.size} " +
                    "ySpread=${fmt3(ySpread)} distance=${fmt3(distance)} m method=$method"
                val ev = NativeAnchorEvidence(
                    source = SurfaceSource.PLANE_ANCHOR,
                    anchorUuid = anchor.anchorUUID.toString(),
                    semanticLabels = semantics,
                    rawAnchorPositionMeters = raw,
                    stageAnchorPositionMeters = stage,
                    tableTopYMeters = topY,
                    widthMeters = width,
                    depthMeters = depth,
                    heightMethod = method,
                    planeOrientation = orientation,
                    vertexCount = anchor.vertices.size,
                    indexCount = anchor.indices.size,
                    ySpreadMeters = ySpread,
                    distanceFromViewerMeters = distance,
                    evidenceLine = line
                )
                evidence += ev
                if (BuildConfig.DEBUG) Log.i(TAG_SURFACE, line)
                candidates += NativePlaneCandidate(
                    anchorUuid = anchor.anchorUUID.toString(),
                    semanticLabel = anchor.semantics.name,
                    isHorizontalUpward = isUpward,
                    positionX = centerX,
                    positionY = topY,
                    positionZ = centerZ,
                    widthMeters = width,
                    depthMeters = depth,
                    source = SurfaceSource.PLANE_ANCHOR,
                    heightMethod = method,
                    evidence = ev,
                    planeOrientation = orientation,
                    vertexCount = anchor.vertices.size,
                    indexCount = anchor.indices.size,
                    contourXZ = contour,
                    viewerDistanceMeters = if (viewerPoseAvailable) distance else null,
                    viewerDistanceKnown = viewerPoseAvailable
                )
            }

            observedMeshes.values.sortedBy { it.anchorUUID.toString() }.forEach { anchor ->
                val rawPos = anchor.transform.position
                val convertedTransform = convertAnchorTransform(stageRoot, anchor.transform)
                val converted = convertedTransform.position
                val raw = Vec3(rawPos.x, rawPos.y, rawPos.z)
                val stage = Vec3(converted.x, converted.y, converted.z)
                val bbox = anchor.boundingBoxSize
                val semantics = anchor.semantics.map { it.name }.distinct()
                val hasTable = anchor.semantics.any { it == SemanticLabelType.TABLE }
                val hasFloor = anchor.semantics.any { it == SemanticLabelType.FLOOR }
                val label = when {
                    hasTable -> "TABLE"
                    hasFloor -> "FLOOR"
                    else -> semantics.firstOrNull() ?: "UNKNOWN"
                }
                val verticesStage = transformVerticesToStage(anchor.vertices, convertedTransform)
                val boundsLine = if (verticesStage.isNotEmpty()) {
                    " vertexBounds=(${fmt3(verticesStage.minOf { it.x })}..${fmt3(verticesStage.maxOf { it.x })}, " +
                        "${fmt3(verticesStage.minOf { it.y })}..${fmt3(verticesStage.maxOf { it.y })}, " +
                        "${fmt3(verticesStage.minOf { it.z })}..${fmt3(verticesStage.maxOf { it.z })}) " +
                        "vertexExtents=(${fmt3(verticesStage.maxOf { it.x } - verticesStage.minOf { it.x })}, " +
                        "${fmt3(verticesStage.maxOf { it.z } - verticesStage.minOf { it.z })}) " +
                        "anchorScale=(${fmt3(anchor.transform.scale.x)},${fmt3(anchor.transform.scale.y)},${fmt3(anchor.transform.scale.z)})"
                } else ""
                val geometryFit = if (verticesStage.size >= 3 && anchor.indices.size >= 3) {
                    SurfaceAnchorAnalyzer.fitHorizontalTable(verticesStage, anchor.indices)
                } else {
                    null
                }
                val baseLine = "SpatialSpecSurface ANCHOR source=MeshAnchor uuid=${anchor.anchorUUID} " +
                    "semantics=$semantics label=$label raw=$raw stage=$stage " +
                    "bbox=(${fmt3(bbox.x)},${fmt3(bbox.y)},${fmt3(bbox.z)}) " +
                    "verts=${anchor.vertices.size} indices=${anchor.indices.size}$boundsLine"
                val vertexWidth = if (verticesStage.size >= 2) {
                    verticesStage.maxOf { it.x } - verticesStage.minOf { it.x }
                } else bbox.x
                val vertexDepth = if (verticesStage.size >= 2) {
                    verticesStage.maxOf { it.z } - verticesStage.minOf { it.z }
                } else bbox.z
                val vertexCenterX = if (verticesStage.isNotEmpty()) {
                    (verticesStage.maxOf { it.x } + verticesStage.minOf { it.x }) * 0.5f
                } else stage.x
                val vertexCenterZ = if (verticesStage.isNotEmpty()) {
                    (verticesStage.maxOf { it.z } + verticesStage.minOf { it.z }) * 0.5f
                } else stage.z
                val vertexTopY = verticesStage.maxOfOrNull { it.y }
                val width: Float
                val depth: Float
                val centerX: Float
                val centerZ: Float
                val topY: Float
                val method: String
                var tabletopVerticesStage: List<Vec3> = emptyList()
                if (hasTable) {
                    val detectedTopY = geometryFit?.topY ?: vertexTopY ?: (stage.y + bbox.y * 0.5f)
                    tabletopVerticesStage = SurfaceAnchorAnalyzer.tabletopVertices(verticesStage, detectedTopY)
                    val topWidth = if (tabletopVerticesStage.size >= 2) {
                        tabletopVerticesStage.maxOf { it.x } - tabletopVerticesStage.minOf { it.x }
                    } else {
                        vertexWidth
                    }
                    val topDepth = if (tabletopVerticesStage.size >= 2) {
                        tabletopVerticesStage.maxOf { it.z } - tabletopVerticesStage.minOf { it.z }
                    } else {
                        vertexDepth
                    }
                    val topCenterX = if (tabletopVerticesStage.isNotEmpty()) {
                        (tabletopVerticesStage.maxOf { it.x } + tabletopVerticesStage.minOf { it.x }) * 0.5f
                    } else {
                        vertexCenterX
                    }
                    val topCenterZ = if (tabletopVerticesStage.isNotEmpty()) {
                        (tabletopVerticesStage.maxOf { it.z } + tabletopVerticesStage.minOf { it.z }) * 0.5f
                    } else {
                        vertexCenterZ
                    }
                    width = geometryFit?.widthMeters ?: topWidth
                    depth = geometryFit?.depthMeters ?: topDepth
                    centerX = geometryFit?.centerX ?: topCenterX
                    centerZ = geometryFit?.centerZ ?: topCenterZ
                    topY = detectedTopY
                    method = if (geometryFit != null) MeshTableFit.HEIGHT_METHOD else "MESH_VERTEX_BOUNDS"
                } else {
                    width = vertexWidth
                    depth = vertexDepth
                    centerX = vertexCenterX
                    centerZ = vertexCenterZ
                    topY = vertexTopY ?: (stage.y + bbox.y * 0.5f)
                    method = if (hasFloor) "MESH_VERTEX_BOUNDS" else "NO_TABLE_LABEL"
                }
                val bboxTopY = stage.y + bbox.y * 0.5f
                val distance = hypot(
                    (centerX - viewerX).toDouble(),
                    (centerZ - viewerZ).toDouble()
                ).toFloat()
                val contour = if (hasTable) {
                    geometryFit?.contourXZ?.takeIf { it.size >= 3 }
                        ?: SurfaceAnchorAnalyzer.contourFromTabletopVertices(verticesStage, topY)
                } else {
                    emptyList()
                }
                val fitLog = if (!hasTable && geometryFit != null) {
                    " unlabeledFit=(topY=${fmt3(geometryFit.topY)}, center=(${fmt3(geometryFit.centerX)},${fmt3(geometryFit.centerZ)}), " +
                        "size=(${fmt3(geometryFit.widthMeters)},${fmt3(geometryFit.depthMeters)}), " +
                        "area=${fmt3(geometryFit.areaM2)}, residual=${fmt3(geometryFit.residualMeters)}, " +
                        "triangles=${geometryFit.retainedTriangles}, contour=${geometryFit.contourXZ.size})"
                } else ""
                val line = "$baseLine bboxTopY=${fmt3(bboxTopY)} " +
                    "vertexTopY=${vertexTopY?.let { fmt3(it) } ?: "n/a"} " +
                    "width=${fmt3(width)} depth=${fmt3(depth)} center=(${fmt3(centerX)},${fmt3(centerZ)}) " +
                    "topY=${fmt3(topY)} distance=${fmt3(distance)} m method=$method$fitLog" +
                    (if (hasTable && contour.size >= 3) {
                        " tabletopVerts=${tabletopVerticesStage.size}/${verticesStage.size} " +
                            "contourBounds=(${fmt3(contour.minOf { it.x })}..${fmt3(contour.maxOf { it.x })}, " +
                            "${fmt3(contour.minOf { it.z })}..${fmt3(contour.maxOf { it.z })})"
                    } else "") +
                    (geometryFit?.let {
                        " geometryFitTopY=${fmt3(it.topY)} deltaBbox=${fmt3(it.topY - bboxTopY)} " +
                            "fitWidth=${fmt3(it.widthMeters)} fitDepth=${fmt3(it.depthMeters)} " +
                            "fitArea=${fmt3(it.areaM2)} fitResidual=${fmt3(it.residualMeters)}"
                    } ?: "")
                val ev = NativeAnchorEvidence(
                    source = SurfaceSource.MESH_ANCHOR,
                    anchorUuid = anchor.anchorUUID.toString(),
                    semanticLabels = semantics,
                    rawAnchorPositionMeters = raw,
                    stageAnchorPositionMeters = stage,
                    tableTopYMeters = topY,
                    widthMeters = width,
                    depthMeters = depth,
                    heightMethod = method,
                    vertexCount = anchor.vertices.size,
                    indexCount = anchor.indices.size,
                    distanceFromViewerMeters = distance,
                    evidenceLine = line
                )
                evidence += ev
                if (BuildConfig.DEBUG) Log.i(TAG_SURFACE, line)
                candidates += NativePlaneCandidate(
                    anchorUuid = anchor.anchorUUID.toString(),
                    semanticLabel = label,
                    isHorizontalUpward = hasTable || hasFloor,
                    positionX = centerX,
                    positionY = topY,
                    positionZ = centerZ,
                    widthMeters = width,
                    depthMeters = depth,
                    source = SurfaceSource.MESH_ANCHOR,
                    heightMethod = method,
                    evidence = ev,
                    vertexCount = anchor.vertices.size,
                    indexCount = anchor.indices.size,
                    contourXZ = contour,
                    viewerDistanceMeters = if (viewerPoseAvailable) distance else null,
                    viewerDistanceKnown = viewerPoseAvailable
                )
                if (!hasTable && geometryFit != null && geometryFit.contourXZ.size >= 3) {
                    val topEvidence = NativeAnchorEvidence(
                        source = SurfaceSource.MESH_ANCHOR,
                        anchorUuid = anchor.anchorUUID.toString(),
                        semanticLabels = semantics + MESH_TABLE_SURFACE_LABEL,
                        rawAnchorPositionMeters = raw,
                        stageAnchorPositionMeters = stage,
                        tableTopYMeters = geometryFit.topY,
                        widthMeters = geometryFit.widthMeters,
                        depthMeters = geometryFit.depthMeters,
                        heightMethod = "MESH_GEOMETRY_FIT_UNLABELED",
                        vertexCount = anchor.vertices.size,
                        indexCount = anchor.indices.size,
                        distanceFromViewerMeters = hypot(
                            (geometryFit.centerX - viewerX).toDouble(),
                            (geometryFit.centerZ - viewerZ).toDouble()
                        ).toFloat(),
                        evidenceLine = line
                    )
                    candidates += NativePlaneCandidate(
                        anchorUuid = anchor.anchorUUID.toString(),
                        semanticLabel = MESH_TABLE_SURFACE_LABEL,
                        isHorizontalUpward = true,
                        positionX = geometryFit.centerX,
                        positionY = geometryFit.topY,
                        positionZ = geometryFit.centerZ,
                        widthMeters = geometryFit.widthMeters,
                        depthMeters = geometryFit.depthMeters,
                        source = SurfaceSource.MESH_ANCHOR,
                        heightMethod = "MESH_GEOMETRY_FIT_UNLABELED",
                        evidence = topEvidence,
                        vertexCount = anchor.vertices.size,
                        indexCount = anchor.indices.size,
                        contourXZ = geometryFit.contourXZ,
                        viewerDistanceMeters = if (viewerPoseAvailable) hypot(
                            (geometryFit.centerX - viewerX).toDouble(),
                            (geometryFit.centerZ - viewerZ).toDouble()
                        ).toFloat() else null,
                        viewerDistanceKnown = viewerPoseAvailable
                    )
                }
            }
            return ProbeCollection(
                planeAnchorsObserved = observedPlanes.size,
                meshAnchorsObserved = observedMeshes.size,
                candidates = candidates,
                evidence = evidence,
                planeStateAfter = planeStateAfter,
                meshStateAfter = meshStateAfter
            )
        } finally {
            runCatching { planeSub?.cancel() }
            runCatching { meshSub?.cancel() }
            if (meshStarted) runCatching { MeshTrackingManager.stop() }
            if (planeStarted) runCatching { PlaneTrackingManager.stop() }
        }
    }

    /**
     * Anchor transforms live in the tracking/SpatialContainer space; convert them on the main
     * thread into the SpatialView content root space ([Entity] from
     * `SpatialViewContent.localSpatialCoordinateSpace.origin`) before building geometry, model
     * placement or table-fit contours. Uses the SDK API directly instead of a hardcoded offset.
     */
    private suspend fun convertAnchorTransform(stageRoot: Entity?, transform: Transform): Transform {
        if (stageRoot == null) return transform
        return withContext(Dispatchers.Main.immediate) {
            runCatching { stageRoot.convertTransformFrom(transform, null) }.getOrDefault(transform)
        }
    }

    private fun transformVerticesToStage(
        vertices: List<Vector3>,
        transform: Transform
    ): List<Vec3> {
        if (vertices.isEmpty()) return emptyList()
        val quat = transform.quaternion
        val scale = transform.scale
        val pos = transform.position
        return vertices.map { local ->
            val rotated = quat.rotateVector(
                Vector3(local.x * scale.x, local.y * scale.y, local.z * scale.z)
            )
            Vec3(pos.x + rotated.x, pos.y + rotated.y, pos.z + rotated.z)
        }
    }

    private fun readSpatialRuntimeVersion(): String = runCatching {
        val systemProperties = Class.forName("android.os.SystemProperties")
        val get = systemProperties.getMethod("get", String::class.java, String::class.java)
        val raw = (get.invoke(null, "sys.spatial.runtime.versionname", "") as? String).orEmpty()
        val parsed = Regex("""versionname:([^,\]\s]+)""").find(raw)?.groupValues?.getOrNull(1)
        parsed ?: raw.takeIf { it.isNotBlank() } ?: "UNKNOWN"
    }.getOrDefault("UNKNOWN")

    private fun fmt3(value: Float): String = String.format(Locale.US, "%.3f", value)

    companion object {
        const val TAG_SURFACE: String = "SpatialSpecSurface"
    }
}
