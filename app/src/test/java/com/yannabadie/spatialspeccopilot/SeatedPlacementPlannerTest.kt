package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.SeatedPlacementPlanner
import com.yannabadie.spatialspeccopilot.model.LookDownGuidePolicy
import com.yannabadie.spatialspeccopilot.model.AvionicsGrabPolicy
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeatedPlacementPlannerTest {

    private fun ovalLivingTable(): DetectedHorizontalSurface {
        val cx = 0.12f
        val cz = -0.414f
        val contour = List(48) { index ->
            val angle = index.toDouble() / 48.0 * Math.PI * 2.0
            SurfaceContourPoint(
                cx + (kotlin.math.cos(angle) * 0.782).toFloat(),
                cz + (kotlin.math.sin(angle) * 0.4635).toFloat()
            )
        }
        return DetectedHorizontalSurface(
            surfaceId = "PICO-MESH-LIVING",
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 0.542f,
            centerXMeters = cx,
            centerZMeters = cz,
            widthMeters = 1.564f,
            depthMeters = 0.927f,
            anchorUuid = "living-anchor",
            source = SurfaceSource.MESH_ANCHOR,
            contourXZ = contour
        )
    }

    @Test
    fun closeCoffeeTablePlacesAssemblyFurtherFromViewerInsideRealContour() {
        val table = ovalLivingTable()
        val viewerX = 0f
        val viewerZ = -0.256f
        val footprintWidth = 0.4705f
        val footprintDepth = 0.20f
        val placement = SeatedPlacementPlanner.inViewOffset(
            surface = table,
            viewerX = viewerX,
            viewerZ = viewerZ,
            footprintWidthMeters = footprintWidth,
            footprintDepthMeters = footprintDepth,
            poseAvailable = true
        )
        assertFalse(placement.snappedToCenter)
        assertTrue("expected the model pushed away from the viewer", placement.offsetZMeters < -0.05f)
        val centerDistance = hypot(
            (table.centerXMeters - viewerX).toDouble(),
            (table.centerZMeters - viewerZ).toDouble()
        )
        val placedDistance = hypot(
            (table.centerXMeters + placement.offsetXMeters - viewerX).toDouble(),
            (table.centerZMeters + placement.offsetZMeters - viewerZ).toDouble()
        )
        assertTrue(placedDistance > centerDistance + 0.10)
        val angleAtCenter = LookDownGuidePolicy.downAngleDegrees(
            eyeHeightMeters = 1.65f,
            tableTopY = 0.542f,
            viewerXMeters = viewerX,
            viewerZMeters = viewerZ,
            tableCenterXMeters = table.centerXMeters,
            tableCenterZMeters = table.centerZMeters
        )
        val anglePlaced = LookDownGuidePolicy.downAngleDegrees(
            eyeHeightMeters = 1.65f,
            tableTopY = 0.542f,
            viewerXMeters = viewerX,
            viewerZMeters = viewerZ,
            tableCenterXMeters = table.centerXMeters + placement.offsetXMeters,
            tableCenterZMeters = table.centerZMeters + placement.offsetZMeters
        )
        assertTrue(anglePlaced < angleAtCenter - 4f)
        assertTrue(
            TableFitPlanner.contourOverflowMeters(
                surface = table,
                offsetX = placement.offsetXMeters,
                offsetZ = placement.offsetZMeters,
                footprintWidthMeters = footprintWidth,
                footprintDepthMeters = footprintDepth
            ) <= 0.0005f
        )
        val seated = SpatialSpecState(
            detectedSurface = table,
            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            surfaceOffsetXMeters = placement.offsetXMeters,
            surfaceOffsetZMeters = placement.offsetZMeters,
            surfaceSnappedToCenter = placement.snappedToCenter
        )
        assertTrue(TableFitPlanner.fitsAt(seated))
    }

    @Test
    fun farTableOrMissingPoseKeepsAssemblyAtTableCentre() {
        val table = ovalLivingTable()
        val missingPose = SeatedPlacementPlanner.inViewOffset(
            surface = table,
            viewerX = 0f,
            viewerZ = -0.256f,
            footprintWidthMeters = 0.4705f,
            footprintDepthMeters = 0.20f,
            poseAvailable = false
        )
        assertTrue(missingPose.snappedToCenter)
        assertEquals(0f, missingPose.offsetXMeters, 0.0001f)
        assertEquals(0f, missingPose.offsetZMeters, 0.0001f)
        val farViewer = SeatedPlacementPlanner.inViewOffset(
            surface = table,
            viewerX = 0f,
            viewerZ = 2.5f,
            footprintWidthMeters = 0.4705f,
            footprintDepthMeters = 0.20f,
            poseAvailable = true
        )
        assertTrue(farViewer.snappedToCenter)
        assertEquals(0f, farViewer.offsetZMeters, 0.0001f)
    }

    @Test
    fun snapUsesInViewPlacementOnlyWhenViewerPoseIsAvailable() {
        val table = ovalLivingTable()
        val noPoseState = SpatialSpecState(
            detectedSurface = table,
            surfaceViewerX = 0f,
            surfaceViewerZ = -0.256f,
            surfaceViewerPoseAvailable = false
        )
        val centered = SpatialSpecReducer.reduce(noPoseState, SpatialAction.SnapToSurface())
        assertTrue(centered.surfaceSnappedToCenter)
        assertEquals(0f, centered.surfaceOffsetZMeters, 0.0001f)

        val poseState = noPoseState.copy(surfaceViewerPoseAvailable = true)
        val placed = SpatialSpecReducer.reduce(poseState, SpatialAction.SnapToSurface())
        assertFalse(placed.surfaceSnappedToCenter)
        assertTrue(placed.surfaceOffsetZMeters < -0.05f)
        assertTrue(TableFitPlanner.fitsAt(placed))
    }

    @Test
    fun autoPlacementLeavesRoomForTwelveAvionicsOneMillimetreSteps() {
        val table = ovalLivingTable()
        val poseState = SpatialSpecState(
            detectedSurface = table,
            surfaceViewerX = 0f,
            surfaceViewerZ = -0.256f,
            surfaceViewerPoseAvailable = true
        )
        var placed = SpatialSpecReducer.reduce(poseState, SpatialAction.SnapToSurface())
        assertFalse(placed.surfaceSnappedToCenter)
        repeat(12) {
            placed = SpatialSpecReducer.reduce(placed, AvionicsGrabPolicy.stepAvionicsX(-1))
        }
        assertEquals(-0.012f, placed.manualAvionicsOffsetXMeters, 0.0001f)
        assertTrue(placed.liveClearances.avnCore.marginMm > 1.0f)
        assertTrue(TableFitPlanner.fitsAt(placed))
    }
}
