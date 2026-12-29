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

class AdversarialReviewRegressionTest {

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
    fun notSeatedBadgeIsAmberAndTableFitIsHiddenUntilLocked() {
        val detected = table()
        val floatingDetected = SpatialSpecState(
            detectedSurface = detected,
            surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
            surfaceCapabilities = caps()
        )
        assertTrue(floatingDetected.surfaceBadgeLabel.contains("NOT SEATED"))
        assertNull(TableFitPlanner.evaluate(floatingDetected))
        val locked = seatedState()
        assertTrue(locked.surfaceBadgeLabel.contains("PICO MESH"))
        assertEquals("EMULATOR_SIMULATED", locked.surfaceProvenance)
        assertNotNull(locked.surfaceSimulatedNotice)
        assertTrue(locked.liveClearances.avnCore.status == ConstraintStatus.WARNING)
    }

    @Test
    fun resetKeepsNativeSeatAndSurfaceLostInvalidatesDetectedTable() {
        val seated = seatedState()
        val reset = SpatialSpecReducer.reduce(seated, SpatialAction.ResetWorkspace)
        assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, reset.surfacePlacementMode)
        assertTrue(reset.detectedSurface.isDetected)
        assertEquals("TABLE_READY", reset.surfaceDiscoveryState.name)

        val lost = SpatialSpecReducer.reduce(seated, SpatialAction.SurfaceLost)
        assertFalse(lost.detectedSurface.isDetected)
        assertEquals(SurfacePlacementMode.FLOATING_STAGE, lost.surfacePlacementMode)
        assertEquals(SurfaceDiscoveryState.TABLE_LOST, lost.surfaceDiscoveryState)
        assertTrue(lost.surfaceBadgeLabel.contains("TABLE LOST"))
        assertTrue(lost.surfaceCandidates.isEmpty())
        assertEquals("Table lost · press Rescan", lost.copilotHeadline)

        val floating = SpatialSpecState()
        val resetFloating = SpatialSpecReducer.reduce(floating, SpatialAction.ResetWorkspace)
        assertEquals(SurfacePlacementMode.FLOATING_STAGE, resetFloating.surfacePlacementMode)
    }


    @Test
    fun activeCaseDrivesLiveMarginsPinsHeaderAndExportAndVariantClearsIt() {
        val client = OfflineGeometryCopilotClient()
        val base = seatedState()
        val response = client.evaluate(SpatialCopilotRequest.fromState(base, "diagnose case ALPHA"))
        val proposal = response.computedProposal!!
        var state = SpatialSpecReducer.reduce(
            base,
            SpatialAction.ProposeCopilotPlan(
                proposal = proposal,
                caseSpec = response.caseSpec!!,
                overrides = response.caseOverrides
            )
        )
        state = SpatialSpecReducer.reduce(state, SpatialAction.ConfirmCopilotProposal)
        assertEquals("ALPHA", state.activeGeometryCaseId)
        assertEquals(DesignVariant.REV_A_BASELINE, state.designVariant)
        val r1 = proposal.diagnosis!!.findings.first { it.ruleId == "R1" }
        val r2 = proposal.diagnosis!!.findings.first { it.ruleId == "R2" }
        assertEquals(r1.measuredGapMm, state.liveClearances.avnCore.measuredGapMm, 0.05f)
        assertEquals(r1.marginMm, state.liveClearances.avnCore.marginMm, 0.05f)
        assertEquals(r2.marginMm, state.liveClearances.optAvn.marginMm, 0.05f)
        val avnPin = state.measurementPins.first { it.id == "PIN-AVN-01" }
        val optPin = state.measurementPins.first { it.id == "PIN-OPT-01" }
        assertEquals(r1.marginMm, avnPin.marginMm, 0.05f)
        assertEquals(r2.marginMm, optPin.marginMm, 0.05f)
        assertEquals(-30.5f, state.liveClearances.avnCore.marginMm, 0.05f)
        val summary = state.auditSummary
        assertEquals(2, summary.warningParts)
        assertEquals(3, summary.passingParts)

        val exporter = EngineeringSignOffExporter()
        val brief = exporter.generateBrief(state)
        assertEquals("ALPHA", brief.spatialState.activeGeometryCaseId)
        assertEquals(-30.5f, brief.spatialState.avnCoreMarginMm, 0.05f)
        assertEquals("EMULATOR_SIMULATED", brief.spatialState.surfaceProvenance)
        val exportedJson = exporter.formatPrettyJson(brief)
        assertTrue(exportedJson.contains("\"surfaceSimulated\": true"))
        assertTrue(exportedJson.contains("\"activeGeometryCaseId\": \"ALPHA\""))

        // Manual AVN move updates live margins, pins and the export from the same engine.
        val moved = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ManuallyMoveAvionics(0.030f, -0.020f)
        )
        assertEquals(-60.5f, moved.liveClearances.avnCore.marginMm, 0.1f)
        assertEquals(-5.0f, moved.liveClearances.optAvn.marginMm, 0.1f)
        assertEquals(
            moved.liveClearances.avnCore.marginMm,
            moved.measurementPins.first { it.id == "PIN-AVN-01" }.marginMm,
            0.05f
        )
        val movedBrief = EngineeringSignOffExporter().generateBrief(moved)
        assertEquals(moved.liveClearances.avnCore.marginMm, movedBrief.spatialState.avnCoreMarginMm, 0.05f)

        // Switching variant clears the active case and live margins follow Rev B.
        val revB = SpatialSpecReducer.reduce(state, SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED))
        assertNull(revB.activeGeometryCaseId)
        assertNull(revB.pendingProposal)
        assertTrue(revB.caseOverrides.isEmpty())
        assertEquals(31.5f, revB.liveClearances.avnCore.marginMm, 0.1f)
        assertEquals(30.0f, revB.liveClearances.optAvn.marginMm, 0.1f)
        val revPins = revB.measurementPins
        assertEquals(31.5f, revPins.first { it.id == "PIN-AVN-01" }.marginMm, 0.1f)
    }

    @Test
    fun tableFitMaximaRespectContourAndSlidingOutsideIsRefused() {
        val contour = contourFor(0.12f, -0.416f, 1.564f * 0.5f, 0.927f * 0.5f)
        val table = table(contour = true)
        val revBMax = SpatialSpecState(
            designVariant = DesignVariant.REV_B_MITIGATED,
            detectedSurface = table,
            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
            assemblyScale = 1.65f,
            explodeFactor = 1f
        )
        val fit = TableFitPlanner.evaluate(revBMax)!!
        assertFalse(fit.fits)
        assertTrue(
            "maxScale=${fit.maxFittingScale} maxExplode=${fit.maxFittingExplodeFraction}",
            (fit.maxFittingScale ?: 0f) < 1.65f || (fit.maxFittingExplodeFraction ?: 1f) < 1f
        )
        assertTrue(fit.recommendation.contains("reduce to", ignoreCase = true) ||
            fit.recommendation.contains("re-center", ignoreCase = true))

        val slider = SpatialSpecState(
            designVariant = DesignVariant.REV_B_MITIGATED,
            detectedSurface = table,
            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
            assemblyScale = 1.65f,
            explodeFactor = 1f
        )
        val refusedSlide = SpatialSpecReducer.reduce(
            slider,
            SpatialAction.TranslateOnSurface(deltaXMeters = 0.24f, deltaZMeters = 0.0f)
        )
        assertEquals(0f, refusedSlide.surfaceOffsetXMeters, 0.001f)
        assertNotNull(refusedSlide.tableFitRefusalMessage)
        val allowedSlide = SpatialSpecReducer.reduce(
            slider.copy(designVariant = DesignVariant.REV_A_BASELINE, assemblyScale = 1.0f, explodeFactor = 0f),
            SpatialAction.TranslateOnSurface(deltaXMeters = 0.18f, deltaZMeters = 0.0f)
        )
        assertEquals(0.18f, allowedSlide.surfaceOffsetXMeters, 0.02f)
    }

}
