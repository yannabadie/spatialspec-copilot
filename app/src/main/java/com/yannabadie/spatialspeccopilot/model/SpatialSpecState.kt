package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.audio.SpatialAudioCue
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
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
import com.yannabadie.spatialspeccopilot.scene.SurfaceOffsetSnapResult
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
    val isolatedPartIds: List<PartId> = emptyList(),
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
    /** Where the head looks, in degrees to the right of the front of the stage. Followed only while a table is too far. */
    val surfaceViewerHeadingDeg: Float = 0.0f,
    val selectedSurfaceCandidateId: String? = null,
    val hoveredSurfaceCandidateId: String? = null,
    val surfaceRejectedTableDistanceMeters: Float? = null,
    val surfaceOffsetXMeters: Float = 0.0f,
    val surfaceOffsetZMeters: Float = 0.0f,
    val surfaceSnappedToCenter: Boolean = true,
    val surfaceAutoPlaced: Boolean = false,
    val inspectorDetailsExpanded: Boolean = false,
    val advancedDrawerOpen: Boolean = false,
    /** `Engineer's tools`: the panels, the cuts, the scale and the turning of the module. Off at the start: the module, one sign and one card. */
    val engineerTools: Boolean = false,
    val tableFitRefusalMessage: String? = null,
    val spatialDragMode: SpatialDragMode = SpatialDragMode.ORBIT_3D,
    val isAudioMuted: Boolean = false,
    val isAmbientAudioEnabled: Boolean = true,
    val showOnboarding: Boolean = true,
    /** How the layout on the table was made. Only an approved proposal changes it, until a revision is put back as drawn. */
    val lastExecutionMode: CopilotExecutionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
    /** A scenario or typed words changed the view, and no revision and no reset has put it back since. */
    val presetViewApplied: Boolean = false,
    val usdzLoadedParts: Set<PartId> = emptySet(),
    val revision: Int = 0,
    val copilotHeadline: String = DEFAULT_HEADLINE,
    val copilotAdvisory: String = DEFAULT_ADVISORY,
    val recentActions: List<String> = listOf("Stage initialized · ORBITAL-DOCK-M4 docked (0% explode)"),
    val intentLog: List<CopilotIntentLogEntry> = emptyList(),
    val dslCommandLog: List<String> = emptyList(),
    val dslRequestLog: List<String> = emptyList(),
    val dslEventLog: List<String> = emptyList(),
    val lastSignOffBrief: EngineeringSignOffBrief? = null,
    val showSignOffCard: Boolean = false,
    val pendingProposal: DiagnosisProposal? = null,
    val activeGeometryCaseId: String? = null,
    val activeGeometryCase: GeometryCaseSpec? = null,
    val caseOverrides: Map<String, Float> = emptyMap(),
    val lastComputedDiagnosis: ComputedDiagnosis? = null,
    val lastAppliedRoomPlan: RoomPlanSummary? = null,
    val lastAppliedIsolationForced: Boolean? = null,
    val manualAvionicsOffsetXMeters: Float = 0.0f,
    val manualAvionicsOffsetYMeters: Float = 0.0f,
    /** The black box has been pulled since the start, or since the last reset: the invitation to do it is no longer shown. */
    val boxWasPulled: Boolean = false,
    val handPull: HandPull? = null
) {
    val activeParts: List<AssemblyPartSpec>
        get() = SpatialSpecCatalog.partsForVariant(designVariant)

    /** Parts currently shown in the scene: all five, or only the isolated conflict part(s). */
    val visibleParts: List<AssemblyPartSpec>
        get() = if (isolatedPartIds.isEmpty()) {
            activeParts
        } else {
            activeParts.filter { it.id in isolatedPartIds }
        }

    fun isPartVisible(partId: PartId): Boolean =
        isolatedPartIds.isEmpty() || partId in isolatedPartIds

    /** Closed, not cut, with all its parts: the module as it is measured. */
    val isWhole: Boolean
        get() = explodeFactor < 0.0005f && !sectionCutEnabled && isolatedPartIds.isEmpty()

    /** Parts actually rendered: active, not isolated away, and not masked by the section. */
    val renderedVisiblePartIds: List<PartId>
        get() = activeParts.map { it.id }.filter { isPartVisible(it) && sectionSliceFor(it).visible }

    /** Shared displayed table-centre offset. During isolation the rendered centre is the table centre. */
    val effectiveSurfaceOffsetXMeters: Float
        get() = if (isolatedPartIds.isNotEmpty()) 0f else surfaceOffsetXMeters

    val effectiveSurfaceOffsetZMeters: Float
        get() = if (isolatedPartIds.isNotEmpty()) 0f else surfaceOffsetZMeters

    /**
     * Last applied room plan only while it still describes the displayed scene: same table
     * dimensions/surface id, same scale/explode, section still enabled for a SECTION plan and
     * the isolated parts still displayed for an ISOLATE plan. Any view/scale/surface change
     * invalidates the stale plan so the verdict cannot advertise an unapplied view.
     */
    val activeRoomPlan: RoomPlanSummary?
        get() {
            val plan = lastAppliedRoomPlan ?: return null
            if (!plan.available) return null
            if (!isSurfaceLocked || !detectedSurface.isDetected) return null
            if (plan.tableId != null && plan.tableId != detectedSurface.surfaceId) return null
            if (plan.tableWidthMeters != null &&
                kotlin.math.abs(plan.tableWidthMeters - detectedSurface.widthMeters) > 0.002f
            ) return null
            if (plan.tableDepthMeters != null &&
                kotlin.math.abs(plan.tableDepthMeters - detectedSurface.depthMeters) > 0.002f
            ) return null
            if (kotlin.math.abs(plan.plannedScale - SceneSurfaceCatalog.clampScale(assemblyScale)) > 0.005f) {
                return null
            }
            if (kotlin.math.abs(
                    plan.plannedExplodeFraction - explodeFactor.coerceIn(0f, 1f)
                ) > 0.005f
            ) return null
            return when (plan.viewMode) {
                RoomPlanViewMode.SECTION -> if (sectionCutEnabled) plan else null
                RoomPlanViewMode.ISOLATE -> if (
                    isolatedPartIds.isNotEmpty() &&
                    isolatedPartIds.toSet() == plan.isolatedPartIds.toSet()
                ) {
                    plan
                } else {
                    null
                }
                RoomPlanViewMode.NORMAL -> plan
            }
        }

    /** The open proposal, as long as `Apply` can give it. A refused answer is only read: no step goes on from its places. */
    val applicableProposal: DiagnosisProposal?
        get() = pendingProposal?.takeUnless { it.isInfeasible }

    /** The open answer fits on this table, but not where the module stands: `NOT HERE`. */
    val refusedHere: Boolean
        get() = pendingProposal?.ai?.refusals?.contains(AiRefusal.NOT_HERE) == true

    /** What the open proposal shows of the table: its view, or that the table refuses it. Refused for another reason, it has no view. */
    val proposedRoomPlan: RoomPlanSummary?
        get() = pendingProposal?.roomPlan?.takeIf { it.refused || !pendingProposal.isInfeasible }

    /** Pending card plan wins while a proposal is open, otherwise the still-current room plan. */
    val displayedRoomPlan: RoomPlanSummary?
        get() = proposedRoomPlan ?: activeRoomPlan

    /**
     * The colour of the line around the table: red while the table refuses a change, and as long as the underlying model verdict says the
     * table is too small, even while a sign-off card or a non-room refusal hides that sign. An open Gemini answer with its own room plan
     * shows what that plan needs.
     */
    val tableLineTone: RoomPlanContourTone
        get() {
            val answer = pendingProposal?.ai != null
            return when {
                answer && proposedRoomPlan != null -> proposedRoomPlan.contourTone()
                tableFitRefusalMessage != null -> RoomPlanContourTone.RED
                SceneVerdictPolicy.evaluate(
                    copy(pendingProposal = null, showSignOffCard = false)
                ).tone == SceneVerdictTone.RED -> RoomPlanContourTone.RED
                else -> displayedRoomPlan.contourTone()
            }
        }

    val meshStatusBadge: String
        get() = UsdzAssetCatalog.formatMeshBadge(usdzLoadedParts.size, PartId.entries.size)

    val selectedPart: AssemblyPartSpec
        get() = partSpecFor(selectedPartId)

    val focusedPartId: PartId
        get() = hoveredPartId ?: selectedPartId

    val focusedPart: AssemblyPartSpec
        get() = partSpecFor(focusedPartId)

    /** The last thing applied, if it was a scenario. Asking, closing and typed views are not. */
    val lastScenario: CopilotScenarioId?
        get() = intentLog.firstOrNull { it.decision == "APPLIED" }?.let { last -> last.scenarioId?.takeIf { it.intentId == last.intentId } }

    val isSurfaceLocked: Boolean
        get() = surfacePlacementMode != SurfacePlacementMode.FLOATING_STAGE

    val isNativeSurfaceDetected: Boolean
        get() = detectedSurface.isDetected

    /** A real table is known, near or too far: `Snap Surface` asks for the seat at once, without a new search of 2 to 15 seconds. */
    val knowsATable: Boolean
        get() = detectedSurface.isDetected || surfaceCandidates.isNotEmpty() || surfaceFarTable != null

    /**
     * `Snap Surface` refuses [table] from where the head is. The limit holds only when the head is somewhere: without its position, no
     * table is refused.
     */
    fun isTooFar(table: DetectedHorizontalSurface): Boolean =
        surfaceViewerPoseAvailable && table.distanceFromViewerMeters(surfaceViewerX, surfaceViewerZ) > SceneSurfaceCatalog.MAX_TABLE_DISTANCE_M

    /** Where `SnapToSurface()` would place the module right now: on a real table, floating because it is too far, or on a reference tabletop. */
    val snapPlacementOutcome: SurfacePlacementMode
        get() {
            val ofTheArrow = surfaceFarTable?.takeIf { surfaceDiscoveryState == SurfaceDiscoveryState.TABLE_TOO_FAR }
            val chosenId = ofTheArrow?.surfaceId ?: selectedSurfaceCandidateId
            val known = (surfaceCandidates + listOfNotNull(ofTheArrow)).minWithOrNull(
                compareBy({ isTooFar(it) }, { it.surfaceId != chosenId }, { it.distanceFromViewerMeters(surfaceViewerX, surfaceViewerZ) })
            )
            val requested = known ?: detectedSurface
            val farBefore = ofTheArrow?.takeIf { requested == it || !requested.isDetected }
            val target = farBefore?.copy(mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE) ?: requested
            return when {
                (requested.isDetected || farBefore != null) && isTooFar(target) -> SurfacePlacementMode.FLOATING_STAGE
                !target.isDetected || target.mode == SurfacePlacementMode.FLOATING_STAGE -> SurfacePlacementMode.REFERENCE_FALLBACK
                else -> target.mode
            }
        }

    /** The tables with a ring to pinch. The near ones keep theirs once a table too far was chosen. */
    val tablesToPinch: List<DetectedHorizontalSurface>
        get() = when (surfaceDiscoveryState) {
            SurfaceDiscoveryState.TABLE_READY, SurfaceDiscoveryState.TABLE_TOO_FAR -> surfaceCandidates
            else -> emptyList()
        }

    val surfaceBadgeLabel: String
        get() = if (detectedSurface.isDetected && !isSurfaceLocked) {
            "SURFACE · TABLE READY — NOT SEATED"
        } else if (detectedSurface.isDetected) {
            detectedSurface.badgeLabel
        } else {
            when (surfaceDiscoveryState) {
                SurfaceDiscoveryState.TABLE_READY -> "SURFACE · TABLE READY (NOT SNAPPED)"
                SurfaceDiscoveryState.TABLE_TOO_FAR -> "SURFACE · $farTableLabel · ${if (isSurfaceLocked) "REFERENCE ONLY" else "FLOATING"}"
                SurfaceDiscoveryState.FLOOR_ONLY -> "SURFACE · FLOOR ONLY (NOT A TABLE) · REFERENCE ONLY"
                SurfaceDiscoveryState.OTHER_LABELS -> "SURFACE · NO TABLE LABEL · REFERENCE ONLY"
                SurfaceDiscoveryState.PERMISSION_REQUIRED -> "SURFACE · SCENE PERMISSION REQUIRED · REFERENCE ONLY"
                SurfaceDiscoveryState.UNSUPPORTED -> "SURFACE · UNSUPPORTED PLATFORM · REFERENCE ONLY"
                SurfaceDiscoveryState.ERROR -> "SURFACE · PROBE ERROR · REFERENCE ONLY"
                SurfaceDiscoveryState.TABLE_LOST -> "SURFACE · TABLE LOST · RESCAN"
                SurfaceDiscoveryState.NO_DATA -> "SURFACE · REFERENCE ONLY (NOT DETECTED)"
            }
        }

    /** The distance of this moment, as in the guidance text, and the answer that `Snap Surface` would give: without a head position, it seats. */
    private val farTableLabel: String
        get() {
            if (!surfaceViewerPoseAvailable) return "TABLE FOUND"
            val meters = SceneSurfaceCatalog.writtenDistance(surfaceGuidanceDistanceMeters ?: surfaceRejectedTableDistanceMeters ?: return "TABLE TOO FAR")
            return if (surfaceFarTable?.let(::isTooFar) != false) "TABLE TOO FAR ($meters m > 2.5 m)" else "TABLE $meters m AWAY"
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

    /** The table to go to. None without a head position: a way is counted from somewhere, and the last place known is not where one is. */
    private val tableToReach: DetectedHorizontalSurface?
        get() = surfaceFarTable?.takeIf { surfaceViewerPoseAvailable }

    val surfaceGuidanceDistanceMeters: Float?
        get() = tableToReach?.distanceFromViewerMeters(surfaceViewerX, surfaceViewerZ)

    /** Direction of the table that is too far, in degrees to the right of where the head looks. */
    val surfaceGuidanceAzimuthDeg: Float?
        get() = tableToReach?.let { far ->
            val dx = far.centerXMeters - surfaceViewerX
            val dz = far.centerZMeters - surfaceViewerZ
            if (hypot(dx.toDouble(), dz.toDouble()) < 0.0001) {
                0f
            } else {
                val bearing = Math.toDegrees(atan2(dx.toDouble(), (-dz).toDouble())).toFloat()
                ViewerPosePolicy.shorterWay(bearing - surfaceViewerHeadingDeg)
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
                    "Table %s m away · %s (%.0f°) · move %.1f m closer",
                    SceneSurfaceCatalog.writtenDistance(distance),
                    direction,
                    kotlin.math.abs(azimuth),
                    step
                )
            }
            if (surfaceNoTableInRoom) {
                return "No table found here. Look at a clear table, then press Rescan."
            }
            return null
        }

    /** The table under the module is close to the head, or lower than one looks. */
    val surfaceLowTableHint: String?
        get() {
            if (!isSurfaceLocked || !surfaceViewerPoseAvailable) return null
            val table = detectedSurface.takeIf { it.isDetected } ?: return null
            val distance = table.distanceFromViewerMeters(surfaceViewerX, surfaceViewerZ)
            if (distance >= 0.75f && table.elevationYMeters >= 0.95f) return null
            return String.format(
                Locale.US,
                "Table is close/below gaze (%.2f m away, y=%.2f m) — look down or step back; panels follow the assembly.",
                distance,
                table.elevationYMeters
            )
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
                detectedSurface.centerXMeters + effectiveSurfaceOffsetXMeters,
                detectedSurface.elevationYMeters + SceneSurfaceCatalog.BASE_COLLAR_BOTTOM_CLEARANCE_M * clampedScale,
                detectedSurface.centerZMeters + effectiveSurfaceOffsetZMeters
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

    /** The pins this view can carry, shown or not: none on a part that is away or behind the cut. */
    val pinsInThisView: List<MeasurementPinSpec>
        get() = measurementPins.filter(::isPinInView)

    private fun isPinInView(pin: MeasurementPinSpec): Boolean = isPartVisible(pin.partId) && sectionSliceFor(pin.partId).visible

    val maskedPartCount: Int
        get() = PartId.entries.count { isPartVisible(it) && sectionSliceFor(it).state == SectionPartState.MASKED }

    val slicedPartCount: Int
        get() = PartId.entries.count { isPartVisible(it) && sectionSliceFor(it).state == SectionPartState.SLICED }

    fun partSpecFor(partId: PartId): AssemblyPartSpec {
        val base = SpatialSpecCatalog.requirePart(partId, designVariant)
        val live = liveClearances
        val updated = base.constraints.map { constraint ->
            when {
                partId == PartId.AVIONICS_BAY && constraint.id == "CLR-AVN-01" ->
                    constraint.copy(
                        requiredMm = live.avnCore.requiredMm,
                        measuredMm = live.avnCore.measuredGapMm,
                        note = MEASURED_NOW
                    )
                partId == PartId.LIDAR_DOME && constraint.id == "CLR-OPT-01" ->
                    constraint.copy(
                        requiredMm = live.optAvn.requiredMm,
                        measuredMm = live.optAvn.measuredGapMm,
                        note = MEASURED_NOW
                    )
                else -> constraint
            }
        }
        return base.copy(constraints = updated)
    }

    fun worldOffsetFor(partId: PartId): Vec3 =
        EffectiveGeometry.boxFor(this, partId).centerMeters

    /**
     * Local offset used to draw a part. When a conflict part is isolated, its group is recentred
     * on the table centre and its lowest face rests on the TABLE plane (same local foot datum as
     * the full assembly collar).
     */
    fun displayOffsetFor(partId: PartId): Vec3 {
        val raw = worldOffsetFor(partId)
        if (isolatedPartIds.isEmpty()) return raw
        val group = activeParts.filter { it.id in isolatedPartIds }
        if (group.isEmpty()) return raw
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        group.forEach { part ->
            val box = EffectiveGeometry.boxFor(this, part.id)
            val center = box.centerMeters
            val half = box.sizeMeters * 0.5f
            minX = minOf(minX, center.x - half.x)
            maxX = maxOf(maxX, center.x + half.x)
            minY = minOf(minY, center.y - half.y)
            minZ = minOf(minZ, center.z - half.z)
            maxZ = maxOf(maxZ, center.z + half.z)
        }
        if (!minX.isFinite() || !maxX.isFinite() || !minY.isFinite() || !minZ.isFinite() || !maxZ.isFinite()) {
            return raw
        }
        val centerX = (minX + maxX) * 0.5f
        val centerZ = (minZ + maxZ) * 0.5f
        return raw + Vec3(
            -centerX,
            -minY - GeometryBaseCatalog.COLLAR_FOOT_BELOW_PIVOT_M,
            -centerZ
        )
    }

    /** Where a part is drawn: its display offset, shifted when a section cut shows a slice of it. */
    fun drawnOffsetFor(partId: PartId): Vec3 {
        val shift = sectionSliceFor(partId).localAxisShiftMeters
        return displayOffsetFor(partId) + when (sectionAxis) {
            SectionAxis.X_LATERAL -> Vec3(shift, 0f, 0f)
            SectionAxis.Y_AXIAL -> Vec3(0f, shift, 0f)
            SectionAxis.Z_FORE_AFT -> Vec3(0f, 0f, shift)
        }
    }

    /**
     * Schematic section: each partly crossed part is masked or axially compressed (minimum
     * 18% of its span); triangle meshes are never actually sliced. Uses the displayed offset
     * so an isolated group recentred on the table is cut at its displayed coordinates.
     */
    fun sectionSliceFor(partId: PartId): SectionSliceResult {
        if (!sectionCutEnabled) {
            return SectionSliceResult(
                state = SectionPartState.FULL,
                visible = true,
                scaleFraction = 1.0f,
                localAxisShiftMeters = 0.0f
            )
        }
        val pos = displayOffsetFor(partId)
        val halfExtents = EffectiveGeometry.boxFor(this, partId).sizeMeters * 0.5f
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
        showClearanceZones && isPartVisible(partId) && sectionSliceFor(partId).visible

    fun shouldShowPin(pin: MeasurementPinSpec): Boolean = showMeasurementPins && isPinInView(pin)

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
        val partOrigin = displayOffsetFor(partId)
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
            "Ready · works without a network"
        private const val MEASURED_NOW: String = "Measured between the two parts, where they stand now."
        private const val DEFAULT_ADVISORY: String =
            "Two gaps are too small: ${GapNames.CABLE} 19.5 mm (needs 30) and ${GapNames.LIDAR} 5.0 mm (needs 25)."
    }
}

object SpatialSpecReducer {
    private const val MAX_HISTORY = 4
    const val MAX_INTENT_LOG = 6
    const val MAX_DSL_COMMAND_LOG = 128

    /** Halves of a way of at most a metre: the edge is found within a fiftieth of a millimetre. */
    private const val EDGE_SEARCH_STEPS = 16
    const val SEATED_VIEW_OVERFLOW_MESSAGE: String =
        "SURFACE FIT REFUSED · the displayed view overflows the detected TABLE."
    private const val CENTERED_VIEW_OVERFLOW_MESSAGE: String =
        "SURFACE FIT REFUSED · placed view overflows the detected TABLE; kept centred."

    /**
     * Single journal cap: keeps the six most recent intent entries, but if the APPLIED entry of
     * the still-active case was evicted, puts it at the slot of the oldest kept entry.
     */
    private fun appendIntentEntry(
        existing: List<CopilotIntentLogEntry>,
        entry: CopilotIntentLogEntry,
        activeCaseId: String?
    ): List<CopilotIntentLogEntry> {
        val recent = (listOf(entry) + existing).take(MAX_INTENT_LOG).toMutableList()
        if (activeCaseId != null && recent.none { it.caseId == activeCaseId && it.decision == "APPLIED" }) {
            val activeApplied = existing.firstOrNull { it.caseId == activeCaseId && it.decision == "APPLIED" }
            if (activeApplied != null) {
                recent.removeAt(recent.lastIndex)
                recent.add(activeApplied)
            }
        }
        return recent
    }

    private fun invalidatePendingProposal(state: SpatialSpecState, reason: String): SpatialSpecState {
        val pending = state.pendingProposal ?: return state
        val nextSeq = (state.intentLog.firstOrNull()?.sequence ?: 0) + 1
        val aiLog = aiLogSource(pending.ai)
        val entry = CopilotIntentLogEntry(
            sequence = nextSeq,
            intentId = pending.intentId,
            scenarioId = null,
            providerId = pending.providerId,
            executionMode = aiLog.executionMode,
            userPrompt = pending.userPrompt,
            dslStatements = emptyList(),
            resultingVariant = state.designVariant,
            resultingAdvisories = pending.findings.count { it.status == ConstraintStatus.WARNING },
            source = aiLog.source,
            caseId = pending.caseId,
            inputHash = pending.inputHash,
            findingsSummary = pending.findings.joinToString("; ") { finding ->
                String.format(Locale.US, "%s %+.2f mm (%s)", finding.ruleId, finding.marginMm, finding.status.name)
            },
            decision = "REFUSED",
            ai = pending.ai
        )
        return state.copy(
            pendingProposal = null,
            recentActions = prependLog(
                state.recentActions,
                "Pending diagnosis invalidated: $reason"
            ),
            intentLog = appendIntentEntry(state.intentLog, entry, state.activeGeometryCaseId)
        )
    }

    private fun confirmationSurfaceMismatch(
        state: SpatialSpecState,
        plan: RoomPlanSummary?
    ): String? {
        if (plan == null) return null
        if (!plan.available && plan.tableId == null) return null
        if (!state.isSurfaceLocked || !state.detectedSurface.isDetected ||
            state.surfacePlacementMode != SurfacePlacementMode.DEVICE_SPATIAL_SURFACE
        ) {
            return "COMPUTED PLAN INVALIDATED · the table changed since the proposal — rerun the diagnosis."
        }
        val tableId = plan.tableId
            ?: return "COMPUTED PLAN INVALIDATED · the proposal has no current table — rerun the diagnosis."
        if (tableId != state.detectedSurface.surfaceId) {
            return "COMPUTED PLAN INVALIDATED · the table changed since the proposal — rerun the diagnosis."
        }
        val width = plan.tableWidthMeters
        if (width != null && kotlin.math.abs(width - state.detectedSurface.widthMeters) > 0.002f) {
            return "COMPUTED PLAN INVALIDATED · the table size changed since the proposal — rerun the diagnosis."
        }
        val depth = plan.tableDepthMeters
        if (depth != null && kotlin.math.abs(depth - state.detectedSurface.depthMeters) > 0.002f) {
            return "COMPUTED PLAN INVALIDATED · the table size changed since the proposal — rerun the diagnosis."
        }
        return null
    }

    private fun refuseCopilotConfirmation(
        state: SpatialSpecState,
        proposal: DiagnosisProposal,
        reason: String,
        byTheTable: Boolean = false
    ): SpatialSpecState {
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
            scenarioId = null,
            providerId = proposal.providerId,
            executionMode = aiLogSource(proposal.ai).executionMode,
            userPrompt = proposal.userPrompt,
            dslStatements = emptyList(),
            resultingVariant = state.designVariant,
            resultingAdvisories = proposal.findings.count { it.status == ConstraintStatus.WARNING },
            source = aiLogSource(proposal.ai).source,
            caseId = proposal.caseId,
            inputHash = proposal.inputHash,
            findingsSummary = findingsSummary,
            decision = "REFUSED",
            ai = proposal.ai
        )
        return state.copy(
            pendingProposal = null,
            tableFitRefusalMessage = if (byTheTable) reason else state.tableFitRefusalMessage,
            copilotHeadline = "Computed Plan Refused · ${proposal.caseId}",
            copilotAdvisory = reason,
            showSignOffCard = false,
            revision = state.revision + 1,
            recentActions = prependLog(
                state.recentActions,
                "Computed plan refused [${proposal.caseId}]: $reason"
            ),
            intentLog = appendIntentEntry(state.intentLog, logEntry, state.activeGeometryCaseId)
        )
    }

    fun reduce(state: SpatialSpecState, action: SpatialAction): SpatialSpecState {
        val done = reduceAction(state, action)
        val next = when {
            action is PullStep && action.drag != null -> done.copy(handPull = pullOf(state, action))
            // Anything else that changes the model starts the pull again, from the place shown.
            done.handPull != null && sceneChanged(state, done) -> done.copy(handPull = null)
            else -> done
        }
        // The card hides the sign. Whatever makes it untrue also closes it; the exported file stays.
        val untrue = next.showSignOffCard && next.lastSignOffBrief?.stillDescribes(next) == false
        return if (untrue) next.copy(showSignOffCard = false) else next
    }

    /** Where what [action] pulls stands now: the model on its table, or the bay on the model. */
    private fun SpatialSpecState.placeOf(action: PullStep): Vec3 = when (action) {
        is SpatialAction.TranslateOnSurface -> Vec3(surfaceOffsetXMeters, 0f, surfaceOffsetZMeters)
        is SpatialAction.ManuallyMoveAvionics -> Vec3(manualAvionicsOffsetXMeters, manualAvionicsOffsetYMeters, 0f)
    }

    /** The pull that [action] goes on with, its own step included. A new drag, or a command without one, starts from the place shown. */
    private fun pullOf(state: SpatialSpecState, action: PullStep): HandPull {
        val bay = action is SpatialAction.ManuallyMoveAvionics
        val shown = state.placeOf(action)
        val pull = state.handPull?.takeIf { it.drag == action.drag && it.bay == bay } ?: HandPull(action.drag ?: 0, bay, shown, shown)
        return pull.copy(asked = pull.asked + action.step)
    }

    private fun reduceAction(state: SpatialSpecState, action: SpatialAction): SpatialSpecState {
        if (action is SpatialAction.ExecuteCopilotPlan) return executeCopilotPlan(state, action)
        if (action is SpatialAction.ProposeCopilotPlan) return reduceProposeCopilotPlan(state, action)
        val rawNext = reduceCore(state, action)
        val guarded = guardTableFitOverflow(state, action, rawNext)
        val reconciled = reconcileProposalAndPlan(state, action, guarded)
        if (reconciled === state && (
                action is SpatialAction.ConfirmCopilotProposal ||
                    action is SpatialAction.DismissCopilotProposal ||
                    action is SpatialAction.ProposeCopilotPlan
                )
        ) return state
        val mutations = appliedMutationsFor(state, reconciled, action)
        val request = if (SpatialActionClassifier.recordsRequest(action)) action.toDslString() else null
        val event = eventStringFor(action)
        val withMutations = if (mutations.isEmpty()) {
            reconciled
        } else {
            reconciled.copy(dslCommandLog = appendDslLogs(state.dslCommandLog, mutations))
        }
        val withRequest = if (request == null) {
            withMutations
        } else {
            withMutations.copy(dslRequestLog = appendDslLog(withMutations.dslRequestLog, request))
        }
        return if (event == null) {
            withRequest
        } else {
            withRequest.copy(dslEventLog = appendDslLog(withRequest.dslEventLog, event))
        }
    }

    /**
     * Validate the incoming proposal first. An invalid response gets its own REFUSED entry
     * and leaves the displayed pending proposal untouched; a valid replacement closes the old
     * proposal through invalidatePendingProposal before installation; a strictly identical
     * duplicate keeps the pending object and its trace unchanged.
     */
    private fun reduceProposeCopilotPlan(
        state: SpatialSpecState,
        action: SpatialAction.ProposeCopilotPlan
    ): SpatialSpecState {
        val incoming = action.proposal
        val currentContext = ProposalContext.from(state)
        val stored = incoming.context
        if (stored != null && stored != currentContext) {
            val reason = "COMPUTED PLAN INVALIDATED · the proposal context changed since it was computed — rerun the diagnosis."
            val nextSeq = (state.intentLog.firstOrNull()?.sequence ?: 0) + 1
            val findingsSummary = incoming.findings.joinToString("; ") { finding ->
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
                intentId = incoming.intentId,
                scenarioId = null,
                providerId = incoming.providerId,
                executionMode = aiLogSource(incoming.ai).executionMode,
                userPrompt = incoming.userPrompt,
                dslStatements = emptyList(),
                resultingVariant = state.designVariant,
                resultingAdvisories = incoming.findings.count { it.status == ConstraintStatus.WARNING },
                source = aiLogSource(incoming.ai).source,
                caseId = incoming.caseId,
                inputHash = incoming.inputHash,
                findingsSummary = findingsSummary,
                decision = "REFUSED",
                ai = incoming.ai
            )
            return state.copy(
                copilotHeadline = "Computed Plan Refused · ${incoming.caseId}",
                copilotAdvisory = reason,
                revision = state.revision + 1,
                recentActions = prependLog(
                    state.recentActions,
                    "Computed plan refused [${incoming.caseId}]: $reason"
                ),
                intentLog = appendIntentEntry(state.intentLog, logEntry, state.activeGeometryCaseId)
            )
        }
        val existing = state.pendingProposal
        if (existing != null && existing == incoming) return state
        val base = if (existing != null) {
            invalidatePendingProposal(state, "replaced by a new proposal")
        } else {
            state
        }
        val normalized = if (incoming.context == null) incoming.copy(context = currentContext) else incoming
        // A refusal belongs to what was asked before. What sticks out of the table by itself goes on being said.
        return enforceSeatingRule(base).copy(
            pendingProposal = normalized,
            lastComputedDiagnosis = normalized.diagnosis,
            showSignOffCard = false,
            copilotHeadline = normalized.headline,
            copilotAdvisory = normalized.rationale,
            recentActions = prependLog(
                base.recentActions,
                "Computed diagnosis proposed [${normalized.caseId}]: ${normalized.status.name} (awaiting confirmation)"
            ),
            dslEventLog = appendDslLog(base.dslEventLog, action.toDslString())
        )
    }

    private fun eventStringFor(action: SpatialAction): String? = when (SpatialActionClassifier.classify(action)) {
        SpatialActionCategory.PROPOSAL -> action.toDslString()
        SpatialActionCategory.EXPORT -> action.toDslString()
        SpatialActionCategory.LIFECYCLE -> if (action is SpatialAction.ResetWorkspace) action.toDslString() else null
        else -> null
    }

    private fun sceneChanged(previous: SpatialSpecState, next: SpatialSpecState): Boolean =
        previous.detectedSurface != next.detectedSurface ||
            previous.surfacePlacementMode != next.surfacePlacementMode ||
            kotlin.math.abs(previous.surfaceOffsetXMeters - next.surfaceOffsetXMeters) > 0.0001f ||
            kotlin.math.abs(previous.surfaceOffsetZMeters - next.surfaceOffsetZMeters) > 0.0001f ||
            previous.isolatedPartIds != next.isolatedPartIds ||
            kotlin.math.abs(previous.assemblyScale - next.assemblyScale) > 0.0001f ||
            kotlin.math.abs(previous.explodeFactor - next.explodeFactor) > 0.0001f ||
            kotlin.math.abs(previous.turntableYawDeg - next.turntableYawDeg) > 0.01f ||
            kotlin.math.abs(previous.turntablePitchDeg - next.turntablePitchDeg) > 0.01f ||
            previous.sectionCutEnabled != next.sectionCutEnabled ||
            previous.sectionAxis != next.sectionAxis ||
            kotlin.math.abs(previous.sectionDepth - next.sectionDepth) > 0.0001f ||
            previous.designVariant != next.designVariant ||
            previous.activeGeometryCaseId != next.activeGeometryCaseId ||
            previous.caseOverrides != next.caseOverrides ||
            kotlin.math.abs(previous.manualAvionicsOffsetXMeters - next.manualAvionicsOffsetXMeters) > 0.0001f ||
            kotlin.math.abs(previous.manualAvionicsOffsetYMeters - next.manualAvionicsOffsetYMeters) > 0.0001f

    private fun reconcileProposalAndPlan(
        previous: SpatialSpecState,
        action: SpatialAction,
        next: SpatialSpecState
    ): SpatialSpecState {
        var result = next
        if (previous.pendingProposal != null && result.pendingProposal === previous.pendingProposal) {
            val stored = previous.pendingProposal!!.context
            val now = ProposalContext.from(result)
            if (stored != null && stored != now) {
                // The module has slid on its table, and nothing else changed: the answer of the AI stays, measured again at this place.
                val slid = stored.copy(surfaceOffsetXMeters = now.surfaceOffsetXMeters, surfaceOffsetZMeters = now.surfaceOffsetZMeters) == now
                val again = if (slid) AiProposalBuilder.again(result, previous.pendingProposal) else null
                result = if (again != null) result.copy(pendingProposal = again) else invalidatePendingProposal(result, "proposal context changed")
            }
        }
        if (result.lastAppliedRoomPlan != null &&
            result.lastAppliedRoomPlan === previous.lastAppliedRoomPlan &&
            action !is SpatialAction.ConfirmCopilotProposal &&
            SpatialActionClassifier.invalidatesAppliedPlan(action) &&
            sceneChanged(previous, result)
        ) {
            result = result.copy(lastAppliedRoomPlan = null)
        }
        if (result.isolatedPartIds.isEmpty() && result.lastAppliedIsolationForced != null) {
            result = result.copy(lastAppliedIsolationForced = null)
        }
        return result
    }

    fun diagnosisDecision(
        previous: SpatialSpecState,
        next: SpatialSpecState,
        action: SpatialAction
    ): String = when (action) {
        is SpatialAction.ProposeCopilotPlan -> if (next.pendingProposal != null) "PROPOSED" else "IGNORED"
        SpatialAction.ConfirmCopilotProposal -> {
            val pending = previous.pendingProposal
            if (pending == null) {
                "IGNORED"
            } else if (pending.status == DiagnosisStatus.INFEASIBLE) {
                "INFEASIBLE"
            } else {
                val previousSeq = previous.intentLog.firstOrNull()?.sequence ?: 0
                val added = next.intentLog.firstOrNull { it.sequence > previousSeq }
                added?.decision ?: "IGNORED"
            }
        }
        SpatialAction.DismissCopilotProposal -> {
            val pending = previous.pendingProposal
            when {
                pending == null -> "IGNORED"
                pending.status == DiagnosisStatus.INFEASIBLE -> "INFEASIBLE"
                else -> "DISMISSED"
            }
        }
        else -> "IGNORED"
    }

    private fun signedMeters(value: Float): String = String.format(Locale.US, "%+.3f", value)

    private fun fractionText(value: Float): String {
        val rounded = kotlin.math.round(value * 1000f) / 1000f
        return String.format(Locale.US, "%.3f", rounded).trimEnd('0').trimEnd('.')
    }

    /** Applied mutations are derived from actual before/after state values (millimetre precision). */
    private fun appliedMutationsFor(
        previous: SpatialSpecState,
        next: SpatialSpecState,
        action: SpatialAction
    ): List<String> {
        val out = mutableListOf<String>()
        if (previous.designVariant != next.designVariant) {
            out += SpatialAction.SetDesignVariant(next.designVariant).toDslString()
        }
        if (previous.selectedPartId != next.selectedPartId) {
            out += SpatialAction.SelectPart(next.selectedPartId).toDslString()
        }
        if (kotlin.math.abs(previous.assemblyScale - next.assemblyScale) > 0.0005f) {
            out += SpatialAction.SetAssemblyScale(next.assemblyScale).toDslString()
        }
        if (kotlin.math.abs(previous.explodeFactor - next.explodeFactor) > 0.0005f) {
            out += "SET_EXPLODE(${fractionText(next.explodeFactor)})"
        }
        if (kotlin.math.abs(previous.turntableYawDeg - next.turntableYawDeg) > 0.05f) {
            out += SpatialAction.SetTurntableYaw(next.turntableYawDeg).toDslString()
        }
        if (kotlin.math.abs(previous.turntablePitchDeg - next.turntablePitchDeg) > 0.05f) {
            out += SpatialAction.SetTurntablePitch(next.turntablePitchDeg).toDslString()
        }
        val avnDxMm = quantizedMm(next.manualAvionicsOffsetXMeters) - quantizedMm(previous.manualAvionicsOffsetXMeters)
        val avnDyMm = quantizedMm(next.manualAvionicsOffsetYMeters) - quantizedMm(previous.manualAvionicsOffsetYMeters)
        if (avnDxMm != 0 || avnDyMm != 0) {
            out += String.format(
                Locale.US,
                "MOVE_AVIONICS(%s, %s)",
                signedMeters(avnDxMm / 1000f),
                signedMeters(avnDyMm / 1000f)
            )
        }
        if (previous.isolatedPartIds.toSet() != next.isolatedPartIds.toSet()) {
            out += SpatialAction.SetIsolation(next.isolatedPartIds).toDslString()
        }
        val prevXMm = quantizedMm(previous.surfaceOffsetXMeters)
        val prevZMm = quantizedMm(previous.surfaceOffsetZMeters)
        val nextXMm = quantizedMm(next.surfaceOffsetXMeters)
        val nextZMm = quantizedMm(next.surfaceOffsetZMeters)
        val offsetChanged = prevXMm != nextXMm || prevZMm != nextZMm
        if (previous.sectionCutEnabled != next.sectionCutEnabled ||
            previous.sectionAxis != next.sectionAxis ||
            kotlin.math.abs(previous.sectionDepth - next.sectionDepth) > 0.0005f
        ) {
            out += SpatialAction.SetSectionCut(
                enabled = next.sectionCutEnabled,
                axis = next.sectionAxis,
                depth = next.sectionDepth
            ).toDslString()
        }
        if (previous.showClearanceZones != next.showClearanceZones) {
            out += SpatialAction.SetClearanceZones(next.showClearanceZones).toDslString()
        }
        if (previous.showMeasurementPins != next.showMeasurementPins) {
            out += SpatialAction.SetMeasurementPins(next.showMeasurementPins).toDslString()
        }
        val modeChanged = previous.surfacePlacementMode != next.surfacePlacementMode
        val identityChanged = previous.detectedSurface.surfaceId != next.detectedSurface.surfaceId ||
            previous.detectedSurface.anchorUuid != next.detectedSurface.anchorUuid ||
            previous.detectedSurface.source != next.detectedSurface.source
        val planSteps = (action as? SpatialAction.ExecuteCopilotPlan)?.steps.orEmpty()
        val snapTransition = action is SpatialAction.SnapToSurface ||
            planSteps.any { it is SpatialAction.SnapToSurface } ||
            (action == SpatialAction.ToggleSurfacePlacement &&
                next.surfacePlacementMode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE)
        val floatTransition = action is SpatialAction.FloatInStage ||
            planSteps.any { it is SpatialAction.FloatInStage } ||
            (action == SpatialAction.ToggleSurfacePlacement &&
                next.surfacePlacementMode == SurfacePlacementMode.FLOATING_STAGE)
        when {
            action is SpatialAction.SurfaceLost && modeChanged ->
                out += SpatialAction.SurfaceLost.toDslString()
            action is SpatialAction.SurfacePermissionLost && modeChanged ->
                out += SpatialAction.SurfacePermissionLost.toDslString()
            modeChanged && next.surfacePlacementMode == SurfacePlacementMode.FLOATING_STAGE ->
                out += SpatialAction.FloatInStage.toDslString()
            action is SpatialAction.SelectSurfaceCandidate &&
                (modeChanged || identityChanged || offsetChanged) ->
                out += SpatialAction.SelectSurfaceCandidate(next.detectedSurface.surfaceId).toDslString()
            // A table too far leaves the module in the air: nothing was seated.
            next.isSurfaceLocked && (modeChanged || identityChanged || (snapTransition && offsetChanged)) ->
                out += "SNAP_TO_SURFACE(DETECTED)"
        }
        if (offsetChanged) {
            val skipOffsetForSnap = snapTransition
            val skipOffsetForFloat = floatTransition ||
                (modeChanged && next.surfacePlacementMode != SurfacePlacementMode.DEVICE_SPATIAL_SURFACE)
            if (!skipOffsetForSnap && !skipOffsetForFloat) {
                if (action is SpatialAction.TranslateOnSurface) {
                    val dx = (nextXMm - prevXMm) / 1000f
                    val dz = (nextZMm - prevZMm) / 1000f
                    out += String.format(Locale.US, "SLIDE_SURFACE(%s, %s)", signedMeters(dx), signedMeters(dz))
                } else {
                    out += String.format(
                        Locale.US,
                        "SET_SURFACE_OFFSET(%s, %s)",
                        signedMeters(nextXMm / 1000f),
                        signedMeters(nextZMm / 1000f)
                    )
                }
            }
        }
        return out.takeLast(MAX_DSL_COMMAND_LOG)
    }

    private fun quantizedMm(valueMeters: Float): Int = kotlin.math.round(valueMeters * 1000f).toInt()

    /** Verifies the displayed footprint after a seat/placement; falls back to centre and reports. */
    private fun validateSeatedPlacement(candidate: SpatialSpecState): SpatialSpecState {
        if (!candidate.detectedSurface.isDetected ||
            candidate.surfacePlacementMode != SurfacePlacementMode.DEVICE_SPATIAL_SURFACE
        ) {
            return candidate
        }
        if (TableFitPlanner.fitsAt(candidate)) {
            return candidate.copy(tableFitRefusalMessage = null)
        }
        val centered = candidate.copy(
            surfaceOffsetXMeters = 0f,
            surfaceOffsetZMeters = 0f,
            surfaceSnappedToCenter = true,
            surfaceAutoPlaced = false
        )
        return centered.copy(
            tableFitRefusalMessage = if (TableFitPlanner.fitsAt(centered)) {
                CENTERED_VIEW_OVERFLOW_MESSAGE
            } else {
                SEATED_VIEW_OVERFLOW_MESSAGE
            }
        )
    }

    private fun nativeSlideBounds(state: SpatialSpecState): SurfaceOffsetBounds? {
        if (!state.detectedSurface.isDetected) return null
        val footprint = TableFitPlanner.projectedFootprint(state)
        return TableFitPlanner.offsetBounds(state.detectedSurface, footprint)
    }

    private data class SlideTarget(
        val rawX: Float,
        val rawZ: Float,
        val floatingAtStep: Boolean = false
    )

    private data class PlacementGesture(
        val isScaleChange: Boolean = false,
        val isSlide: Boolean = false,
        val isolationLockedSlide: Boolean = false,
        val byHand: Boolean = false,
        val rawX: Float = 0f,
        val rawZ: Float = 0f,
        val slides: List<SlideTarget> = emptyList()
    )

    private data class PlacementJudgment(
        val state: SpatialSpecState,
        val refused: Boolean
    )

    private fun stateOverflow(state: SpatialSpecState): Float = TableFitPlanner.projectedOffsetOverflow(
        state.detectedSurface,
        TableFitPlanner.projectedFootprint(state),
        state.effectiveSurfaceOffsetXMeters,
        state.effectiveSurfaceOffsetZMeters
    )

    private fun placementGestureFor(previous: SpatialSpecState, action: SpatialAction): PlacementGesture {
        val movesTable = action is SpatialAction.TranslateOnSurface || action is SpatialAction.SetSurfaceOffset
        val byHand = action is PullStep && action.drag != null
        if (movesTable) {
            val rawX = when (action) {
                is SpatialAction.TranslateOnSurface -> pullOf(previous, action).asked.x
                is SpatialAction.SetSurfaceOffset -> action.offsetXMeters
                else -> previous.surfaceOffsetXMeters
            }
            val rawZ = when (action) {
                is SpatialAction.TranslateOnSurface -> pullOf(previous, action).asked.z
                is SpatialAction.SetSurfaceOffset -> action.offsetZMeters
                else -> previous.surfaceOffsetZMeters
            }
            return PlacementGesture(
                isSlide = true,
                isolationLockedSlide = previous.isolatedPartIds.isNotEmpty(),
                byHand = byHand,
                rawX = rawX,
                rawZ = rawZ,
                slides = listOf(SlideTarget(rawX, rawZ))
            )
        }
        val isScaleChange = action is SpatialAction.SetAssemblyScale || action is SpatialAction.ScaleAssemblyBy
        return PlacementGesture(isScaleChange = isScaleChange, byHand = byHand)
    }

    /**
     * Single acceptance rule for guarded placement gestures and executed plans.
     * The candidate is accepted when it fits, or when the reference already overflows and the
     * candidate overflow does not exceed the reference overflow. Otherwise the reference is kept
     * with the refusal message. A still-overflowing accepted view carries the seating message.
     */
    private fun judgeTableFitPlacement(
        reference: SpatialSpecState,
        candidate: SpatialSpecState,
        gesture: PlacementGesture
    ): PlacementJudgment {
        if (candidate === reference) return PlacementJudgment(candidate, false)
        val slides = gesture.slides
        val seatedReference = reference.surfacePlacementMode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE &&
            reference.detectedSurface.isDetected
        if (slides.any { it.floatingAtStep } ||
            (slides.isNotEmpty() && reference.surfacePlacementMode == SurfacePlacementMode.FLOATING_STAGE)
        ) {
            val message = "SLIDE REFUSED · not seated on the native TABLE — snap to surface first."
            return PlacementJudgment(
                reference.copy(
                    copilotHeadline = "Table Slide Refused",
                    copilotAdvisory = message,
                    tableFitRefusalMessage = message,
                    recentActions = prependLog(
                        reference.recentActions,
                        "Table slide refused: not seated on the native TABLE"
                    )
                ),
                true
            )
        }
        if (slides.isNotEmpty() && seatedReference) {
            val isolationLocked = gesture.isolationLockedSlide || candidate.isolatedPartIds.isNotEmpty()
            if (isolationLocked) {
                val message = "TABLE TRANSLATION LOCKED · isolation active — the conflicting part is recentred on the TABLE."
                return PlacementJudgment(
                    reference.copy(
                        copilotHeadline = "Table Translation Locked in Isolation",
                        copilotAdvisory = message,
                        tableFitRefusalMessage = message,
                        recentActions = prependLog(
                            reference.recentActions,
                            "Table slide refused: isolation locked to TABLE centre"
                        )
                    ),
                    true
                )
            }
            // Bounds are checked on the final geometry of the judged candidate.
            val finalGeometry = if (candidate.surfacePlacementMode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE &&
                candidate.detectedSurface.isDetected
            ) {
                candidate
            } else {
                reference
            }
            val bounds = TableFitPlanner.offsetBounds(
                surface = finalGeometry.detectedSurface,
                footprint = TableFitPlanner.projectedFootprint(finalGeometry)
            )
            for (slide in slides) {
                val rawX = slide.rawX
                val rawZ = slide.rawZ
                val destinationOutside = !bounds.valid ||
                    rawX < bounds.minX - 0.0002f || rawX > bounds.maxX + 0.0002f ||
                    rawZ < bounds.minZ - 0.0002f || rawZ > bounds.maxZ + 0.0002f
                if (destinationOutside) {
                    val message = String.format(
                        Locale.US,
                        "SLIDE REFUSED · destination (%+.3f, %+.3f) m is outside the projected fit bounds " +
                            "X [%+.3f, %+.3f] Z [%+.3f, %+.3f] — %s.",
                        rawX, rawZ, bounds.minX, bounds.maxX, bounds.minZ, bounds.maxZ,
                        if (gesture.byHand) "the module stops at the edge" else "previous offset kept"
                    )
                    return PlacementJudgment(
                        reference.copy(
                            copilotHeadline = "Table Slide Refused",
                            copilotAdvisory = message,
                            tableFitRefusalMessage = message,
                            recentActions = prependLog(
                                reference.recentActions,
                                "Table slide refused: raw destination outside bounds"
                            )
                        ),
                        true
                    )
                }
            }
        }
        if (reference.surfacePlacementMode != SurfacePlacementMode.DEVICE_SPATIAL_SURFACE ||
            !reference.detectedSurface.isDetected
        ) {
            return PlacementJudgment(candidate.copy(tableFitRefusalMessage = null), false)
        }
        if (TableFitPlanner.fitsAt(candidate)) {
            // 1.60x threshold: preview a 62% exploded view even when the current view fits; if
            // the assembled model fits but that preview overruns, engage the schematic section.
            if (gesture.isScaleChange && candidate.isolatedPartIds.isEmpty() && candidate.assemblyScale >= 1.60f) {
                val sectionCandidate = candidate.copy(explodeFactor = 0f)
                if (TableFitPlanner.fitsAt(sectionCandidate)) {
                    val caseSpec = EffectiveGeometry.caseForState(sectionCandidate)
                    val plan = RoomDiagnosisPlanner.plan(
                        caseSpec = caseSpec,
                        state = sectionCandidate,
                        requestedExplodeFraction = maxOf(candidate.explodeFactor, 0.62f),
                        requestedScale = candidate.assemblyScale,
                        explodedPreview = true
                    )
                    if (plan.viewMode == RoomPlanViewMode.SECTION) {
                        val scaleLabel = String.format(Locale.US, "%.2fx", candidate.assemblyScale)
                        return PlacementJudgment(
                            sectionCandidate.copy(
                                sectionCutEnabled = true,
                                sectionAxis = plan.sectionAxis ?: reference.sectionAxis,
                                sectionDepth = plan.sectionDepth ?: reference.sectionDepth,
                                tableFitRefusalMessage = null,
                                lastAppliedRoomPlan = plan,
                                copilotHeadline = "Section cut · $scaleLabel",
                                copilotAdvisory = "Exploded view ran " +
                                    "${TableFitPlanner.pastTheUsableEdge(plan.explodedOverrunMeters)} at $scaleLabel; switched to section cut.",
                                recentActions = prependLog(
                                    reference.recentActions,
                                    "Section cut engaged at $scaleLabel"
                                )
                            ),
                            false
                        )
                    }
                }
            }
            return PlacementJudgment(candidate.copy(tableFitRefusalMessage = null), false)
        }
        // Above 1.001x (below the 1.60x preview threshold), a section is engaged only when the
        // currently displayed exploded view actually overflows but the assembled view fits.
        if (gesture.isScaleChange && candidate.isolatedPartIds.isEmpty() && candidate.assemblyScale > 1.001f) {
            val sectionCandidate = candidate.copy(explodeFactor = 0f)
            if (TableFitPlanner.fitsAt(sectionCandidate)) {
                val caseSpec = EffectiveGeometry.caseForState(sectionCandidate)
                val plan = RoomDiagnosisPlanner.plan(
                    caseSpec = caseSpec,
                    state = sectionCandidate,
                    requestedExplodeFraction = candidate.explodeFactor,
                    requestedScale = candidate.assemblyScale,
                    explodedPreview = true
                )
                if (plan.viewMode == RoomPlanViewMode.SECTION) {
                    val fit = TableFitPlanner.evaluate(candidate)
                    val overrun = fit?.let {
                        maxOf(it.overflowXMeters, it.overflowZMeters, it.contourOverflowMeters)
                    } ?: plan.explodedOverrunMeters
                    val scaleLabel = String.format(Locale.US, "%.2fx", candidate.assemblyScale)
                    return PlacementJudgment(
                        sectionCandidate.copy(
                            sectionCutEnabled = true,
                            sectionAxis = plan.sectionAxis ?: reference.sectionAxis,
                            sectionDepth = plan.sectionDepth ?: reference.sectionDepth,
                            tableFitRefusalMessage = null,
                            lastAppliedRoomPlan = plan,
                            copilotHeadline = "Section cut · $scaleLabel",
                            copilotAdvisory = "Exploded view ran " +
                                "${TableFitPlanner.pastTheUsableEdge(overrun)} at $scaleLabel; switched to section cut.",
                            recentActions = prependLog(
                                reference.recentActions,
                                "Section cut engaged at $scaleLabel"
                            )
                        ),
                        false
                    )
                }
            }
        }
        val referenceFits = TableFitPlanner.fitsAt(reference)
        val referenceOverflow = stateOverflow(reference)
        val candidateOverflow = stateOverflow(candidate)
        if (!referenceFits && candidateOverflow <= referenceOverflow + 0.00001f) {
            return PlacementJudgment(
                candidate.copy(tableFitRefusalMessage = SEATED_VIEW_OVERFLOW_MESSAGE),
                false
            )
        }
        val fit = TableFitPlanner.evaluate(candidate)
        val recommendation = fit?.recommendation ?: SEATED_VIEW_OVERFLOW_MESSAGE
        return PlacementJudgment(
            reference.copy(
                copilotHeadline = "Table Fit Overrun — Refused",
                copilotAdvisory = recommendation,
                tableFitRefusalMessage = recommendation,
                recentActions = prependLog(
                    reference.recentActions,
                    "Table fit: change refused (overflows detected TABLE)"
                )
            ),
            true
        )
    }

    private fun enforceSeatingRule(candidate: SpatialSpecState): SpatialSpecState {
        if (candidate.surfacePlacementMode != SurfacePlacementMode.DEVICE_SPATIAL_SURFACE ||
            !candidate.detectedSurface.isDetected
        ) {
            return candidate.copy(tableFitRefusalMessage = null)
        }
        if (!TableFitPlanner.fitsAt(candidate)) {
            return candidate.copy(tableFitRefusalMessage = SEATED_VIEW_OVERFLOW_MESSAGE)
        }
        return if (candidate.tableFitRefusalMessage == CENTERED_VIEW_OVERFLOW_MESSAGE) {
            candidate
        } else {
            candidate.copy(tableFitRefusalMessage = null)
        }
    }

    private fun guardTableFitOverflow(
        previous: SpatialSpecState,
        action: SpatialAction,
        next: SpatialSpecState
    ): SpatialSpecState {
        if (next === previous) return next
        return when (SpatialActionClassifier.placementRule(action)) {
            SpatialPlacementRule.OTHER -> next
            SpatialPlacementRule.ENVIRONMENT -> enforceSeatingRule(next)
            SpatialPlacementRule.SEATING -> enforceSeatingRule(next)
            SpatialPlacementRule.GUARDED -> {
                if (action is SpatialAction.ExecuteCopilotPlan ||
                    action is SpatialAction.ConfirmCopilotProposal
                ) {
                    next
                } else if (previous.surfacePlacementMode != SurfacePlacementMode.DEVICE_SPATIAL_SURFACE ||
                    !previous.detectedSurface.isDetected
                ) {
                    if (next.tableFitRefusalMessage != null) next
                    else next.copy(tableFitRefusalMessage = null)
                } else {
                    val gesture = placementGestureFor(previous, action)
                    val judgment = judgeTableFitPlacement(previous, next, gesture)
                    if (judgment.refused && action is PullStep && gesture.byHand && !gesture.isolationLockedSlide) {
                        asFarAsTheTableGoes(previous, action, next, judgment.state)
                    } else {
                        judgment.state
                    }
                }
            }
        }
    }

    /**
     * A command names a place: refused, it leaves everything where it was. A hand goes on past the edge: what it pulls stays under it as far
     * as the table goes, with the words of the refusal.
     */
    private fun asFarAsTheTableGoes(
        previous: SpatialSpecState,
        action: PullStep,
        asked: SpatialSpecState,
        refused: SpatialSpecState
    ): SpatialSpecState {
        val told = asked.copy(
            copilotHeadline = refused.copilotHeadline,
            copilotAdvisory = refused.copilotAdvisory,
            tableFitRefusalMessage = refused.tableFitRefusalMessage,
            recentActions = refused.recentActions
        )
        if (TableFitPlanner.fitsAt(told)) return told
        fun at(place: Vec3) = when (action) {
            is SpatialAction.TranslateOnSurface ->
                told.copy(surfaceOffsetXMeters = place.x, surfaceOffsetZMeters = place.z, surfaceSnappedToCenter = false)
            is SpatialAction.ManuallyMoveAvionics ->
                told.copy(manualAvionicsOffsetXMeters = place.x, manualAvionicsOffsetYMeters = place.y)
        }
        // The last place that fits, on the way from one that does. From the middle of the table, the model goes along the edge with the hand.
        val from = pullOf(previous, action).from
        var outside = asked.placeOf(action)
        val first = when (action) {
            is SpatialAction.TranslateOnSurface ->
                nativeSlideBounds(previous)?.run { Vec3((minX + maxX) * 0.5f, 0f, (minZ + maxZ) * 0.5f) } ?: from
            is SpatialAction.ManuallyMoveAvionics -> from.copy(y = outside.y)
        }
        var inside = listOf(first, from).firstOrNull { TableFitPlanner.fitsAt(at(it)) } ?: return refused
        repeat(EDGE_SEARCH_STEPS) {
            val half = (inside + outside) * 0.5f
            if (TableFitPlanner.fitsAt(at(half))) inside = half else outside = half
        }
        return at(inside)
    }

    /**
     * A preset/free-text plan is one gesture. Steps are replayed through reduceCore without
     * intermediate guards, then the final cleaned state is judged once against the state before
     * the plan (or just after the last seating/reset step). Refusal restores the previous state.
     */
    private fun executeCopilotPlan(
        state: SpatialSpecState,
        action: SpatialAction.ExecuteCopilotPlan
    ): SpatialSpecState {
        var cursor = state
        var reference = state
        val slides = mutableListOf<SlideTarget>()
        var rawOffsetX = state.surfaceOffsetXMeters
        var rawOffsetZ = state.surfaceOffsetZMeters
        action.steps.forEach { step ->
            val floatingAtStep = cursor.surfacePlacementMode == SurfacePlacementMode.FLOATING_STAGE
            when (step) {
                is SpatialAction.TranslateOnSurface -> {
                    rawOffsetX += step.deltaXMeters
                    rawOffsetZ += step.deltaZMeters
                    slides += SlideTarget(rawOffsetX, rawOffsetZ, floatingAtStep)
                }
                is SpatialAction.SetSurfaceOffset -> {
                    rawOffsetX = step.offsetXMeters
                    rawOffsetZ = step.offsetZMeters
                    slides += SlideTarget(rawOffsetX, rawOffsetZ, floatingAtStep)
                }
                is SpatialAction.SetIsolation -> if (step.partIds.isNotEmpty()) {
                    rawOffsetX = 0f
                    rawOffsetZ = 0f
                }
                else -> Unit
            }
            cursor = reduceCore(cursor, step)
            if (step is SpatialAction.SnapToSurface || step is SpatialAction.FloatInStage ||
                step is SpatialAction.ResetWorkspace
            ) {
                reference = cursor
                rawOffsetX = cursor.surfaceOffsetXMeters
                rawOffsetZ = cursor.surfaceOffsetZMeters
            }
        }
        // The steps that name a revision, a table or the whole stage have cleared what goes with it. The approved plan, the move made by
        // hand and the parts shown stay under all the others: « Explode 80% » opens the plan on the table, it does not take it away.
        val cleaned = cursor.copy(
            dslCommandLog = state.dslCommandLog,
            dslRequestLog = state.dslRequestLog,
            dslEventLog = state.dslEventLog,
            showOnboarding = false,
            revision = state.revision + 1
        )
        val gesture = PlacementGesture(
            isScaleChange = action.steps.any {
                it is SpatialAction.SetAssemblyScale || it is SpatialAction.ScaleAssemblyBy
            },
            isSlide = slides.isNotEmpty(),
            isolationLockedSlide = slides.isNotEmpty() && cleaned.isolatedPartIds.isNotEmpty(),
            slides = slides
        )
        // A scenario asks for « open », not for a number: 75% was refused where the module arrives in a living room, and 55% fits.
        val opened = if (action.opensToFit) TableFitPlanner.openedToFit(cleaned) else cleaned
        val judgment = judgeTableFitPlacement(reference, opened, gesture)
        val summary = judgment.state.auditSummary
        if (judgment.refused) {
            val nextSeq = (state.intentLog.firstOrNull()?.sequence ?: 0) + 1
            val logEntry = CopilotIntentLogEntry(
                sequence = nextSeq,
                intentId = action.intentId,
                scenarioId = action.scenarioId,
                providerId = action.providerId,
                executionMode = action.executionMode,
                userPrompt = action.userPrompt,
                dslStatements = emptyList(),
                resultingVariant = state.designVariant,
                resultingAdvisories = state.auditSummary.warningParts,
                decision = "REFUSED"
            )
            return state.copy(
                revision = state.revision + 1,
                copilotHeadline = "Refused · nothing was changed",
                copilotAdvisory = judgment.state.copilotAdvisory,
                tableFitRefusalMessage = judgment.state.tableFitRefusalMessage,
                recentActions = prependLog(
                    state.recentActions,
                    "Copilot [${action.intentId}]: refused (${judgment.state.copilotHeadline})"
                ),
                intentLog = appendIntentEntry(state.intentLog, logEntry, state.activeGeometryCaseId)
            )
        }
        // As with a button: a proposal waits as long as the view it was measured with is there.
        val judged = reconcileProposalAndPlan(state, action, judgment.state)
        val invalidationBase = if (state.pendingProposal != null && judged.pendingProposal == null) {
            invalidatePendingProposal(state, "copilot plan executed")
        } else {
            state
        }
        val actualMutations = appliedMutationsFor(invalidationBase, judged, action)
        val (appliedHeadline, appliedAdvisory) = copilotPlanPresentation(
            action = action,
            final = judged,
            autoSection = judged.lastAppliedRoomPlan !== state.lastAppliedRoomPlan &&
                judged.lastAppliedRoomPlan?.viewMode == RoomPlanViewMode.SECTION &&
                action.steps.none { it is SpatialAction.SetSectionCut && it.enabled }
        )
        val nextSeq = (invalidationBase.intentLog.firstOrNull()?.sequence ?: 0) + 1
        val logEntry = CopilotIntentLogEntry(
            sequence = nextSeq,
            intentId = action.intentId,
            scenarioId = action.scenarioId,
            providerId = action.providerId,
            executionMode = action.executionMode,
            userPrompt = action.userPrompt,
            dslStatements = actualMutations,
            resultingVariant = judged.designVariant,
            resultingAdvisories = summary.warningParts,
            decision = "APPLIED"
        )
        return judged.copy(
            presetViewApplied = action.steps.lastOrNull() != SpatialAction.ResetWorkspace &&
                (state.presetViewApplied || actualMutations.isNotEmpty()),
            dslCommandLog = appendDslLogs(invalidationBase.dslCommandLog, actualMutations),
            dslRequestLog = invalidationBase.dslRequestLog,
            dslEventLog = appendDslLog(invalidationBase.dslEventLog, action.toDslString()),
            showOnboarding = false,
            revision = state.revision + 1,
            copilotHeadline = appliedHeadline,
            copilotAdvisory = appliedAdvisory,
            recentActions = prependLog(
                invalidationBase.recentActions,
                "Copilot [${action.intentId}]: ${actualMutations.size} steps, ${ActiveLayoutPolicy.gapsRight(summary.passingParts, summary.totalParts)}"
            ),
            intentLog = appendIntentEntry(invalidationBase.intentLog, logEntry, judged.activeGeometryCaseId)
        )
    }

    /**
     * An executed plan announces only its final real values. When the automatic section
     * cut suppressed a requested explode, the headline says so with lowercase wording and the
     * advisory explains the substitution instead of echoing the requested token.
     */
    private fun copilotPlanPresentation(
        action: SpatialAction.ExecuteCopilotPlan,
        final: SpatialSpecState,
        autoSection: Boolean
    ): Pair<String, String> {
        val tokens = mutableListOf<String>()
        val steps = action.steps
        if (steps.any { it is SpatialAction.SnapToSurface }) {
            tokens += if (final.surfaceDiscoveryState == SurfaceDiscoveryState.TABLE_TOO_FAR) "still floating, come closer to your table" else "Surface Locked"
        }
        if (steps.any { it is SpatialAction.FloatInStage }) tokens += "Float Stage"
        if (steps.any { it is SpatialAction.SetAssemblyScale || it is SpatialAction.ScaleAssemblyBy }) {
            tokens += String.format(Locale.US, "Scale %.2fx", final.assemblyScale)
        }
        if (steps.any { it is SpatialAction.SetDesignVariant || it == SpatialAction.ToggleDesignVariant }) {
            tokens += if (final.designVariant == DesignVariant.REV_B_MITIGATED) "Rev B" else "Rev A"
        }
        val requestedExplode = steps.filterIsInstance<SpatialAction.SetExplodeFactor>().lastOrNull()
        if (requestedExplode != null) {
            val requested = requestedExplode.factor.coerceIn(0f, 1f)
            val actualPct = (final.explodeFactor * 100f).roundToInt()
            val requestedPct = (requested * 100f).roundToInt()
            if (kotlin.math.abs(requested - final.explodeFactor) > 0.005f) {
                tokens += if (final.explodeFactor <= 0.0005f) {
                    "explode request $requestedPct% suppressed to 0%"
                } else {
                    "Explode $actualPct%, all this table allows here"
                }
            } else {
                tokens += "Explode $actualPct%"
            }
        } else if (steps.any { it == SpatialAction.ToggleExplodedView }) {
            tokens += "Explode ${(final.explodeFactor * 100f).roundToInt()}%"
        }
        if (autoSection) {
            tokens += "Section cut ${(final.sectionDepth * 100f).roundToInt()}%"
        } else if (steps.any {
                it is SpatialAction.SetSectionCut || it == SpatialAction.ToggleSectionCut ||
                    it is SpatialAction.SetSectionAxis || it is SpatialAction.SetSectionDepth
            }
        ) {
            if (final.sectionCutEnabled) {
                tokens += "${final.sectionAxis.shortLabel.take(1)}-Cut ${(final.sectionDepth * 100f).roundToInt()}%"
            } else {
                tokens += "Section OFF"
            }
        }
        if (steps.any { it is SpatialAction.SetClearanceZones || it == SpatialAction.ToggleClearanceZones }) {
            tokens += if (final.showClearanceZones) "Envelopes ON" else "Envelopes OFF"
        }
        if (steps.any { it is SpatialAction.SetMeasurementPins || it == SpatialAction.ToggleMeasurementPins }) {
            tokens += if (final.showMeasurementPins) "3D Pins ON" else "3D Pins OFF"
        }
        if (steps.any { it is SpatialAction.SelectPart }) tokens += "${final.selectedPartId.plainName} selected"
        if (steps.any {
                it is SpatialAction.SetTurntableYaw || it is SpatialAction.RotateTurntable ||
                    it is SpatialAction.ManipulateOrbit
            }
        ) {
            tokens += "Yaw ${final.turntableYawDeg.roundToInt()}°"
        }
        if (steps.any { it == SpatialAction.ResetWorkspace }) tokens += "Stage Reset"
        val headline = "Done" + if (tokens.isEmpty()) {
            " · ${steps.size} steps"
        } else {
            " · " + tokens.joinToString(" · ")
        }
        var advisory = action.rationale
        if (autoSection) {
            advisory = final.copilotAdvisory
            if (requestedExplode != null &&
                kotlin.math.abs(requestedExplode.factor.coerceIn(0f, 1f) - final.explodeFactor) > 0.005f
            ) {
                val requestedPct = (requestedExplode.factor.coerceIn(0f, 1f) * 100f).roundToInt()
                advisory = advisory.trimEnd('.') + ". explode request $requestedPct% suppressed to " +
                    "${(final.explodeFactor * 100f).roundToInt()}%."
            }
        }
        return headline to advisory
    }

    private const val SEATED_HEADLINE = "Seated on your table"

    private fun sizeOf(table: DetectedHorizontalSurface): String =
        String.format(Locale.US, "%.2f × %.2f m, %.2f m high", table.widthMeters, table.depthMeters, table.elevationYMeters)

    private fun placeOnTheTable(place: SurfaceOffsetSnapResult): String =
        if (place.snappedToCenter) {
            "The module stands in the middle."
        } else {
            val centimetres = hypot(place.offsetXMeters, place.offsetZMeters) * 100f
            "The module stands ${centimetres.roundToInt()} cm from the middle."
        }

    private fun distanceTo(state: SpatialSpecState, table: DetectedHorizontalSurface): Float =
        table.distanceFromViewerMeters(state.surfaceViewerX, state.surfaceViewerZ)

    /**
     * The real [table] is too far: the module floats, the arrow on the floor leads to the table, and the module seats when one comes near.
     * Put on the reference table instead, it hid the arrow, and walking to the real one did nothing.
     */
    private fun floatUntilNear(state: SpatialSpecState, table: DetectedHorizontalSurface): SpatialSpecState {
        // Without a head position, what is known is what the search measured.
        val distance = if (state.surfaceViewerPoseAvailable) distanceTo(state, table) else state.surfaceRejectedTableDistanceMeters
        val meters = distance?.let { " (${SceneSurfaceCatalog.writtenDistance(it)} m)" }.orEmpty()
        val floating = when {
            state.isSurfaceLocked -> reduceCore(state, SpatialAction.FloatInStage)
            state.detectedSurface.isDetected -> invalidatePendingProposal(state, "table too far")
            else -> state
        }
        return leadingToTheTable(floating.copy(
            detectedSurface = SceneSurfaceCatalog.referenceFallbackTabletop,
            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_TOO_FAR,
            surfaceFarTable = table,
            surfaceRejectedTableDistanceMeters = distance,
            surfaceCandidates = state.surfaceCandidates.filterNot(state::isTooFar),
            selectedSurfaceCandidateId = null,
            hoveredSurfaceCandidateId = null,
            tableFitRefusalMessage = null,
            showOnboarding = false,
            revision = state.revision + 1,
            recentActions = prependLog(floating.recentActions, "Surface: table too far$meters, still floating")
        ))
    }

    /**
     * What the card says while the only real table is too far. No distance: one walks, and the pill and the line on the bar count while the card
     * stays. Without a head position there is no arrow, and no table is too far.
     */
    private fun leadingToTheTable(state: SpatialSpecState): SpatialSpecState = state.copy(
        copilotHeadline = if (state.surfaceViewerPoseAvailable) "Still floating · come closer to your table" else "Still floating · head position unknown",
        copilotAdvisory = if (state.surfaceViewerPoseAvailable) {
            "Follow the arrow on the floor. The module seats by itself when you come near."
        } else {
            "Your table was found. Press Snap Surface to put the module on it."
        }
    )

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
                    copilotHeadline = "${part.shortLabel} selected · " +
                        if (part.worstStatus == ConstraintStatus.WARNING) "gap too small" else "all clear",
                    copilotAdvisory = String.format(
                        Locale.US,
                        "%s: %.1f mm, needs %s. %s",
                        GapNames.of(primary.id, primary.label),
                        primary.measuredMm,
                        SceneVerdictPolicy.requirementText(primary.requiredMm),
                        primary.note
                    ),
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
                    copilotHeadline = openingHeadline(pct),
                    copilotAdvisory = openingAdvisory(pct),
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
                    copilotAdvisory = "${GapNames.of(primary.id, primary.label)}: ${primary.note} Partial 55% separation & 3D pins enabled.",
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
                // Once scene access is revoked, ignore late native updates until permission is granted again.
                if (state.surfacePermissionState == SurfacePermissionState.DENIED) return state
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
                val changed = safeSurface != state.detectedSurface || updatedMode != state.surfacePlacementMode
                val next = state.copy(
                    detectedSurface = safeSurface,
                    surfacePlacementMode = updatedMode,
                    isolatedPartIds = if (changed) emptyList() else state.isolatedPartIds,
                    lastAppliedRoomPlan = if (changed) null else state.lastAppliedRoomPlan
                )
                if (changed) {
                    invalidatePendingProposal(next, "table changed")
                } else {
                    next
                }
            }

            is SpatialAction.SyncSurfaceProbeOutcome -> {
                // A late probe result cannot restore scene access after revocation; only an explicit grant reopens scanning.
                if (state.surfacePermissionState == SurfacePermissionState.DENIED) return state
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
                // Only a table too far was found: the module leaves the one it was on, so that the arrow leads to this one.
                val leaves = state.isSurfaceLocked && action.discoveryState == SurfaceDiscoveryState.TABLE_TOO_FAR && action.farTable != null
                val base = if (leaves) reduceCore(state, SpatialAction.FloatInStage) else state
                val updatedMode = if (base.surfacePlacementMode == SurfacePlacementMode.FLOATING_STAGE) {
                    SurfacePlacementMode.FLOATING_STAGE
                } else {
                    safeSurface.mode
                }
                val permissionState = when {
                    action.capabilities.hasSpatialDataPermission -> SurfacePermissionState.GRANTED
                    state.surfacePermissionState == SurfacePermissionState.DENIED -> SurfacePermissionState.DENIED
                    else -> SurfacePermissionState.NOT_REQUESTED
                }
                val found = base.copy(
                    detectedSurface = safeSurface,
                    surfacePlacementMode = updatedMode,
                    surfacePermissionState = permissionState,
                    isolatedPartIds = emptyList(),
                    surfaceCapabilities = action.capabilities,
                    surfaceFallbackReason = action.fallbackReason,
                    surfaceDiscoveryState = if (safeSurface.isDetected) {
                        SurfaceDiscoveryState.TABLE_READY
                    } else {
                        action.discoveryState
                    },
                    surfaceCandidates = action.tableCandidates,
                    surfaceFarTable = action.farTable,
                    lastAppliedRoomPlan = null,
                    tableFitRefusalMessage = null,
                    selectedSurfaceCandidateId = if (safeSurface.isDetected) safeSurface.surfaceId else null,
                    hoveredSurfaceCandidateId = null,
                    surfaceRejectedTableDistanceMeters = action.rejectedTableDistanceMeters
                )
                // At the second launch nothing asks for the seat after it: the first card stayed open over the arrow.
                val next = if (found.surfaceDiscoveryState == SurfaceDiscoveryState.TABLE_TOO_FAR && found.surfaceFarTable != null) {
                    leadingToTheTable(found).copy(showOnboarding = false)
                } else {
                    found
                }
                val pending = base.pendingProposal
                val pendingTableChanged = pending != null && (
                    safeSurface != state.detectedSurface ||
                        updatedMode != state.surfacePlacementMode ||
                        permissionState != SurfacePermissionState.GRANTED ||
                        !safeSurface.isDetected ||
                        updatedMode != SurfacePlacementMode.DEVICE_SPATIAL_SURFACE ||
                        pending.roomPlan?.tableId?.let { it != safeSurface.surfaceId } == true
                    )
                if (pendingTableChanged) {
                    invalidatePendingProposal(next, "probe outcome changed the table or permission")
                } else {
                    next
                }
            }

            is SpatialAction.SelectSurfaceCandidate -> {
                val candidate = state.surfaceCandidates.firstOrNull { it.surfaceId == action.surfaceId }
                    ?: return state
                if (state.isTooFar(candidate)) return floatUntilNear(state, candidate)
                val placementState = if (state.isolatedPartIds.isNotEmpty()) {
                    state.copy(isolatedPartIds = emptyList(), lastAppliedRoomPlan = null)
                } else {
                    state
                }
                val placement = SeatedPlacementPlanner.placementFor(placementState, candidate)
                val next = state.copy(
                    detectedSurface = candidate,
                    surfaceFarTable = null,
                    surfaceRejectedTableDistanceMeters = null,
                    tableFitRefusalMessage = null,
                    surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
                    isolatedPartIds = emptyList(),
                    lastAppliedRoomPlan = null,
                    selectedSurfaceCandidateId = candidate.surfaceId,
                    surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
                    surfaceFallbackReason = null,
                    surfaceOffsetXMeters = placement.offsetXMeters,
                    surfaceOffsetZMeters = placement.offsetZMeters,
                    surfaceSnappedToCenter = placement.snappedToCenter,
                    surfaceAutoPlaced = !placement.snappedToCenter,
                    turntablePitchDeg = SceneSurfaceCatalog.SURFACE_LOCKED_PITCH_DEG,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Seated on the table you picked",
                    copilotAdvisory = "It measures ${sizeOf(candidate)}.",
                    recentActions = prependLog(
                        state.recentActions,
                        "Surface candidate selected: ${candidate.surfaceId}"
                    )
                )
                val placed = validateSeatedPlacement(next)
                if (candidate.surfaceId != state.detectedSurface.surfaceId ||
                    candidate != state.detectedSurface ||
                    state.surfacePlacementMode != SurfacePlacementMode.DEVICE_SPATIAL_SURFACE ||
                    state.isolatedPartIds.isNotEmpty()
                ) {
                    invalidatePendingProposal(placed, "table candidate changed")
                } else {
                    placed
                }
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

            SpatialAction.ToggleAdvancedDrawer -> {
                state.copy(advancedDrawerOpen = !state.advancedDrawerOpen)
            }

            is SpatialAction.SetEngineerTools -> {
                if (state.engineerTools == action.on) return state
                state.copy(
                    engineerTools = action.on,
                    revision = state.revision + 1,
                    recentActions = prependLog(state.recentActions, "Engineer's tools: ${if (action.on) "shown" else "put away"}")
                )
            }

            is SpatialAction.UpdateViewerPose -> {
                var next = state.copy(
                    surfaceViewerX = action.xMeters,
                    surfaceViewerZ = action.zMeters,
                    surfaceViewerPoseAvailable = action.poseAvailable,
                    surfaceViewerHeadingDeg = action.headingDegrees ?: state.surfaceViewerHeadingDeg
                )
                val far = state.surfaceFarTable
                if (far != null && action.poseAvailable != state.surfaceViewerPoseAvailable && "still floating" in state.copilotHeadline.lowercase()) {
                    next = leadingToTheTable(next)
                }
                if (action.poseAvailable && far != null &&
                    state.surfaceDiscoveryState == SurfaceDiscoveryState.TABLE_TOO_FAR &&
                    !state.isSurfaceLocked
                ) {
                    val distance = far.distanceFromViewerMeters(action.xMeters, action.zMeters)
                    if (distance <= SceneSurfaceCatalog.MAX_TABLE_DISTANCE_M - 0.10f) {
                        val seated = far.copy(mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE)
                        val placement = SeatedPlacementPlanner.placementFor(
                            state = next.copy(isolatedPartIds = emptyList()),
                            surface = seated,
                            viewerX = action.xMeters,
                            viewerZ = action.zMeters,
                            poseAvailable = action.poseAvailable
                        )
                        next = validateSeatedPlacement(invalidatePendingProposal(next.copy(
                            detectedSurface = seated,
                            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
                            selectedSurfaceCandidateId = seated.surfaceId,
                            surfaceCandidates = listOf(seated),
                            isolatedPartIds = emptyList(),
                            lastAppliedRoomPlan = null,
                            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
                            surfaceFallbackReason = null,
                            surfaceRejectedTableDistanceMeters = null,
                            surfaceFarTable = null,
                            surfaceOffsetXMeters = placement.offsetXMeters,
                            surfaceOffsetZMeters = placement.offsetZMeters,
                            surfaceSnappedToCenter = placement.snappedToCenter,
                            surfaceAutoPlaced = !placement.snappedToCenter,
                            turntablePitchDeg = SceneSurfaceCatalog.SURFACE_LOCKED_PITCH_DEG,
                            showOnboarding = false,
                            revision = state.revision + 1,
                            copilotHeadline = SEATED_HEADLINE,
                            copilotAdvisory = "You came near enough. Your table measures ${sizeOf(seated)}.",
                            recentActions = prependLog(
                                state.recentActions,
                                "Guide: seated on native TABLE at " +
                                    String.format(Locale.US, "%.2f m", distance)
                            )
                        ), "table changed"))
                    }
                }
                next
            }

            is SpatialAction.SetSurfaceProbeConfig -> {
                val next = state.copy(
                    surfaceProbeConfig = action.config,
                    surfaceScanNonce = if (action.rescan) state.surfaceScanNonce + 1 else state.surfaceScanNonce
                )
                if (action.rescan) invalidatePendingProposal(next, "rescan requested") else next
            }

            SpatialAction.RequestSurfaceScan -> {
                invalidatePendingProposal(
                    state.copy(surfaceScanNonce = state.surfaceScanNonce + 1),
                    "rescan requested"
                )
            }

            SpatialAction.SurfaceLost -> {
                if (!state.isSurfaceLocked || !state.detectedSurface.isDetected) {
                    state
                } else {
                    val lostId = state.detectedSurface.surfaceId
                    invalidatePendingProposal(state.copy(
                        detectedSurface = SceneSurfaceCatalog.referenceFallbackTabletop,
                        surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
                        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_LOST,
                        surfaceCandidates = emptyList(),
                        selectedSurfaceCandidateId = null,
                        hoveredSurfaceCandidateId = null,
                        surfaceFarTable = null,
                        surfaceRejectedTableDistanceMeters = null,
                        surfaceOffsetXMeters = 0.0f,
                        surfaceOffsetZMeters = 0.0f,
                        surfaceSnappedToCenter = true,
                        isolatedPartIds = emptyList(),
                        lastAppliedRoomPlan = null,
                        tableFitRefusalMessage = null,
                        turntablePitchDeg = SpatialSpecState.DEFAULT_TURNTABLE_PITCH_DEG,
                        showOnboarding = false,
                        revision = state.revision + 1,
                        copilotHeadline = "Table lost · press Rescan",
                        copilotAdvisory = "The headset no longer sees your table, so the module floats again.",
                        recentActions = prependLog(
                            state.recentActions,
                            "Surface lost: $lostId no longer tracked"
                        )
                    ), "table lost")
                }
            }

            SpatialAction.SurfacePermissionLost -> {
                val hadNative = state.isSurfaceLocked || state.detectedSurface.isDetected
                val lostId = state.detectedSurface.surfaceId
                invalidatePendingProposal(state.copy(
                    detectedSurface = SceneSurfaceCatalog.referenceFallbackTabletop,
                    surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
                    surfaceDiscoveryState = SurfaceDiscoveryState.PERMISSION_REQUIRED,
                    surfacePermissionState = SurfacePermissionState.DENIED,
                    surfaceCapabilities = state.surfaceCapabilities?.copy(hasSpatialDataPermission = false),
                    surfaceFallbackReason = "PERMISSION_REVOKED",
                    // Advance the scan nonce so any in-flight search effect is cancelled immediately on revocation.
                    surfaceScanNonce = state.surfaceScanNonce + 1,
                    surfaceCandidates = emptyList(),
                    selectedSurfaceCandidateId = null,
                    hoveredSurfaceCandidateId = null,
                    surfaceFarTable = null,
                    surfaceRejectedTableDistanceMeters = null,
                    surfaceOffsetXMeters = 0.0f,
                    surfaceOffsetZMeters = 0.0f,
                    surfaceSnappedToCenter = true,
                    isolatedPartIds = emptyList(),
                    lastAppliedRoomPlan = null,
                    tableFitRefusalMessage = null,
                    turntablePitchDeg = SpatialSpecState.DEFAULT_TURNTABLE_PITCH_DEG,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Scene Permission Required",
                    copilotAdvisory = if (hadNative) {
                        "The app is no longer allowed to see your room. Allow it again to find your table."
                    } else {
                        "The app is not allowed to see your room yet. Allow it to find your table."
                    },
                    recentActions = prependLog(
                        state.recentActions,
                        "Scene permission required (revoked or missing)"
                    )
                ), "permission lost")
            }

            is SpatialAction.UpdateSurfacePermissionState -> {
                val next = state.copy(
                    surfacePermissionState = action.state,
                    surfaceScanNonce = if (action.state == SurfacePermissionState.GRANTED) {
                        state.surfaceScanNonce + 1
                    } else {
                        state.surfaceScanNonce
                    }
                )
                if (action.state != SurfacePermissionState.GRANTED ||
                    next.surfaceScanNonce != state.surfaceScanNonce
                ) {
                    invalidatePendingProposal(next, "permission or rescan changed")
                } else {
                    next
                }
            }

            is SpatialAction.SnapToSurface -> {
                val ofTheArrow = state.surfaceFarTable?.takeIf { state.surfaceDiscoveryState == SurfaceDiscoveryState.TABLE_TOO_FAR }
                // The table chosen before, the one the arrow leads to included, or the nearest one when that one is out of reach.
                val chosenId = ofTheArrow?.surfaceId ?: state.selectedSurfaceCandidateId
                val known = (state.surfaceCandidates + listOfNotNull(ofTheArrow)).minWithOrNull(
                    compareBy({ state.isTooFar(it) }, { it.surfaceId != chosenId }, { distanceTo(state, it) })
                )
                // If a finished search hands over a table the user walked away from, prefer a known candidate that is reachable now.
                val reachableKnown = known?.takeIf { it.isDetected && !state.isTooFar(it) }
                val requested = if (
                    action.surface != null &&
                    action.surface.isDetected &&
                    state.isTooFar(action.surface) &&
                    reachableKnown != null
                ) {
                    reachableKnown
                } else {
                    action.surface ?: known ?: state.detectedSurface
                }
                // The reference table does not stand in for a real one that is only too far.
                val farBefore = ofTheArrow?.takeIf { requested == it || !requested.isDetected }
                val targetSurface = farBefore?.copy(mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE) ?: requested
                // A search hands over what it found: it saw the head, and has just measured the distance.
                val justMeasured = farBefore != null && action.surface != null && !state.surfaceViewerPoseAvailable
                if (justMeasured || (requested.isDetected || farBefore != null) && state.isTooFar(targetSurface)) {
                    return floatUntilNear(state, targetSurface)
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
                val placementState = if (state.isolatedPartIds.isNotEmpty()) {
                    state.copy(isolatedPartIds = emptyList(), lastAppliedRoomPlan = null)
                } else {
                    state
                }
                val placement = SeatedPlacementPlanner.placementFor(placementState, effectiveSurface)
                val next = state.copy(
                    detectedSurface = effectiveSurface,
                    surfacePlacementMode = mode,
                    isolatedPartIds = emptyList(),
                    lastAppliedRoomPlan = null,
                    selectedSurfaceCandidateId = if (effectiveSurface.isDetected) effectiveSurface.surfaceId else null,
                    surfaceCandidates = if (farBefore != null) listOf(effectiveSurface) else state.surfaceCandidates,
                    surfaceFarTable = null,
                    surfaceRejectedTableDistanceMeters = if (effectiveSurface.isDetected) null else state.surfaceRejectedTableDistanceMeters,
                    surfaceFallbackReason = if (effectiveSurface.isDetected) null else state.surfaceFallbackReason,
                    surfaceDiscoveryState = if (effectiveSurface.isDetected) {
                        SurfaceDiscoveryState.TABLE_READY
                    } else {
                        state.surfaceDiscoveryState
                    },
                    turntablePitchDeg = SceneSurfaceCatalog.SURFACE_LOCKED_PITCH_DEG,
                    surfaceOffsetXMeters = placement.offsetXMeters,
                    surfaceOffsetZMeters = placement.offsetZMeters,
                    surfaceSnappedToCenter = placement.snappedToCenter,
                    surfaceAutoPlaced = !placement.snappedToCenter,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = if (effectiveSurface.isDetected) SEATED_HEADLINE else "No table found · on a reference tabletop",
                    copilotAdvisory = if (effectiveSurface.isDetected) {
                        "Your table measures ${sizeOf(effectiveSurface)}."
                    } else {
                        "The headset gave no table. This one is not real: it measures ${sizeOf(effectiveSurface)}."
                    },
                    recentActions = prependLog(
                        state.recentActions,
                        "Surface: Locked (${mode.shortLabel})"
                    )
                )
                val placed = validateSeatedPlacement(next)
                if (effectiveSurface != state.detectedSurface ||
                    mode != state.surfacePlacementMode ||
                    state.isolatedPartIds.isNotEmpty()
                ) {
                    invalidatePendingProposal(placed, "table changed by snap")
                } else {
                    placed
                }
            }

            SpatialAction.FloatInStage -> {
                invalidatePendingProposal(state.copy(
                    surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
                    turntablePitchDeg = SpatialSpecState.DEFAULT_TURNTABLE_PITCH_DEG,
                    surfaceOffsetXMeters = 0.0f,
                    surfaceOffsetZMeters = 0.0f,
                    surfaceSnappedToCenter = true,
                    isolatedPartIds = emptyList(),
                    lastAppliedRoomPlan = null,
                    spatialDragMode = SpatialDragMode.ORBIT_3D,
                    isAudioMuted = state.isAudioMuted,
                    isAmbientAudioEnabled = state.isAmbientAudioEnabled,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Floating in front of you",
                    copilotAdvisory = "Press Snap Surface to put the module back on your table.",
                    recentActions = prependLog(state.recentActions, "Surface: Detached -> Floating Stage")
                ), "floating stage")
            }

            SpatialAction.ToggleSurfacePlacement -> {
                if (state.isSurfaceLocked) {
                    reduceCore(state, SpatialAction.FloatInStage)
                } else {
                    reduceCore(state, SpatialAction.SnapToSurface())
                }
            }

            is SpatialAction.TranslateOnSurface -> {
                if (state.surfacePlacementMode == SurfacePlacementMode.FLOATING_STAGE ||
                    (state.surfacePlacementMode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE &&
                        !state.detectedSurface.isDetected)
                ) {
                    val message = "SLIDE REFUSED · not seated on the native TABLE — snap to surface first."
                    return state.copy(
                        copilotHeadline = "Table Slide Refused",
                        copilotAdvisory = message,
                        tableFitRefusalMessage = message,
                        recentActions = prependLog(
                            state.recentActions,
                            "Table slide refused: not seated on the native TABLE"
                        )
                    )
                }
                val targetMode = state.surfacePlacementMode
                val asked = pullOf(state, action).asked
                val bounds = nativeSlideBounds(state)
                val snapped = if (bounds != null) {
                    TableFitPlanner.clampSurfaceOffsetToBounds(asked.x, asked.z, bounds)
                } else {
                    SceneSurfaceCatalog.clampAndSnapSurfaceOffset(asked.x, asked.z)
                }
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
                    surfaceAutoPlaced = false,
                    lastInputModality = action.modality,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Moved on the table",
                    copilotAdvisory = placeOnTheTable(snapped),
                    recentActions = prependLog(state.recentActions, "Tabletop Slide: $snapLabel")
                )
            }

            is SpatialAction.SetSurfaceOffset -> {
                if (state.surfacePlacementMode == SurfacePlacementMode.FLOATING_STAGE ||
                    (state.surfacePlacementMode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE &&
                        !state.detectedSurface.isDetected)
                ) {
                    val message = "SLIDE REFUSED · not seated on the native TABLE — snap to surface first."
                    return state.copy(
                        copilotHeadline = "Table Slide Refused",
                        copilotAdvisory = message,
                        tableFitRefusalMessage = message,
                        recentActions = prependLog(
                            state.recentActions,
                            "Table slide refused: not seated on the native TABLE"
                        )
                    )
                }
                val targetMode = state.surfacePlacementMode
                val bounds = nativeSlideBounds(state)
                val snapped = if (bounds != null) {
                    TableFitPlanner.clampSurfaceOffsetToBounds(
                        action.offsetXMeters,
                        action.offsetZMeters,
                        bounds
                    )
                } else {
                    SceneSurfaceCatalog.clampAndSnapSurfaceOffset(
                        action.offsetXMeters,
                        action.offsetZMeters
                    )
                }
                state.copy(
                    surfacePlacementMode = targetMode,
                    surfaceOffsetXMeters = snapped.offsetXMeters,
                    surfaceOffsetZMeters = snapped.offsetZMeters,
                    surfaceSnappedToCenter = snapped.snappedToCenter,
                    surfaceAutoPlaced = false,
                    showOnboarding = false,
                    revision = state.revision + 1,
                    copilotHeadline = "Moved on the table",
                    copilotAdvisory = placeOnTheTable(snapped),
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
                    copilotHeadline = if (action.mode == SpatialDragMode.SURFACE_SLIDE) {
                        "A drag now slides the module on the table"
                    } else {
                        "A drag now turns the module"
                    },
                    recentActions = prependLog(state.recentActions, "Drag Mode: ${action.mode.shortLabel}")
                )
            }

            is SpatialAction.SetIsolation -> {
                val knownIds = state.activeParts.map { it.id }.toSet()
                val valid = action.partIds.distinct().filter { it in knownIds }
                if (valid.isEmpty()) {
                    state.copy(
                        isolatedPartIds = emptyList(),
                        surfaceOffsetXMeters = 0.0f,
                        surfaceOffsetZMeters = 0.0f,
                        surfaceSnappedToCenter = true,
                        showOnboarding = false,
                        revision = state.revision + 1,
                        copilotHeadline = "Full Assembly Restored",
                        copilotAdvisory = "All five modules are shown again on the seated TABLE.",
                        recentActions = prependLog(state.recentActions, "Isolation cleared")
                    )
                } else {
                    val selected = if (state.selectedPartId in valid) state.selectedPartId else valid.first()
                    val alone = state.copy(isolatedPartIds = valid)
                    alone.copy(
                        lastAppliedIsolationForced = if (valid.toSet() == state.isolatedPartIds.toSet()) {
                            state.lastAppliedIsolationForced
                        } else {
                            null
                        },
                        selectedPartId = selected,
                        surfaceOffsetXMeters = 0.0f,
                        surfaceOffsetZMeters = 0.0f,
                        surfaceSnappedToCenter = true,
                        showOnboarding = false,
                        revision = state.revision + 1,
                        copilotHeadline = "Shown alone · ${valid.joinToString(" + ") { it.plainName }}",
                        copilotAdvisory = "Showing only ${SceneVerdictPolicy.shownParts(alone)}, recentred on the TABLE at " +
                            if (kotlin.math.abs(state.assemblyScale - 1f) < 0.005f) {
                                "true size."
                            } else {
                                String.format(Locale.US, "%.2fx.", state.assemblyScale)
                            },
                        recentActions = prependLog(
                            state.recentActions,
                            "Isolation: ${valid.joinToString("+") { it.name }}"
                        )
                    )
                }
            }

            is SpatialAction.ManuallyMoveAvionics -> {
                val asked = pullOf(state, action).asked
                val nextX = asked.x.coerceIn(-0.090f, 0.090f)
                val nextY = asked.y.coerceIn(-0.070f, 0.100f)
                val moved = state.copy(
                    manualAvionicsOffsetXMeters = nextX,
                    manualAvionicsOffsetYMeters = nextY,
                    boxWasPulled = true,
                    lastInputModality = action.modality,
                    showOnboarding = false,
                    revision = state.revision + 1
                )
                val live = moved.liveClearances
                moved.copy(
                    copilotHeadline = String.format(
                        Locale.US,
                        "Bay moved by hand · ${GapNames.CABLE} %.1f mm · ${GapNames.LIDAR} %.1f mm",
                        live.avnCore.measuredGapMm,
                        live.optAvn.measuredGapMm
                    ),
                    copilotAdvisory = String.format(
                        Locale.US,
                        "${GapNames.title(GapNames.CABLE)} %.1f mm (margin %+.1f mm vs %.0f mm) · " +
                            "${GapNames.LIDAR} %.1f mm (margin %+.1f mm vs %.0f mm) · offset (%+.1f, %+.1f) mm via %s.",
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
                            "Bay moved by hand to (%+.1f, %+.1f) mm · ${GapNames.CABLE} %.1f mm / ${GapNames.LIDAR} %.1f mm",
                            nextX * 1000f,
                            nextY * 1000f,
                            live.avnCore.measuredGapMm,
                            live.optAvn.measuredGapMm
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
                val brief = EngineeringSignOffExporter().generateBrief(state)
                applyCompletedSignOff(state, brief)
            }

            is SpatialAction.CompleteSignOffExport -> {
                applyCompletedSignOff(state, action.brief)
            }

            is SpatialAction.FailSignOffExport -> {
                state.copy(
                    revision = state.revision + 1,
                    copilotHeadline = "Engineering Sign-Off Export Failed",
                    copilotAdvisory = action.message,
                    recentActions = prependLog(
                        state.recentActions,
                        "Sign-Off Export Failed: ${action.message}"
                    )
                )
            }

            SpatialAction.DismissSignOffCard -> {
                state.copy(
                    showSignOffCard = false,
                    revision = state.revision + 1,
                    recentActions = prependLog(state.recentActions, "Sign-Off card dismissed")
                )
            }

            is SpatialAction.ExecuteCopilotPlan -> executeCopilotPlan(state, action)

            is SpatialAction.ProposeCopilotPlan -> {
                val proposal = action.proposal
                state.copy(
                    pendingProposal = proposal,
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
                if (proposal.ai != null && state.designVariant != DesignVariant.REV_A_BASELINE) {
                    return refuseCopilotConfirmation(
                        state,
                        proposal,
                        "Switch to Rev A to apply a Gemini proposal. Its proposals start from the original layout."
                    )
                }
                val caseSpec = proposal.caseSpec ?: return state
                val plan = proposal.roomPlan
                val storedContext = proposal.context
                if (storedContext != null && storedContext != ProposalContext.from(state)) {
                    return refuseCopilotConfirmation(
                        state,
                        proposal,
                        "COMPUTED PLAN INVALIDATED · the proposal context changed since it was computed — rerun the diagnosis."
                    )
                }
                confirmationSurfaceMismatch(state, plan)?.let { reason ->
                    return refuseCopilotConfirmation(state, proposal, reason)
                }
                val nativeTable = state.isSurfaceLocked && state.detectedSurface.isDetected
                if (plan == null || !plan.available) {
                    if (nativeTable) {
                        return refuseCopilotConfirmation(
                            state,
                            proposal,
                            "COMPUTED PLAN INVALIDATED · this proposal was computed without a current table — rerun the diagnosis."
                        )
                    }
                }
                if (plan != null && plan.available && !nativeTable) {
                    return refuseCopilotConfirmation(
                        state,
                        proposal,
                        "COMPUTED PLAN INVALIDATED · the native table changed since the proposal — rerun the diagnosis."
                    )
                }
                if (plan != null && plan.refused) {
                    return refuseCopilotConfirmation(
                        state,
                        proposal,
                        "COMPUTED PLAN REFUSED · the proposal was refused against this table — rerun the diagnosis.",
                        byTheTable = true
                    )
                }

                var scale = state.assemblyScale
                var explode = state.explodeFactor
                var yaw = state.turntableYawDeg
                var pitch = state.turntablePitchDeg
                var isolated = state.isolatedPartIds
                var offsetX = state.surfaceOffsetXMeters
                var offsetZ = state.surfaceOffsetZMeters
                var offsetTouched = false
                var sectionEnabled = state.sectionCutEnabled
                var sectionAxis = state.sectionAxis
                var sectionDepth = state.sectionDepth
                var selectedPartId = state.selectedPartId
                var hoveredPartId = state.hoveredPartId
                var clearanceZones = state.showClearanceZones
                var measurementPins = state.showMeasurementPins
                var manualOffsetX = 0f
                var manualOffsetY = 0f
                var designVariant = state.designVariant
                var failure: String? = null

                for (step in proposal.actions) {
                    when (step) {
                        is SpatialAction.SetAssemblyScale -> {
                            scale = if (plan?.available == true) {
                                SceneSurfaceCatalog.clampScale(plan.plannedScale)
                            } else {
                                SceneSurfaceCatalog.clampScale(step.scale)
                            }
                        }
                        is SpatialAction.ScaleAssemblyBy -> {
                            val factor = if (step.multiplier.isFinite() && step.multiplier > 0f) step.multiplier else 1f
                            scale = SceneSurfaceCatalog.clampScale(scale * factor)
                        }
                        is SpatialAction.SetExplodeFactor -> {
                            explode = if (plan?.available == true) {
                                plan.plannedExplodeFraction.coerceIn(0f, 1f)
                            } else {
                                step.factor.coerceIn(0f, 1f)
                            }
                        }
                        SpatialAction.ToggleExplodedView -> explode = if (explode >= 0.5f) 0f else 1f
                        is SpatialAction.ManuallyMoveAvionics -> {
                            manualOffsetX = (manualOffsetX + step.deltaXMeters).coerceIn(-0.090f, 0.090f)
                            manualOffsetY = (manualOffsetY + step.deltaYMeters).coerceIn(-0.070f, 0.100f)
                        }
                        is SpatialAction.SetIsolation -> {
                            val known = state.activeParts.map { it.id }.toSet()
                            isolated = step.partIds.distinct().filter { it in known }
                            if (isolated.isNotEmpty()) {
                                offsetX = 0f
                                offsetZ = 0f
                                offsetTouched = true
                            }
                        }
                        is SpatialAction.TranslateOnSurface -> {
                            offsetX += step.deltaXMeters
                            offsetZ += step.deltaZMeters
                            offsetTouched = true
                        }
                        is SpatialAction.SetSurfaceOffset -> {
                            offsetX = step.offsetXMeters
                            offsetZ = step.offsetZMeters
                            offsetTouched = true
                        }
                        is SpatialAction.RotateTurntable -> yaw = normalizeDegrees(yaw + step.deltaYawDeg)
                        is SpatialAction.SetTurntableYaw -> yaw = normalizeDegrees(step.yawDeg)
                        is SpatialAction.ManipulateOrbit -> {
                            yaw = normalizeDegrees(yaw + step.deltaYawDeg)
                            pitch = SceneSurfaceCatalog.clampPitch(pitch + step.deltaPitchDeg)
                        }
                        is SpatialAction.SetTurntablePitch -> pitch = SceneSurfaceCatalog.clampPitch(step.pitchDeg)
                        SpatialAction.ToggleSectionCut -> sectionEnabled = !sectionEnabled
                        is SpatialAction.SetSectionCut -> {
                            sectionEnabled = step.enabled
                            step.axis?.let { sectionAxis = it }
                            step.depth?.let { sectionDepth = it.coerceIn(0f, 1f) }
                        }
                        is SpatialAction.SetSectionAxis -> {
                            sectionAxis = step.axis
                            sectionEnabled = true
                        }
                        is SpatialAction.SetSectionDepth -> {
                            sectionDepth = step.depth.coerceIn(0f, 1f)
                            sectionEnabled = true
                        }
                        is SpatialAction.SelectPart -> selectedPartId = step.partId
                        is SpatialAction.UpdateHoverFocus -> hoveredPartId = step.partId
                        SpatialAction.ToggleClearanceZones -> clearanceZones = !clearanceZones
                        is SpatialAction.SetClearanceZones -> clearanceZones = step.visible
                        SpatialAction.ToggleMeasurementPins -> measurementPins = !measurementPins
                        is SpatialAction.SetMeasurementPins -> measurementPins = step.visible
                        SpatialAction.ToggleDesignVariant -> designVariant = if (designVariant == DesignVariant.REV_A_BASELINE) {
                            DesignVariant.REV_B_MITIGATED
                        } else {
                            DesignVariant.REV_A_BASELINE
                        }
                        is SpatialAction.SetDesignVariant -> designVariant = step.variant
                        is SpatialAction.SetGeometryCaseOverrides,
                        is SpatialAction.SyncMeshLoadStatus,
                        is SpatialAction.UpdateSurfaceCandidateHover,
                        SpatialAction.ToggleInspectorDetails,
                        SpatialAction.ToggleAdvancedDrawer,
                        is SpatialAction.SetEngineerTools,
                        SpatialAction.DismissOnboarding,
                        SpatialAction.ShowOnboarding,
                        SpatialAction.DismissSignOffCard,
                        SpatialAction.ToggleAudioMute,
                        is SpatialAction.SetAudioMuted,
                        SpatialAction.ToggleAmbientAudio,
                        is SpatialAction.SetAmbientAudio,
                        is SpatialAction.TriggerAudioTestCue -> Unit
                        is SpatialAction.ExecuteCopilotPlan,
                        is SpatialAction.ProposeCopilotPlan,
                        SpatialAction.ConfirmCopilotProposal,
                        SpatialAction.DismissCopilotProposal,
                        is SpatialAction.ReportUnrecognizedPrompt,
                        SpatialAction.FocusTightestClearance,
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
                        SpatialAction.ToggleSurfacePlacement,
                        is SpatialAction.SetSpatialDragMode,
                        SpatialAction.RequestSignOffExport,
                        is SpatialAction.CompleteSignOffExport,
                        is SpatialAction.FailSignOffExport,
                        SpatialAction.ResetWorkspace -> {
                            failure = "COMPUTED PLAN REFUSED · action ${step.toDslString()} cannot be part of a confirmed plan — rerun the diagnosis."
                        }
                    }
                    if (failure != null) break
                }
                if (failure != null) {
                    return refuseCopilotConfirmation(state, proposal, failure!!)
                }
                if (plan?.available == true) {
                    scale = SceneSurfaceCatalog.clampScale(plan.plannedScale)
                    explode = plan.plannedExplodeFraction.coerceIn(0f, 1f)
                    isolated = if (plan.viewMode == RoomPlanViewMode.ISOLATE) plan.isolatedPartIds else emptyList()
                    if (plan.viewMode == RoomPlanViewMode.ISOLATE) {
                        offsetX = 0f
                        offsetZ = 0f
                        offsetTouched = true
                    }
                    if (plan.viewMode == RoomPlanViewMode.SECTION) {
                        sectionEnabled = true
                        plan.sectionAxis?.let { sectionAxis = it }
                        plan.sectionDepth?.let { sectionDepth = it.coerceIn(0f, 1f) }
                    }
                }
                // The plan on the table was only measured: it keeps its name, its case and the move made by hand.
                val samePlan = proposal.caseId == GeometryDiagnosisEngineConstants.LAYOUT_CASE_ID
                val planned = state.copy(
                    designVariant = designVariant,
                    activeGeometryCaseId = if (samePlan) state.activeGeometryCaseId else proposal.caseId,
                    activeGeometryCase = if (samePlan) state.activeGeometryCase else caseSpec,
                    caseOverrides = if (samePlan) state.caseOverrides else proposal.overrides,
                    manualAvionicsOffsetXMeters = if (samePlan) state.manualAvionicsOffsetXMeters else manualOffsetX,
                    manualAvionicsOffsetYMeters = if (samePlan) state.manualAvionicsOffsetYMeters else manualOffsetY,
                    assemblyScale = scale,
                    explodeFactor = explode,
                    turntableYawDeg = yaw,
                    turntablePitchDeg = pitch,
                    isolatedPartIds = isolated,
                    surfaceOffsetXMeters = offsetX,
                    surfaceOffsetZMeters = offsetZ,
                    surfaceSnappedToCenter = if (isolated.isNotEmpty()) true else if (offsetTouched) {
                        kotlin.math.abs(offsetX) < 0.0005f && kotlin.math.abs(offsetZ) < 0.0005f
                    } else {
                        state.surfaceSnappedToCenter
                    },
                    surfaceAutoPlaced = if (isolated.isNotEmpty()) false else if (offsetTouched) {
                        !(kotlin.math.abs(offsetX) < 0.0005f && kotlin.math.abs(offsetZ) < 0.0005f)
                    } else {
                        state.surfaceAutoPlaced
                    },
                    sectionCutEnabled = sectionEnabled,
                    sectionAxis = sectionAxis,
                    sectionDepth = sectionDepth,
                    selectedPartId = selectedPartId,
                    hoveredPartId = hoveredPartId,
                    showClearanceZones = clearanceZones,
                    showMeasurementPins = measurementPins,
                    showOnboarding = false,
                    showSignOffCard = false,
                    pendingProposal = null,
                    lastAppliedRoomPlan = null,
                    lastComputedDiagnosis = proposal.diagnosis,
                    lastExecutionMode = CopilotExecutionMode.OFFLINE_COMPUTED,
                    tableFitRefusalMessage = null,
                    revision = state.revision + 1
                )
                // A cut that would hide the whole plan goes off, and the card has said so above `Apply`.
                val candidate = if (planned.renderedVisiblePartIds.isEmpty()) planned.copy(sectionCutEnabled = false) else planned
                if (plan?.viewMode == RoomPlanViewMode.ISOLATE &&
                    (candidate.isolatedPartIds.isEmpty() ||
                        candidate.isolatedPartIds.toSet() != plan.isolatedPartIds.toSet())
                ) {
                    return refuseCopilotConfirmation(
                        state,
                        proposal,
                        "COMPUTED PLAN REFUSED · the isolated view could not be applied — rerun the diagnosis."
                    )
                }
                if (plan?.available == true || nativeTable) {
                    if (!nativeTable || !TableFitPlanner.fitsAt(candidate)) {
                        return refuseCopilotConfirmation(
                            state,
                            proposal,
                            "COMPUTED PLAN REFUSED · the final state no longer fits the measured table — rerun the diagnosis.",
                            byTheTable = true
                        )
                    }
                    if (plan?.available == true && plan.viewMode == RoomPlanViewMode.ISOLATE &&
                        candidate.isolatedPartIds.toSet() != plan.isolatedPartIds.toSet()
                    ) {
                        return refuseCopilotConfirmation(
                            state,
                            proposal,
                            "COMPUTED PLAN REFUSED · the isolated view could not be applied — rerun the diagnosis."
                        )
                    }
                }
                val actualMutations = appliedMutationsFor(state, candidate, SpatialAction.ConfirmCopilotProposal)
                val nextSeq = (state.intentLog.firstOrNull()?.sequence ?: 0) + 1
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
                    scenarioId = null,
                    providerId = proposal.providerId,
                    executionMode = aiLogSource(proposal.ai).executionMode,
                    userPrompt = proposal.userPrompt,
                    dslStatements = actualMutations,
                    resultingVariant = candidate.designVariant,
                    resultingAdvisories = proposal.findings.count { it.status == ConstraintStatus.WARNING },
                    source = aiLogSource(proposal.ai).source,
                    caseId = proposal.caseId,
                    inputHash = proposal.inputHash,
                    findingsSummary = findingsSummary,
                    decision = "APPLIED",
                    ai = proposal.ai
                )
                candidate.copy(
                    dslCommandLog = state.dslCommandLog,
                    lastAppliedRoomPlan = proposal.roomPlan,
                    lastAppliedIsolationForced = if (candidate.isolatedPartIds.isNotEmpty()) {
                        proposal.roomPlan?.isolationForcedByRoom
                    } else {
                        null
                    },
                    copilotHeadline = proposal.headline,
                    copilotAdvisory = proposal.rationale,
                    recentActions = prependLog(
                        state.recentActions,
                        "Computed plan applied [${proposal.caseId}]: ${actualMutations.size} ops -> " +
                            "${proposal.findings.count { it.status == ConstraintStatus.WARNING }} adv"
                    ),
                    intentLog = appendIntentEntry(state.intentLog, logEntry, candidate.activeGeometryCaseId)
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
                    scenarioId = null,
                    providerId = proposal.providerId,
                    executionMode = aiLogSource(proposal.ai).executionMode,
                    userPrompt = proposal.userPrompt,
                    dslStatements = emptyList(),
                    resultingVariant = state.designVariant,
                    resultingAdvisories = proposal.findings.count { it.status == ConstraintStatus.WARNING },
                    source = aiLogSource(proposal.ai).source,
                    caseId = proposal.caseId,
                    inputHash = proposal.inputHash,
                    findingsSummary = findingsSummary,
                    decision = decision,
                    ai = proposal.ai
                )
                state.copy(
                    pendingProposal = null,
                    lastComputedDiagnosis = proposal.diagnosis ?: state.lastComputedDiagnosis,
                    copilotHeadline = "Proposal closed · nothing changed",
                    copilotAdvisory = "Your plan is the one you had before.",
                    recentActions = prependLog(
                        state.recentActions,
                        "Computed diagnosis $decision [${proposal.caseId}]"
                    ),
                    intentLog = appendIntentEntry(state.intentLog, logEntry, state.activeGeometryCaseId)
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
                val base = invalidatePendingProposal(state, "workspace reset")
                val staySeated = base.surfacePlacementMode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE &&
                    base.detectedSurface.isDetected
                val reset = SpatialSpecState(
                    selectedPartId = SpatialSpecState.DEFAULT_SELECTED_PART,
                    designVariant = DesignVariant.REV_A_BASELINE,
                    explodeFactor = 0.0f,
                    showClearanceZones = false,
                    showMeasurementPins = false,
                    sectionCutEnabled = false,
                    sectionAxis = SectionAxis.X_LATERAL,
                    sectionDepth = SpatialSpecState.DEFAULT_SECTION_DEPTH,
                    turntableYawDeg = SpatialSpecState.DEFAULT_TURNTABLE_YAW_DEG,
                    turntablePitchDeg = if (staySeated) {
                        SceneSurfaceCatalog.SURFACE_LOCKED_PITCH_DEG
                    } else {
                        SpatialSpecState.DEFAULT_TURNTABLE_PITCH_DEG
                    },
                    assemblyScale = SpatialSpecState.DEFAULT_ASSEMBLY_SCALE,
                    hoveredPartId = null,
                    lastInputModality = base.lastInputModality,
                    detectedSurface = base.detectedSurface,
                    surfacePlacementMode = if (staySeated) {
                        SurfacePlacementMode.DEVICE_SPATIAL_SURFACE
                    } else {
                        SurfacePlacementMode.FLOATING_STAGE
                    },
                    surfaceProbeConfig = base.surfaceProbeConfig,
                    surfacePermissionState = base.surfacePermissionState,
                    surfaceCapabilities = base.surfaceCapabilities,
                    surfaceFallbackReason = base.surfaceFallbackReason,
                    surfaceScanNonce = base.surfaceScanNonce,
                    surfaceDiscoveryState = base.surfaceDiscoveryState,
                    surfaceCandidates = base.surfaceCandidates,
                    surfaceFarTable = base.surfaceFarTable,
                    surfaceViewerX = base.surfaceViewerX,
                    surfaceViewerZ = base.surfaceViewerZ,
                    surfaceViewerPoseAvailable = base.surfaceViewerPoseAvailable,
                    surfaceViewerHeadingDeg = base.surfaceViewerHeadingDeg,
                    selectedSurfaceCandidateId = base.selectedSurfaceCandidateId,
                    hoveredSurfaceCandidateId = null,
                    surfaceRejectedTableDistanceMeters = base.surfaceRejectedTableDistanceMeters,
                    surfaceOffsetXMeters = 0.0f,
                    surfaceOffsetZMeters = 0.0f,
                    surfaceSnappedToCenter = true,
                    lastAppliedRoomPlan = null,
                    engineerTools = base.engineerTools,
                    spatialDragMode = SpatialDragMode.ORBIT_3D,
                    isAudioMuted = base.isAudioMuted,
                    isAmbientAudioEnabled = base.isAmbientAudioEnabled,
                    showOnboarding = false,
                    usdzLoadedParts = base.usdzLoadedParts,
                    revision = base.revision + 1,
                    copilotHeadline = "Back to the start",
                    copilotAdvisory = "Rev A, parts together, true size, " + if (staySeated) "still on your table." else "floating in front of you.",
                    recentActions = prependLog(base.recentActions, "Copilot: Reset Stage to datum"),
                    intentLog = base.intentLog,
                    dslCommandLog = base.dslCommandLog,
                    dslRequestLog = base.dslRequestLog,
                    dslEventLog = base.dslEventLog,
                    lastSignOffBrief = base.lastSignOffBrief,
                    showSignOffCard = false
                )
                if (staySeated) validateSeatedPlacement(reset) else reset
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
        return state.copy(
            explodeFactor = nextFactor,
            showOnboarding = false,
            revision = state.revision + 1,
            copilotHeadline = openingHeadline(pct),
            copilotAdvisory = openingAdvisory(pct),
            recentActions = prependLog(state.recentActions, "$sourceLabel: ${openingHeadline(pct)}")
        )
    }

    private fun openingHeadline(percent: Int): String = if (percent > 0) "Exploded view · $percent%" else "Parts together · 0%"

    private fun openingAdvisory(percent: Int): String =
        if (percent > 0) "The parts move apart. The gaps stay those of the closed module." else "The parts are back in their places."

    private fun applyClearanceZones(
        state: SpatialSpecState,
        nextVisible: Boolean
    ): SpatialSpecState {
        val shown = state.renderedVisiblePartIds.map(state::partSpecFor)
        val amber = shown.filter { it.worstStatus == ConstraintStatus.WARNING }
        val tightest = amber.minByOrNull { it.primaryClearance.marginMm }
        return state.copy(
            showClearanceZones = nextVisible,
            showOnboarding = false,
            revision = state.revision + 1,
            copilotHeadline = if (nextVisible) {
                "3D Clearance Envelopes ON · ${amber.size} ${if (amber.size == 1) "Advisory" else "Advisories"} / ${shown.size - amber.size} Nominal"
            } else {
                "3D Clearance Envelopes Hidden"
            },
            copilotAdvisory = if (nextVisible) {
                if (tightest != null) {
                    String.format(
                        Locale.US,
                        "The %s has the smallest margin, %+.1f mm. An amber shell marks a part that lacks room.",
                        tightest.id.plainName,
                        tightest.primaryClearance.marginMm
                    )
                } else {
                    "Every part shown has the room it needs: its shell is green."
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
        val pins = state.pinsInThisView
        val pinSummary = pins.joinToString(" & ") { "${it.partCode} (${it.formattedMargin})" }
        return state.copy(
            showMeasurementPins = nextVisible,
            showOnboarding = false,
            revision = state.revision + 1,
            copilotHeadline = if (nextVisible) {
                "3D Measurement Pins Anchored · ${pins.size} Callout${if (pins.size == 1) "" else "s"}"
            } else {
                "3D Measurement Pins Hidden"
            },
            copilotAdvisory = when {
                !nextVisible -> "3D caliper callout pins hidden."
                pins.isEmpty() -> "The parts that carry a pin are not in this view."
                else -> "Spatial caliper callouts active on $pinSummary."
            },
            recentActions = prependLog(
                state.recentActions,
                if (nextVisible) "3D pins ON (${pinSummary.ifEmpty { "none in this view" }})" else "3D pins OFF"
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
                "The parts are whole again."
            },
            recentActions = prependLog(
                state.recentActions,
                if (enabled) "Section $summaryText" else "Section cut OFF"
            )
        )
    }

    private fun applyDesignVariant(
        state: SpatialSpecState,
        variant: DesignVariant
    ): SpatialSpecState {
        val summary = SpatialSpecCatalog.computeAuditSummary(variant)
        val base = invalidatePendingProposal(state, "variant changed")
        return base.copy(
            designVariant = variant,
            activeGeometryCaseId = null,
            activeGeometryCase = null,
            caseOverrides = emptyMap(),
            manualAvionicsOffsetXMeters = 0f,
            manualAvionicsOffsetYMeters = 0f,
            isolatedPartIds = emptyList(),
            pendingProposal = null,
            lastComputedDiagnosis = null,
            lastExecutionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
            presetViewApplied = false,
            lastAppliedRoomPlan = null,
            tableFitRefusalMessage = null,
            showOnboarding = false,
            revision = base.revision + 1,
            copilotAdvisory = variant.description,
            recentActions = prependLog(
                base.recentActions,
                "${variant.plainName} (${ActiveLayoutPolicy.gapsRight(summary.passingParts, summary.totalParts)})"
            )
        ).let { it.copy(copilotHeadline = ActiveLayoutPolicy.revisionButton(it, variant)) }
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
        return state.copy(
            showOnboarding = false,
            lastSignOffBrief = brief,
            showSignOffCard = true,
            revision = state.revision + 1,
            copilotHeadline = "Engineering Sign-Off Exported · ${brief.partsOnScreen}",
            copilotAdvisory = "${brief.activeMarginSummary} · ${brief.copilotModeOnScreen} · ${brief.relativeOutputPath}",
            recentActions = prependLog(
                state.recentActions,
                "Sign-Off Export: ${brief.activeRevisionShortCode} ${brief.partsOnScreen}"
            )
        )
    }

    private fun prependLog(existing: List<String>, entry: String): List<String> =
        (listOf(entry) + existing).take(MAX_HISTORY)

    private fun appendDslLog(existing: List<String>, entry: String): List<String> =
        (existing + entry).takeLast(MAX_DSL_COMMAND_LOG)

    private fun appendDslLogs(existing: List<String>, entries: List<String>): List<String> =
        (existing + entries).takeLast(MAX_DSL_COMMAND_LOG)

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
            "ENGINEER_TOOLS_ON" -> SpatialAction.SetEngineerTools(true)
            "ENGINEER_TOOLS_OFF" -> SpatialAction.SetEngineerTools(false)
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
