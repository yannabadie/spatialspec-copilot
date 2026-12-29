package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SectionPartState
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SchematicSectionRegressionTest {
    private fun museumTable(): DetectedHorizontalSurface {
        val cx = 0.12f
        val cz = -0.416f
        val contour = List(32) { index ->
            val angle = index.toDouble() / 32.0 * Math.PI * 2.0
            SurfaceContourPoint(
                cx + (kotlin.math.cos(angle) * 0.4975f).toFloat(),
                cz + (kotlin.math.sin(angle) * 0.4975f).toFloat()
            )
        }
        return DetectedHorizontalSurface(
            surfaceId = "PICO-MESH-MUSEUM-C3",
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 1.565f,
            centerXMeters = cx,
            centerZMeters = cz,
            widthMeters = 0.995f,
            depthMeters = 0.995f,
            anchorUuid = "c3-museum-anchor",
            source = SurfaceSource.MESH_ANCHOR,
            contourXZ = contour
        )
    }

    private fun state(scale: Float = 1.65f) = SpatialSpecState(
        designVariant = DesignVariant.REV_A_BASELINE,
        detectedSurface = museumTable(),
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
        surfaceCandidates = listOf(museumTable()),
        selectedSurfaceCandidateId = "PICO-MESH-MUSEUM-C3",
        assemblyScale = scale,
        explodeFactor = 0f
    )

    @Test
    fun sectionOverflowWordingSaysExplodedPreviewOverUsableWidthAndSchematicCut() {
        val client = OfflineGeometryCopilotClient()
        val response = client.evaluate(SpatialCopilotRequest.fromState(state(), "diagnose case ALPHA"))
        val plan = response.computedProposal!!.roomPlan!!
        assertEquals(RoomPlanViewMode.SECTION, plan.viewMode)
        assertTrue(
            "summary=${plan.summaryLine}",
            Regex("\\d+% requested explode · \\d+ cm past the usable edge → schematic section cut")
                .containsMatchIn(plan.summaryLine)
        )
        assertTrue("summary=${plan.summaryLine}", plan.summaryLine.contains("62% requested explode"))
        assertTrue("summary=${plan.summaryLine}", plan.summaryLine.contains("past the"))
        assertTrue("summary=${plan.summaryLine}", plan.summaryLine.contains("schematic section cut"))
        assertFalse(plan.summaryLine.contains("usable width"))
    }

    @Test
    fun autoSectionStartsAt160AndNotAt159() {
        val at159 = SpatialSpecReducer.reduce(
            state(scale = 1.0f),
            SpatialAction.SetAssemblyScale(1.59f)
        )
        assertFalse("1.59x must stay below the automatic preview threshold", at159.sectionCutEnabled)
        assertTrue(TableFitPlanner.fitsAt(at159))

        val at160 = SpatialSpecReducer.reduce(
            state(scale = 1.0f),
            SpatialAction.SetAssemblyScale(1.60f)
        )
        assertTrue("1.60x must engage the 62% exploded preview section", at160.sectionCutEnabled)
        assertEquals(RoomPlanViewMode.SECTION, at160.lastAppliedRoomPlan?.viewMode)
    }

    @Test
    fun sectionAfterIsolationUsesRecentredDisplayedPosition() {
        val base = SpatialSpecState(
            designVariant = DesignVariant.REV_A_BASELINE,
            isolatedPartIds = listOf(PartId.AVIONICS_BAY),
            sectionCutEnabled = true,
            sectionAxis = SectionAxis.Y_AXIAL
        )
        val displayY = base.displayOffsetFor(PartId.AVIONICS_BAY).y
        val depth = ((displayY - SpatialSpecState.SECTION_MIN_METERS) /
            (SpatialSpecState.SECTION_MAX_METERS - SpatialSpecState.SECTION_MIN_METERS))
            .coerceIn(0f, 1f)
        val cut = base.copy(sectionDepth = depth)
        val slice = cut.sectionSliceFor(PartId.AVIONICS_BAY)
        assertEquals(SectionPartState.SLICED, slice.state)
        assertTrue(slice.visible)
        assertEquals(0.5f, slice.scaleFraction, 0.03f)
    }
}
