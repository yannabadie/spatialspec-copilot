package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.infeasibleSummaryLine
import com.yannabadie.spatialspeccopilot.model.contourTone
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneRuntimeCapabilities
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SceneSurfacePlacementController
import com.yannabadie.spatialspeccopilot.scene.SpatialSurfaceProvider
import com.yannabadie.spatialspeccopilot.scene.SurfaceDetectionOutcome
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomDiagnosisRegressionTest {

    private fun contourFor(cx: Float, cz: Float, rx: Float, rz: Float): List<SurfaceContourPoint> =
        (0 until 32).map { index ->
            val angle = (index.toDouble() / 32.0) * Math.PI * 2.0
            SurfaceContourPoint(
                cx + (kotlin.math.cos(angle) * rx).toFloat(),
                cz + (kotlin.math.sin(angle) * rz).toFloat()
            )
        }

    private fun table(
        width: Float = 1.564f,
        depth: Float = 0.927f,
        cx: Float = 0.12f,
        cz: Float = -0.416f,
        contour: Boolean = true
    ) = DetectedHorizontalSurface(
        surfaceId = "PICO-MESH-REGRESSION",
        mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        semanticLabel = "TABLE",
        elevationYMeters = 0.542f,
        centerXMeters = cx,
        centerZMeters = cz,
        widthMeters = width,
        depthMeters = depth,
        anchorUuid = "regression-table-anchor",
        source = SurfaceSource.MESH_ANCHOR,
        contourXZ = if (contour) contourFor(cx, cz, width * 0.5f, depth * 0.5f) else emptyList()
    )

    private fun caps(emulator: Boolean = true) = SceneRuntimeCapabilities(
        isSpatialPlatform = true,
        isSpatialEmulator = emulator,
        hasSpatialDataPermission = true,
        planeTrackingState = "RUNNING",
        meshTrackingState = "RUNNING",
        eyeTrackingSupport = "WITHOUT_PERMISSION",
        handTrackingSupport = "WITHOUT_PERMISSION",
        hmdTrackingSupport = "SUPPORTED",
        detectedNativePlanes = 97,
        detectedNativeMeshes = 69,
        discoveryState = SurfaceDiscoveryState.TABLE_READY,
        tableAnchorsDetected = 1,
        nearestTableDistanceMeters = 0.43f
    )

    private fun seatedState(
        table: DetectedHorizontalSurface = table(),
        variant: DesignVariant = DesignVariant.REV_A_BASELINE
    ) = SpatialSpecState(
        designVariant = variant,
        detectedSurface = table,
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
        surfaceCandidates = listOf(table),
        selectedSurfaceCandidateId = table.surfaceId,
        surfaceCapabilities = caps()
    )


    @Test
    fun roomDependentDiagnosisDiffersByRoomAndRefusesImpossibleTables() {
        val client = OfflineGeometryCopilotClient()
        val living = seatedState()
        val livingResponse = client.evaluate(SpatialCopilotRequest.fromState(living, "diagnose case ALPHA"))
        val livingPlan = livingResponse.computedProposal?.roomPlan
        assertNotNull(livingPlan)
        assertTrue(livingPlan!!.available)
        assertTrue(livingPlan.fits)
        assertTrue(livingPlan.summaryLine, livingPlan.summaryLine.contains("What this room changed"))
        assertTrue(livingPlan.summaryLine, livingPlan.summaryLine.contains("TABLE 1.56"))
        assertEquals(DiagnosisStatus.CANDIDATE, livingResponse.computedProposal!!.status)

        val noRoom = SpatialSpecState()
        val noRoomResponse = client.evaluate(SpatialCopilotRequest.fromState(noRoom, "diagnose case ALPHA"))
        val noRoomPlan = noRoomResponse.computedProposal?.roomPlan
        assertNotNull(noRoomPlan)
        assertFalse(noRoomPlan!!.available)
        assertTrue(noRoomPlan.summaryLine, noRoomPlan.summaryLine.contains("no seated native TABLE"))
        assertTrue(livingPlan.summaryLine != noRoomPlan.summaryLine)

        // A smaller table keeps ALPHA feasible but clamps the proposed plan to fit.
        val mediumState = seatedState(table = table(width = 0.70f, depth = 0.40f, contour = false))
        val mediumResponse = client.evaluate(SpatialCopilotRequest.fromState(mediumState, "diagnose case ALPHA"))
        val mediumProposal = mediumResponse.computedProposal!!
        val mediumPlan = mediumProposal.roomPlan!!
        assertTrue(mediumPlan.available)
        assertFalse(mediumPlan.refused)
        assertTrue(mediumPlan.changedExplode || mediumPlan.changedScale)
        assertTrue(mediumPlan.summaryLine, mediumPlan.summaryLine.contains("What this room changed"))
        assertTrue("summary=${mediumPlan.summaryLine}", mediumPlan.summaryLine.contains("→"))
        val explodeAction = mediumProposal.actions
            .filterIsInstance<SpatialAction.SetExplodeFactor>()
            .single()
        assertEquals(mediumPlan.plannedExplodeFraction, explodeAction.factor, 0.002f)
        assertEquals(DiagnosisStatus.CANDIDATE, mediumProposal.status)

        val tiny = table(width = 0.45f, depth = 0.30f)
        val tinyState = seatedState(table = tiny)
        val tinyResponse = client.evaluate(SpatialCopilotRequest.fromState(tinyState, "diagnose case ALPHA"))
        val refusedProposal = tinyResponse.computedProposal!!
        assertTrue(refusedProposal.roomPlan!!.refused)
        assertTrue(refusedProposal.roomPlan!!.overrunMeters > 0f)
        assertEquals(DiagnosisStatus.INFEASIBLE, refusedProposal.status)
        assertTrue(refusedProposal.actions.isEmpty())
        assertTrue(refusedProposal.roomPlan!!.summaryLine.contains("ROOM OVERFLOW REFUSED"))
        assertTrue(refusedProposal.roomPlan!!.summaryLine.contains("overrun +"))
        val proposed = SpatialSpecReducer.reduce(
            tinyState,
            SpatialAction.ProposeCopilotPlan(
                proposal = refusedProposal,
                caseSpec = tinyResponse.caseSpec!!,
                overrides = tinyResponse.caseOverrides
            )
        )
        val unchanged = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(tinyState.activeGeometryCaseId, unchanged.activeGeometryCaseId)
    }

    @Test
    fun smallRoomPlanConfirmAppliesNewCaseScaleBeforeExplodeAndClearsRefusal() {
        val client = OfflineGeometryCopilotClient()
        listOf(false, true).forEach { withContour ->
            val state = seatedState(table = table(width = 0.70f, depth = 0.40f, contour = withContour))
            val response = client.evaluate(SpatialCopilotRequest.fromState(state, "diagnose case ALPHA"))
            val proposal = response.computedProposal!!
            val plan = proposal.roomPlan!!
            assertFalse(plan.refused)
            assertTrue("expected a clamp: ${plan.summaryLine}", plan.changedScale || plan.changedExplode)
            assertEquals(DiagnosisStatus.CANDIDATE, proposal.status)
            val proposed = SpatialSpecReducer.reduce(
                state,
                SpatialAction.ProposeCopilotPlan(
                    proposal = proposal,
                    caseSpec = response.caseSpec!!,
                    overrides = response.caseOverrides
                )
            )
            val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
            assertEquals("ALPHA", confirmed.activeGeometryCaseId)
            assertEquals(plan.plannedScale, confirmed.assemblyScale, 0.001f)
            assertEquals(plan.plannedExplodeFraction, confirmed.explodeFactor, 0.001f)
            assertTrue("refusal should be cleared", confirmed.tableFitRefusalMessage == null)
            assertTrue("explode must not be zeroed (contour=$withContour)", confirmed.explodeFactor > 0.05f)
            assertTrue(TableFitPlanner.fitsAt(confirmed))
        }
    }

    @Test
    fun roomRefusalProposalHasNoZeroMetricLinesAndNeverMutates() {
        val client = OfflineGeometryCopilotClient()
        val state = seatedState(table = table(width = 0.45f, depth = 0.30f, contour = true))
        val response = client.evaluate(SpatialCopilotRequest.fromState(state, "diagnose case ALPHA"))
        val proposal = response.computedProposal!!
        assertTrue(proposal.roomPlan!!.refused)
        assertEquals(DiagnosisStatus.INFEASIBLE, proposal.status)
        assertNull(proposal.targetMarginMm)
        assertNull(proposal.bestAchievableMarginMm)
        assertNull(proposal.shortfallMm)
        assertNull(proposal.infeasibleSummaryLine())
        val proposed = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ProposeCopilotPlan(
                proposal = proposal,
                caseSpec = response.caseSpec!!,
                overrides = response.caseOverrides
            )
        )
        val unchanged = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(state.activeGeometryCaseId, unchanged.activeGeometryCaseId)
        assertEquals(state.assemblyScale, unchanged.assemblyScale, 0.0001f)
        assertEquals(state.explodeFactor, unchanged.explodeFactor, 0.0001f)
    }

    @Test
    fun roomPlanContourToneAndExportIncludeRoomPlan() {
        val client = OfflineGeometryCopilotClient()
        val living = seatedState()
        val livingProposal = client.evaluate(SpatialCopilotRequest.fromState(living, "diagnose case ALPHA")).computedProposal!!
        assertEquals(com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone.DEFAULT, livingProposal.roomPlan.contourTone())

        val medium = seatedState(table = table(width = 0.70f, depth = 0.40f, contour = true))
        val mediumResponse = client.evaluate(SpatialCopilotRequest.fromState(medium, "diagnose case ALPHA"))
        val mediumProposal = mediumResponse.computedProposal!!
        assertEquals(com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone.AMBER, mediumProposal.roomPlan.contourTone())
        val proposed = SpatialSpecReducer.reduce(
            medium,
            SpatialAction.ProposeCopilotPlan(mediumProposal, mediumResponse.caseSpec!!, mediumResponse.caseOverrides)
        )
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone.AMBER, confirmed.displayedRoomPlan.contourTone())
        val receipt = EngineeringSignOffExporter().generateBrief(confirmed)
        assertNotNull(receipt.roomPlan)
        assertEquals(mediumProposal.roomPlan!!.plannedScale, receipt.roomPlan!!.plannedScale, 0.001f)
        val json = EngineeringSignOffExporter().formatPrettyJson(receipt)
        assertTrue(json.contains("\"roomPlan\"") || json.contains("\"roomPlan\""))
        assertTrue(json.contains("\"plannedScale\""))
        assertTrue(json.contains("\"overrunCentimeters\""))

        val tinyResponse = client.evaluate(SpatialCopilotRequest.fromState(
            seatedState(table = table(width = 0.45f, depth = 0.30f, contour = true)),
            "diagnose case ALPHA"
        ))
        assertEquals(com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone.RED, tinyResponse.computedProposal!!.roomPlan.contourTone())
    }

    @Test
    fun surfacePermissionLostShowsPermissionRequiredNotTableLost() {
        val seated = seatedState().copy(
            activeGeometryCaseId = "ALPHA",
            surfacePermissionState = com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState.GRANTED
        )
        val next = SpatialSpecReducer.reduce(seated, SpatialAction.SurfacePermissionLost)
        assertEquals(SurfaceDiscoveryState.PERMISSION_REQUIRED, next.surfaceDiscoveryState)
        assertEquals(SurfacePlacementMode.FLOATING_STAGE, next.surfacePlacementMode)
        assertEquals(com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState.DENIED, next.surfacePermissionState)
        assertFalse(next.detectedSurface.isDetected)
        assertTrue(next.surfaceBadgeLabel.contains("PERMISSION REQUIRED"))
        assertTrue(next.copilotHeadline.contains("Permission Required"))
        assertFalse(next.copilotHeadline.contains("Lost"))
        assertNull(next.lastAppliedRoomPlan)
    }

    @Test
    fun poseUnavailableSkipsFarTableRuleAndDefaultPoseDoesNotAutoSeat() {
        // Far-table reducer path must not auto-seat when the pose flag is false.
        val far = table(width = 1.56f, depth = 0.93f, cz = -2.0f).copy(
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE
        )
        val floating = SpatialSpecState(
            surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_TOO_FAR,
            surfaceFarTable = far,
            surfaceCandidates = emptyList(),
            detectedSurface = far.copy(mode = SurfacePlacementMode.FLOATING_STAGE)
        )
        val noSeat = SpatialSpecReducer.reduce(
            floating,
            SpatialAction.UpdateViewerPose(xMeters = 0f, zMeters = 0f, poseAvailable = false)
        )
        assertEquals(SurfacePlacementMode.FLOATING_STAGE, noSeat.surfacePlacementMode)
        assertFalse(noSeat.surfaceViewerPoseAvailable)
        val withPose = SpatialSpecReducer.reduce(
            floating,
            SpatialAction.UpdateViewerPose(xMeters = 0f, zMeters = 0f, poseAvailable = true)
        )
        assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, withPose.surfacePlacementMode)
    }

    @Test
    fun poseUnavailableClassifierDoesNotRejectTableByDefaultOriginDistance() {
        val far = com.yannabadie.spatialspeccopilot.scene.NativePlaneCandidate(
            anchorUuid = "far-pose-missing",
            semanticLabel = "TABLE",
            isHorizontalUpward = true,
            positionX = 0.1f,
            positionY = 0.54f,
            positionZ = -3.2f,
            widthMeters = 1.56f,
            depthMeters = 0.93f,
            source = SurfaceSource.MESH_ANCHOR,
            viewerDistanceMeters = null,
            viewerDistanceKnown = false
        )
        val classification = com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog.classifyTables(listOf(far))
        assertEquals(SurfaceDiscoveryState.TABLE_READY, classification.discoveryState)
        assertEquals(1, classification.accepted.size)
        assertNull(classification.rejectedTableDistanceMeters)
    }

}
