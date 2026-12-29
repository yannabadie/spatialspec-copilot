package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.DragReleaseGuard
import com.yannabadie.spatialspeccopilot.content.DragStep
import com.yannabadie.spatialspeccopilot.content.SpatialGestureMapper
import com.yannabadie.spatialspeccopilot.content.TapPolicy
import com.yannabadie.spatialspeccopilot.copilot.OfflineDeterministicCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.NativePlaneCandidate
import com.yannabadie.spatialspeccopilot.scene.SceneRuntimeCapabilities
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SceneSurfacePlacementController
import com.yannabadie.spatialspeccopilot.scene.SpatialDragMode
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import com.yannabadie.spatialspeccopilot.scene.SurfaceDetectionOutcome
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialInputAndSurfaceTest {

    @Test
    fun hoverFocus_updatesGazeTargetAndModalityWithoutDismissingOnboarding() {
        val s0 = SpatialSpecState()
        assertTrue(s0.showOnboarding)
        assertNull(s0.hoveredPartId)
        assertEquals(PartId.AVIONICS_BAY, s0.focusedPartId)

        val hovered = SpatialSpecReducer.reduce(
            s0,
            SpatialAction.UpdateHoverFocus(PartId.LIDAR_DOME, SpatialInputModality.GAZE_PINCH)
        )
        assertTrue("Passive gaze hover must preserve startup onboarding", hovered.showOnboarding)
        assertEquals(PartId.LIDAR_DOME, hovered.hoveredPartId)
        assertEquals(PartId.LIDAR_DOME, hovered.focusedPartId)
        assertEquals("M4-OPT-402", hovered.focusedPart.code)
        assertEquals(SpatialInputModality.GAZE_PINCH, hovered.lastInputModality)
        assertEquals(0, hovered.revision)

        val cleared = SpatialSpecReducer.reduce(
            hovered,
            SpatialAction.UpdateHoverFocus(null, SpatialInputModality.RAY_POINTER)
        )
        assertNull(cleared.hoveredPartId)
        assertEquals(PartId.AVIONICS_BAY, cleared.focusedPartId)
    }

    @Test
    fun orbitAndScaleGestures_clampBoundsNormalizeYawAndAutoDismissOnboarding() {
        var state = SpatialSpecState()
        state = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ManipulateOrbit(
                deltaYawDeg = 210.0f,
                deltaPitchDeg = 45.0f,
                modality = SpatialInputModality.HAND_RAY_PINCH
            )
        )
        // -18 + 210 = +192 -> normalized to -168 deg; +10 + 45 -> clamped to +36 deg
        assertEquals(-168.0f, state.turntableYawDeg, 0.001f)
        assertEquals(SceneSurfaceCatalog.MAX_TURNTABLE_PITCH_DEG, state.turntablePitchDeg, 0.001f)
        assertEquals(SpatialInputModality.HAND_RAY_PINCH, state.lastInputModality)
        assertFalse(state.showOnboarding)

        state = SpatialSpecReducer.reduce(state, SpatialAction.SetTurntablePitch(-90.0f))
        assertEquals(SceneSurfaceCatalog.MIN_TURNTABLE_PITCH_DEG, state.turntablePitchDeg, 0.001f)

        state = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ScaleAssemblyBy(3.0f, SpatialInputModality.HAND_DIRECT_PINCH)
        )
        assertEquals(SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE, state.assemblyScale, 0.0001f)
        assertEquals("1.65x", state.formattedScale)

        state = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ScaleAssemblyBy(0.2f, SpatialInputModality.HAND_DIRECT_PINCH)
        )
        assertEquals(SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE, state.assemblyScale, 0.0001f)
        assertEquals("0.65x", state.formattedScale)
    }

    @Test
    fun nativePlaneSelection_prefersHorizontalTableOverFloorAndIgnoresVerticalPlanes() {
        val candidates = listOf(
            NativePlaneCandidate(
                anchorUuid = "11111111-aaaa-bbbb-cccc-000000000001",
                semanticLabel = "WALL",
                isHorizontalUpward = false,
                positionX = 0.0f,
                positionY = 1.2f,
                positionZ = -1.4f,
                widthMeters = 2.0f,
                depthMeters = 2.2f
            ),
            NativePlaneCandidate(
                anchorUuid = "22222222-aaaa-bbbb-cccc-000000000002",
                semanticLabel = "FLOOR",
                isHorizontalUpward = true,
                positionX = 0.0f,
                positionY = 0.25f,
                positionZ = -1.4f,
                widthMeters = 3.0f,
                depthMeters = 3.0f
            ),
            NativePlaneCandidate(
                anchorUuid = "33333333-aaaa-bbbb-cccc-000000000003",
                semanticLabel = "TABLE",
                isHorizontalUpward = true,
                positionX = -0.05f,
                positionY = 0.78f,
                positionZ = -1.35f,
                widthMeters = 0.92f,
                depthMeters = 0.64f
            )
        )

        val selected = SceneSurfaceCatalog.selectBestNativeHorizontalPlane(candidates)
        assertNotNull(selected)
        assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, selected!!.mode)
        assertEquals("TABLE", selected.semanticLabel)
        assertEquals(0.78f, selected.elevationYMeters, 0.0001f)
        assertTrue(selected.surfaceId.startsWith("PICO-PLANE-33333333"))
    }

    @Test
    fun surfaceController_handlesNativeSurfaceEmulatorFallbackAndProviderErrorCleanly() {
        val nativeTable = SceneSurfaceCatalog.selectBestNativeHorizontalPlane(
            listOf(
                NativePlaneCandidate(
                    anchorUuid = "99998888-7777-6666-5555-444433332222",
                    semanticLabel = "TABLE",
                    isHorizontalUpward = true,
                    positionX = 0.0f,
                    positionY = 0.82f,
                    positionZ = -1.42f,
                    widthMeters = 0.80f,
                    depthMeters = 0.55f
                )
            )
        )!!
        val nativeCaps = SceneRuntimeCapabilities(
            isSpatialPlatform = true,
            isSpatialEmulator = false,
            hasSpatialDataPermission = true,
            planeTrackingState = "RUNNING",
            meshTrackingState = "INITIALIZED",
            eyeTrackingSupport = "SUPPORTED",
            handTrackingSupport = "SUPPORTED",
            hmdTrackingSupport = "SUPPORTED",
            detectedNativePlanes = 1,
            detectedNativeMeshes = 0
        )

        val nativeController = SceneSurfacePlacementController {
            SurfaceDetectionOutcome(
                capabilities = nativeCaps,
                surface = nativeTable,
                usedEmulatorFallback = false,
                diagnostic = "Native table plane locked"
            )
        }
        val nativeOutcome = runSuspend { nativeController.resolveHorizontalSurface() }
        assertFalse(nativeOutcome.usedEmulatorFallback)
        assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, nativeOutcome.surface.mode)

        val errorController = SceneSurfacePlacementController {
            error("Simulated runtime tracking binder unavailable")
        }
        val fallbackOutcome = runSuspend { errorController.resolveHorizontalSurface() }
        assertTrue(fallbackOutcome.usedEmulatorFallback)
        assertEquals(SurfacePlacementMode.REFERENCE_FALLBACK, fallbackOutcome.surface.mode)
        assertEquals("REFERENCE-CAD-TABLETOP-01", fallbackOutcome.surface.surfaceId)
    }

    @Test
    fun surfaceSnapSlideAndFloat_computeFlushElevationMagneticCenterSnapAndReset() {
        var state = SpatialSpecState()
        assertFalse(state.isSurfaceLocked)
        assertEquals(1.43f, state.effectivePivotMeters.y, 0.0001f)

        // Snap onto default calibrated emulator tabletop (y = 1.14 m + 0.190 m * 1.0x = 1.330 m)
        state = SpatialSpecReducer.reduce(state, SpatialAction.SnapToSurface())
        assertTrue(state.isSurfaceLocked)
        assertEquals(SurfacePlacementMode.REFERENCE_FALLBACK, state.surfacePlacementMode)
        assertEquals(0.0f, state.turntablePitchDeg, 0.0001f)
        assertEquals(1.330f, state.effectivePivotMeters.y, 0.0001f)
        assertTrue(state.surfaceSnappedToCenter)

        // Translate outside magnetic snap zone -> clamped within [-0.24..0.24, -0.16..0.16]
        state = SpatialSpecReducer.reduce(
            state,
            SpatialAction.TranslateOnSurface(0.40f, -0.30f, SpatialInputModality.HAND_RAY_PINCH)
        )
        assertEquals(SceneSurfaceCatalog.MAX_SURFACE_OFFSET_X_M, state.surfaceOffsetXMeters, 0.0001f)
        assertEquals(-SceneSurfaceCatalog.MAX_SURFACE_OFFSET_Z_M, state.surfaceOffsetZMeters, 0.0001f)
        assertFalse(state.surfaceSnappedToCenter)

        // Set offset inside 32 mm magnetic snap radius -> snaps cleanly to (0, 0)
        state = SpatialSpecReducer.reduce(state, SpatialAction.SetSurfaceOffset(0.018f, -0.015f))
        assertTrue(state.surfaceSnappedToCenter)
        assertEquals(0.0f, state.surfaceOffsetXMeters, 0.0001f)
        assertEquals(0.0f, state.surfaceOffsetZMeters, 0.0001f)

        // Scaling assembly while locked adjusts vertical pivot clearance proportionally
        state = SpatialSpecReducer.reduce(state, SpatialAction.SetAssemblyScale(1.40f))
        val expectedPivotY = 1.14f + SceneSurfaceCatalog.BASE_COLLAR_BOTTOM_CLEARANCE_M * 1.40f
        assertEquals(expectedPivotY, state.effectivePivotMeters.y, 0.0001f)

        // Detach back to Floating Stage
        state = SpatialSpecReducer.reduce(state, SpatialAction.FloatInStage)
        assertFalse(state.isSurfaceLocked)
        assertEquals(SurfacePlacementMode.FLOATING_STAGE, state.surfacePlacementMode)
        assertEquals(SpatialSpecState.DEFAULT_TURNTABLE_PITCH_DEG, state.turntablePitchDeg, 0.0001f)
        assertEquals(SpatialDragMode.ORBIT_3D, state.spatialDragMode)
    }

    /** Bay offset, in metres, after a drag of (dx, dy) pixels split into equal events. */
    private fun bayAfterDrag(dx: Float, dy: Float, events: Int): Pair<Float, Float> {
        var state = SpatialSpecState()
        repeat(events) {
            val (x, y) = SpatialGestureMapper.mapDragToSurfaceMeters(dx / events, dy / events, 0f)
            state = SpatialSpecReducer.reduce(
                state,
                SpatialAction.ManuallyMoveAvionics(x, y, SpatialInputModality.GAZE_PINCH)
            )
        }
        return state.manualAvionicsOffsetXMeters to state.manualAvionicsOffsetYMeters
    }

    @Test
    fun gestureMapper_samePathGivesTheSameMoveInTenEventsOrTwoHundred() {
        val (fastX, fastY) = bayAfterDrag(-60f, 40f, events = 10)
        val (slowX, slowY) = bayAfterDrag(-60f, 40f, events = 200)
        assertEquals(-60f * SpatialGestureMapper.METERS_PER_PIXEL, fastX, 0.00001f)
        assertEquals(fastX, slowX, 0.00001f)
        assertEquals(fastY, slowY, 0.00001f)

        fun turn(events: Int): Pair<Float, Float> = List(events) {
            SpatialGestureMapper.mapDragToOrbitDeg(60f / events, -30f / events)
        }.let { steps -> steps.map { it.first }.sum() to steps.map { it.second }.sum() }
        assertEquals(10.8f, turn(1).first, 0.01f)
        assertEquals(turn(10).first, turn(200).first, 0.01f)
        assertEquals(turn(10).second, turn(200).second, 0.01f)
    }

    /** Steps of one gesture, in pixels to the right, then what the guard lets through. */
    private fun throughTheGuard(vararg steps: Float): Float {
        val guard = DragReleaseGuard()
        return steps.toList().mapNotNull { guard.next(DragStep(it, 0f, 0f)) }.map { it.x }.sum()
    }

    @Test
    fun releaseGuard_dropsTheLongStepOfTheHandThatOpens() {
        assertEquals(-20f, throughTheGuard(-5f, -4f, -5f, -6f, 412f), 0f)
        assertEquals(0f, throughTheGuard(-900f), 0f)

        val guard = DragReleaseGuard()
        assertNull("vertical and depth steps count as well", guard.next(DragStep(0f, -300f, 0f)))
        guard.end()
        assertNull(guard.next(DragStep(0f, 0f, 300f)))
        guard.end()
        assertEquals("the next gesture starts clean", DragStep(3f, 1f, 0f), guard.next(DragStep(3f, 1f, 0f)))
    }

    @Test
    fun releaseGuard_letsShortStepsThroughAtOnceAndLosesNothingOfAFastPull() {
        val limit = DragReleaseGuard.LONG_STEP_PIXELS
        assertEquals(DragStep(limit, -limit, 0f), DragReleaseGuard().next(DragStep(limit, -limit, 0f)))
        assertEquals(-400f, throughTheGuard(-10f, -80f, -120f, -100f, -70f, -20f), 0f)
        assertEquals(4f, limit * SpatialGestureMapper.METERS_PER_PIXEL * 100f, 0.0001f)
    }

    @Test
    fun gestureMapper_aThirdOfAPixelStaysUnderAMillimetreAndAStillReleaseMovesNothing() {
        val (x, y) = SpatialGestureMapper.mapDragToSurfaceMeters(0.3f, 0.3f, 0f)
        assertTrue(x > 0f && x <= 0.001f)
        assertTrue(y < 0f && y >= -0.001f)
        val (yaw, pitch) = SpatialGestureMapper.mapDragToOrbitDeg(0.3f, 0.3f)
        assertTrue(yaw > 0f && yaw <= 0.1f)
        assertTrue(pitch < 0f && pitch >= -0.1f)

        val (stillX, stillY) = SpatialGestureMapper.mapDragToSurfaceMeters(0f, 0f, 0f)
        assertEquals(0f, stillX, 0f)
        assertEquals(0f, stillY, 0f)
        val (stillYaw, stillPitch) = SpatialGestureMapper.mapDragToOrbitDeg(0f, 0f)
        assertEquals(0f, stillYaw, 0f)
        assertEquals(0f, stillPitch, 0f)
    }

    @Test
    fun aPinchThatMissesThePartsLeavesTheSeatedModelWhereItIs() {
        val seated = G4Fixtures.livingSeated()
        val table = seated.detectedSurface.surfaceId
        val hand = SpatialInputModality.HAND_RAY_PINCH
        assertFalse("the app seats the model away from the centre on purpose", seated.surfaceSnappedToCenter)

        // Two invisible targets cover the real table: its deck, and the marker of the table that is already in use.
        val onTheDeck = TapPolicy.actions(null, null, hitTabletop = true, state = seated, modality = hand)
        val onItsMarker = TapPolicy.actions(null, table, hitTabletop = false, state = seated, modality = hand)
        assertEquals(emptyList<SpatialAction>(), onTheDeck)
        assertEquals(emptyList<SpatialAction>(), onItsMarker)

        // On a small table the two parts in conflict stay alone, and a model slid by hand stays where the hand left it.
        val isolated = G3Fixtures.confirmProposal(G4Fixtures.bedroomSeated())
        assertTrue(isolated.isolatedPartIds.isNotEmpty())
        assertEquals(
            emptyList<SpatialAction>(),
            TapPolicy.actions(null, isolated.detectedSurface.surfaceId, hitTabletop = false, state = isolated, modality = hand)
        )
    }

    @Test
    fun aPinchStillSelectsAPartOrAnotherTableAndSeatsAModelThatFloats() {
        val seated = G4Fixtures.livingSeated()
        val hand = SpatialInputModality.HAND_RAY_PINCH
        assertEquals(
            listOf(SpatialAction.UpdateHoverFocus(PartId.LIDAR_DOME, hand), SpatialAction.SelectPart(PartId.LIDAR_DOME)),
            TapPolicy.actions(PartId.LIDAR_DOME, null, hitTabletop = false, state = seated, modality = hand)
        )
        assertEquals(
            listOf(SpatialAction.SelectSurfaceCandidate("OTHER-TABLE")),
            TapPolicy.actions(null, "OTHER-TABLE", hitTabletop = false, state = seated, modality = hand)
        )
        val floating = SpatialSpecReducer.reduce(seated, SpatialAction.FloatInStage)
        assertEquals(
            listOf(SpatialAction.SelectSurfaceCandidate(seated.detectedSurface.surfaceId)),
            TapPolicy.actions(null, seated.detectedSurface.surfaceId, hitTabletop = false, state = floating, modality = hand)
        )
        assertEquals(
            listOf(SpatialAction.SnapToSurface()),
            TapPolicy.actions(null, null, hitTabletop = true, state = floating, modality = hand)
        )
        assertEquals(emptyList<SpatialAction>(), TapPolicy.actions(null, null, hitTabletop = false, state = seated, modality = hand))
    }

    @Test
    fun copilotAndAdbParseSpatialInputActions() {
        // Offline deterministic free prompt for surface snap + scale
        val nlClient = OfflineDeterministicCopilotClient()
        val nlResp = nlClient.evaluate(
            SpatialCopilotRequest.fromState(
                SpatialSpecState(),
                "Snap assembly to tabletop surface at 1.25x scale and inspect LiDAR"
            )
        )
        val afterNl = SpatialSpecReducer.reduce(SpatialSpecState(), nlResp.toExecutableAction())
        assertTrue(afterNl.isSurfaceLocked)
        assertEquals(1.25f, afterNl.assemblyScale, 0.001f)
        assertEquals(PartId.LIDAR_DOME, afterNl.selectedPartId)

        // ADB external commands
        assertEquals(
            SpatialAction.SnapToSurface(),
            SpatialSpecReducer.parseExternalCommand("surface=snap")
        )
        assertEquals(
            SpatialAction.FloatInStage,
            SpatialSpecReducer.parseExternalCommand(null, surfaceMode = "float")
        )
        assertEquals(
            SpatialAction.SetAssemblyScale(1.30f),
            SpatialSpecReducer.parseExternalCommand("scale=1.30")
        )
        assertEquals(
            SpatialAction.UpdateHoverFocus(PartId.LIDAR_DOME, SpatialInputModality.GAZE_PINCH),
            SpatialSpecReducer.parseExternalCommand("hover=M4-OPT-402")
        )
    }

    private fun <T> runSuspend(block: suspend () -> T): T {
        var outcome: Result<T>? = null
        block.startCoroutine(object : Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<T>) {
                outcome = result
            }
        })
        return outcome!!.getOrThrow()
    }
}
