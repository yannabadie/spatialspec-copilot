package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneRuntimeCapabilities
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProposalGuardsRegressionTest {
    private fun table(
        id: String = "PICO-MESH-C1-LIVING",
        width: Float = 1.564f,
        depth: Float = 0.927f
    ) = DetectedHorizontalSurface(
        surfaceId = id,
        mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        semanticLabel = "TABLE",
        elevationYMeters = 0.542f,
        centerXMeters = 0.12f,
        centerZMeters = -0.416f,
        widthMeters = width,
        depthMeters = depth,
        anchorUuid = "c1-anchor",
        source = SurfaceSource.MESH_ANCHOR
    )

    private fun seated(table: DetectedHorizontalSurface) = SpatialSpecState(
        designVariant = DesignVariant.REV_A_BASELINE,
        detectedSurface = table,
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
        surfaceCandidates = listOf(table),
        selectedSurfaceCandidateId = table.surfaceId,
        surfaceCapabilities = SceneRuntimeCapabilities(
            isSpatialPlatform = true,
            isSpatialEmulator = true,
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
    )

    private fun proposedLiving(): SpatialSpecState {
        val client = OfflineGeometryCopilotClient()
        val base = seated(table())
        val response = client.evaluate(SpatialCopilotRequest.fromState(base, "diagnose case ALPHA"))
        return SpatialSpecReducer.reduce(
            base,
            SpatialAction.ProposeCopilotPlan(
                proposal = response.computedProposal!!,
                caseSpec = response.caseSpec!!,
                overrides = response.caseOverrides
            )
        )
    }

    @Test
    fun rescanLossPermissionLossAndTableChangeInvalidatePendingProposal() {
        val base = proposedLiving()
        assertNotNull(base.pendingProposal)
        val other = table(id = "PICO-MESH-C1-OTHER", width = 0.70f, depth = 0.40f)

        val afterRescan = SpatialSpecReducer.reduce(base, SpatialAction.RequestSurfaceScan)
        assertNull("rescan must invalidate the pending proposal", afterRescan.pendingProposal)

        val afterLoss = SpatialSpecReducer.reduce(base, SpatialAction.SurfaceLost)
        assertNull("surface loss must invalidate the pending proposal", afterLoss.pendingProposal)

        val afterPermission = SpatialSpecReducer.reduce(base, SpatialAction.SurfacePermissionLost)
        assertNull("permission loss must invalidate the pending proposal", afterPermission.pendingProposal)

        val afterTable = SpatialSpecReducer.reduce(base, SpatialAction.SyncDetectedSurface(other))
        assertNull("table change must invalidate the pending proposal", afterTable.pendingProposal)
        assertTrue(
            "table change must log the invalidation",
            afterTable.recentActions.firstOrNull()?.contains("invalid", ignoreCase = true) == true
        )
    }

    @Test
    fun staleLivingProposalConfirmedAfterTableChangeIsRefusedAtomically() {
        val pending = proposedLiving()
        val original = pending.pendingProposal!!
        val other = table(id = "PICO-MESH-C1-OTHER", width = 0.70f, depth = 0.40f)
        // Simulate a queued confirmation that raced with a table change: the table is
        // already different while the old proposal object is still pending.
        val stale = pending.copy(
            detectedSurface = other,
            surfaceCandidates = listOf(other),
            selectedSurfaceCandidateId = other.surfaceId
        )
        val appliedCountBefore = stale.intentLog.count { it.decision == "APPLIED" }
        val explodedBefore = stale.explodeFactor
        val scaleBefore = stale.assemblyScale
        val caseBefore = stale.activeGeometryCaseId
        val result = SpatialSpecReducer.reduce(stale, SpatialAction.ConfirmCopilotProposal)
        assertNull("a refused confirmation clears the stale proposal", result.pendingProposal)
        assertEquals(original.caseId, stale.pendingProposal?.caseId)
        assertFalse("refusal must not apply the stale plan", result.intentLog.any { it.decision == "APPLIED" && it.sequence > appliedCountBefore })
        assertEquals(explodedBefore, result.explodeFactor, 0.0001f)
        assertEquals(scaleBefore, result.assemblyScale, 0.0001f)
        assertEquals(caseBefore, result.activeGeometryCaseId)
        assertNotNull("refusal must explain itself", result.tableFitRefusalMessage ?: result.copilotAdvisory)
        assertTrue(
            "refusal must mention the changed table/view",
            (result.tableFitRefusalMessage ?: result.copilotAdvisory).contains("change", ignoreCase = true) ||
                (result.tableFitRefusalMessage ?: result.copilotAdvisory).contains("invalid", ignoreCase = true)
        )
        // Geometry must be untouched relative to the state being confirmed.
        assertEquals(stale.detectedSurface, result.detectedSurface)
        assertEquals(stale.surfacePlacementMode, result.surfacePlacementMode)
    }

    @Test
    fun sameSurfaceIdWithChangedDimensionsAlsoRefusesStaleConfirmation() {
        val pending = proposedLiving()
        val shrunk = table(id = "PICO-MESH-C1-LIVING", width = 0.70f, depth = 0.40f)
        val stale = pending.copy(
            detectedSurface = shrunk,
            surfaceCandidates = listOf(shrunk)
        )
        val result = SpatialSpecReducer.reduce(stale, SpatialAction.ConfirmCopilotProposal)
        assertNull(result.pendingProposal)
        assertFalse(result.intentLog.any { it.decision == "APPLIED" })
        assertNotNull(result.tableFitRefusalMessage ?: result.copilotAdvisory)
    }
}
