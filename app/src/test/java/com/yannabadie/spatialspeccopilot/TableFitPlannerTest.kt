package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableFitPlannerTest {

    private fun nativeTable(width: Float, depth: Float): DetectedHorizontalSurface =
        DetectedHorizontalSurface(
            surfaceId = "PICO-MESH-TESTTABLE",
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 0.542f,
            centerXMeters = 0.12f,
            centerZMeters = -0.414f,
            widthMeters = width,
            depthMeters = depth,
            anchorUuid = "test-table-0000-0000-000000000001",
            source = SurfaceSource.MESH_ANCHOR
        )

    @Test
    fun livingRoomCoffeeTable_fitsAssemblyAndRecommendsLimits() {
        val state = SpatialSpecState(
            detectedSurface = nativeTable(1.564f, 0.927f),
            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            explodeFactor = 0.45f
        )
        val fit = TableFitPlanner.evaluate(state)
        assertNotNull(fit)
        assertTrue(fit!!.fits)
        assertEquals(0f, fit.overflowXMeters, 0.0001f)
        assertEquals(0f, fit.overflowZMeters, 0.0001f)
        assertTrue(fit.recommendation.startsWith("FITS"))
        assertTrue((fit.maxFittingScale ?: 0f) >= 1.0f)
        assertTrue((fit.maxFittingExplodeFraction ?: 0f) >= 0.45f)
    }

    @Test
    fun tinyTableOverflowsAndReducerRefusesOversizedScaleOrExplode() {
        val small = nativeTable(0.75f, 0.56f)
        val locked = SpatialSpecState(
            detectedSurface = small,
            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            assemblyScale = 1.0f,
            explodeFactor = 0.0f
        )
        val fit = TableFitPlanner.evaluate(locked)!!
        assertTrue(fit.fits)
        val exploded = locked.copy(explodeFactor = 1.0f)
        val overflowFit = TableFitPlanner.evaluate(exploded)!!
        assertFalse(overflowFit.fits)
        assertTrue(overflowFit.overflowXMeters > 0f)
        assertTrue(overflowFit.recommendation.contains("OVERFLOW REFUSED"))

        val refusedScale = SpatialSpecReducer.reduce(locked, SpatialAction.SetAssemblyScale(1.65f))
        assertEquals(1.0f, refusedScale.assemblyScale, 0.0001f)
        assertTrue(refusedScale.copilotHeadline.contains("Refused") || refusedScale.copilotHeadline.contains("Exceed"))
        assertEquals(locked.revision, refusedScale.revision)

        val refusedExplode = SpatialSpecReducer.reduce(locked, SpatialAction.SetExplodeFactor(1.0f))
        assertEquals(0.0f, refusedExplode.explodeFactor, 0.0001f)
        assertEquals(locked.revision, refusedExplode.revision)

        val fitScale = SpatialSpecReducer.reduce(locked, SpatialAction.SetAssemblyScale(0.65f))
        assertTrue(TableFitPlanner.fitsAt(fitScale))
    }

    @Test
    fun referenceFallbackIsNotGovernedByNativeTableFit() {
        val floating = SpatialSpecState(assemblyScale = 1.65f, explodeFactor = 1.0f)
        assertEquals(null, TableFitPlanner.evaluate(floating))
        val scaled = SpatialSpecReducer.reduce(floating, SpatialAction.SetAssemblyScale(1.65f))
        assertEquals(1.65f, scaled.assemblyScale, 0.0001f)
    }

    @Test
    fun realOvalContourRefusesExplodedAssemblyCornersBeyondTable() {
        val cx = 0.12f
        val cz = -0.414f
        val contour = List(48) { index ->
            val angle = index.toDouble() / 48.0 * Math.PI * 2.0
            SurfaceContourPoint(
                cx + (kotlin.math.cos(angle) * 0.782).toFloat(),
                cz + (kotlin.math.sin(angle) * 0.4635).toFloat()
            )
        }
        val table = nativeTable(1.564f, 0.927f).copy(contourXZ = contour)
        val revBMax = SpatialSpecState(
            designVariant = DesignVariant.REV_B_MITIGATED,
            detectedSurface = table,
            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            assemblyScale = 1.65f,
            explodeFactor = 1.0f,
            turntableYawDeg = 0f,
            turntablePitchDeg = 0f
        )
        val fit = TableFitPlanner.evaluate(revBMax)!!
        assertFalse(fit.fits)
        assertTrue(fit.contourOverflowMeters > 0f)
        assertTrue(fit.recommendation.contains("OVERFLOW REFUSED"))
        assertTrue(fit.recommendation.contains("contour"))
        assertFalse(TableFitPlanner.fitsAt(revBMax))

        val revAMax = revBMax.copy(designVariant = DesignVariant.REV_A_BASELINE)
        assertTrue(TableFitPlanner.evaluate(revAMax)!!.fits)
    }
}
