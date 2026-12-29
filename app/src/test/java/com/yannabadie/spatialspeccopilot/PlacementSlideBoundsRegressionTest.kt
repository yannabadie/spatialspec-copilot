package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SeatedPlacementPlanner
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacementSlideBoundsRegressionTest {
    private fun table(width: Float, depth: Float, contour: Boolean = false) = DetectedHorizontalSurface(
        surfaceId = "PICO-MESH-C4",
        mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        semanticLabel = "TABLE",
        elevationYMeters = 0.542f,
        centerXMeters = 0.12f,
        centerZMeters = -0.414f,
        widthMeters = width,
        depthMeters = depth,
        anchorUuid = "c4-anchor",
        source = SurfaceSource.MESH_ANCHOR
    )

    private fun seated(
        surface: DetectedHorizontalSurface = table(1.564f, 0.927f),
        explode: Float = 0f,
        yaw: Float = 0f,
        scale: Float = 1f
    ) = SpatialSpecState(
        designVariant = DesignVariant.REV_A_BASELINE,
        detectedSurface = surface,
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
        surfaceCandidates = listOf(surface),
        selectedSurfaceCandidateId = surface.surfaceId,
        explodeFactor = explode,
        turntableYawDeg = yaw,
        assemblyScale = scale,
        surfaceViewerPoseAvailable = true,
        surfaceViewerX = 0f,
        surfaceViewerZ = -0.256f
    )

    @Test
    fun reposeAfterExplosionUsesDisplayedViewAndOneMillimeterSlideStaysContinuous() {
        val living = table(1.564f, 0.927f)
        val exploded = seated(living, explode = 0.58f, yaw = -24f)
        val assembledPlacement = SeatedPlacementPlanner.placementFor(
            exploded.copy(explodeFactor = 0f, turntableYawDeg = 0f),
            living
        )
        val reposed = SpatialSpecReducer.reduce(
            exploded,
            SpatialAction.SnapToSurface(living)
        )
        assertTrue(reposed.isSurfaceLocked)
        assertTrue("re-posed view must fit the displayed exploded footprint", TableFitPlanner.fitsAt(reposed))
        val explodedRadius = hypot(
            reposed.surfaceOffsetXMeters.toDouble(),
            reposed.surfaceOffsetZMeters.toDouble()
        )
        val assembledRadius = hypot(
            assembledPlacement.offsetXMeters.toDouble(),
            assembledPlacement.offsetZMeters.toDouble()
        )
        assertTrue(
            "exploded re-pose must not reuse the smaller assembled placement " +
                "(exploded=$explodedRadius assembled=$assembledRadius)",
            explodedRadius < assembledRadius - 0.02
        )

        val slid = SpatialSpecReducer.reduce(
            reposed,
            SpatialAction.TranslateOnSurface(deltaXMeters = 0.001f, deltaZMeters = 0f)
        )
        assertEquals(
            "a 1 mm slide must not jump to the old hard clamp",
            reposed.surfaceOffsetXMeters + 0.001f,
            slid.surfaceOffsetXMeters,
            0.0002f
        )
        assertEquals(reposed.surfaceOffsetZMeters, slid.surfaceOffsetZMeters, 0.0005f)
        assertTrue(TableFitPlanner.fitsAt(slid))
    }

    @Test
    fun normalPlanRecentersWhenYawedViewOnlyOverflowsAtEdgeOffset() {
        val client = OfflineGeometryCopilotClient()
        val living = table(1.564f, 0.927f, contour = false)
        val base = seated(living, explode = 0f, yaw = -24f).copy(
            surfaceOffsetXMeters = 0f,
            surfaceOffsetZMeters = -0.30f,
            surfaceAutoPlaced = true
        )
        val response = client.evaluate(SpatialCopilotRequest.fromState(base, "diagnose case BETA"))
        val proposal = response.computedProposal!!
        val plan = proposal.roomPlan!!
        assertEquals(RoomPlanViewMode.NORMAL, plan.viewMode)
        assertTrue(plan.fits)
        assertFalse(plan.refused)
        assertTrue("actions=${proposal.actions} plan=${plan}", proposal.actions.any { it is SpatialAction.SetSurfaceOffset })
        val proposed = SpatialSpecReducer.reduce(
            base,
            SpatialAction.ProposeCopilotPlan(proposal, response.caseSpec!!, response.caseOverrides)
        )
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals("BETA", confirmed.activeGeometryCaseId)
        assertEquals(0f, confirmed.surfaceOffsetZMeters, 0.001f)
        assertTrue(TableFitPlanner.fitsAt(confirmed))
    }

    @Test
    fun projectedCornersIncludeYawForFitAndSlideAndShareBounds() {
        // Usable table is 0.50 x 0.40 m: the unrotated assembly fits, but yawed 90 degrees its
        // real depth becomes its ~0.47 m width, overflowing the usable depth.
        val surface = table(0.60f, 0.50f)
        val unrotated = seated(surface, yaw = 0f)
        val rotated = seated(surface, yaw = 90f)
        assertTrue(TableFitPlanner.fitsAt(unrotated))
        assertFalse("projected corners must include yaw", TableFitPlanner.fitsAt(rotated))
        val fit = TableFitPlanner.evaluate(rotated)!!
        assertFalse(fit.fits)

        val slid = SpatialSpecReducer.reduce(
            rotated,
            SpatialAction.TranslateOnSurface(deltaXMeters = 0.01f, deltaZMeters = 0f)
        )
        assertEquals(0f, slid.surfaceOffsetXMeters, 0.0001f)
        assertNotNull("an overflowing yawed slide must be refused", slid.tableFitRefusalMessage)
    }
}
