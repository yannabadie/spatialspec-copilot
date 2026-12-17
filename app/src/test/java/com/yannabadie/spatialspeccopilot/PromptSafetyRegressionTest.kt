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

class PromptSafetyRegressionTest {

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
    fun r1R2ThresholdKeysParseDigitsAndOutOfBoundsNeverProduceInfinity() {
        val client = OfflineGeometryCopilotClient()
        val base = SpatialSpecState()
        val thresholds = client.evaluate(
            SpatialCopilotRequest.fromState(
                base,
                "diagnose case CUSTOM required_r1_mm=31.0 required_r2_mm=27.0"
            )
        )
        val findings = thresholds.computedProposal?.diagnosis?.findings.orEmpty()
        assertEquals(31.0f, findings.first { it.ruleId == "R1" }.requiredMm, 0.01f)
        assertEquals(27.0f, findings.first { it.ruleId == "R2" }.requiredMm, 0.01f)

        val stepped = client.evaluate(
            SpatialCopilotRequest.fromState(
                base,
                "diagnose case CUSTOM step key=required_r1_mm delta_mm=1"
            )
        )
        assertEquals(
            31.0f,
            stepped.computedProposal?.diagnosis?.findings?.first { it.ruleId == "R1" }?.requiredMm ?: 0f,
            0.01f
        )

        val huge = "9".repeat(60)
        val extreme = client.evaluate(
            SpatialCopilotRequest.fromState(
                base,
                "diagnose case CUSTOM avn_dx_mm=$huge required_r1_mm=-10"
            )
        )
        assertTrue(extreme.unrecognized)
        assertTrue(extreme.actions.isEmpty())
        assertNull(extreme.computedProposal)
        assertTrue(extreme.headline.contains("out of bounds", ignoreCase = true))
        assertFalse(extreme.rationale.contains("Infinity"))
        assertTrue(extreme.rationale.contains("avn_dx_mm"))

        val stepOverflow = client.evaluate(
            SpatialCopilotRequest.fromState(
                base,
                "diagnose case CUSTOM required_r1_mm=200 step key=required_r1_mm delta_mm=1"
            )
        )
        assertTrue(stepOverflow.unrecognized)
        assertTrue(stepOverflow.headline.contains("out of bounds", ignoreCase = true))
    }

    @Test
    fun negationsAndUnknownCasesDoNotExecute() {
        val client = OfflineGeometryCopilotClient()
        val base = SpatialSpecState()
        listOf(
            "not reset",
            "No reset please",
            "diagnose case ALPHA not BETA",
            "diagnose the weather",
            "diagnose case GAMMA"
        ).forEach { prompt ->
            val response = client.evaluate(SpatialCopilotRequest.fromState(base, prompt))
            assertTrue("prompt=$prompt headline=${response.headline}", response.unrecognized)
            assertTrue("prompt=$prompt actions=${response.actions}", response.actions.isEmpty())
        }
        val valid = client.evaluate(SpatialCopilotRequest.fromState(base, "diagnose case ALPHA"))
        assertFalse(valid.unrecognized)
        assertEquals("ALPHA", valid.computedProposal?.caseId)
    }


    @Test
    fun concurrentSurfaceProbesAreSerializedByController() = runBlocking {
        var active = 0
        var maxActive = 0
        var started = 0
        val provider = SpatialSurfaceProvider {
            active++
            started++
            maxActive = maxOf(maxActive, active)
            delay(80)
            active--
            SurfaceDetectionOutcome(
                capabilities = caps(),
                surface = SceneSurfaceCatalog.referenceFallbackTabletop,
                usedEmulatorFallback = true,
                diagnostic = "FAKE"
            )
        }
        val controller = SceneSurfacePlacementController(provider)
        val results = (1..2).map { async { controller.resolveHorizontalSurface() } }.awaitAll()
        assertEquals(2, results.size)
        assertEquals(2, started)
        assertEquals(1, maxActive)
    }
}
