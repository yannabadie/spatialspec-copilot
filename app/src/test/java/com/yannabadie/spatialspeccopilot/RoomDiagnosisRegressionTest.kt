package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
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
import java.util.Locale
import kotlin.math.abs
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
        val mediumState = seatedState(table = table(width = 0.72f, depth = 0.56f, contour = false))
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

        // Synthetic undersized fixture (below the 0.30 x 0.22 m TABLE detection minimum).
        val tiny = table(width = 0.15f, depth = 0.15f)
        val tinyState = seatedState(table = tiny)
        val tinyResponse = client.evaluate(SpatialCopilotRequest.fromState(tinyState, "diagnose case ALPHA"))
        val refusedProposal = tinyResponse.computedProposal!!
        assertTrue(refusedProposal.roomPlan!!.refused)
        assertTrue(refusedProposal.roomPlan!!.overrunMeters > 0f)
        assertEquals(DiagnosisStatus.INFEASIBLE, refusedProposal.status)
        assertTrue(refusedProposal.actions.isEmpty())
        assertTrue(refusedProposal.roomPlan!!.summaryLine.contains("ROOM OVERFLOW REFUSED"))
        assertTrue(refusedProposal.roomPlan!!.summaryLine.contains(" cm past the usable edge at "))
        // The view asked for first, then the smallest one. Without a contour, half the usable table is 2.5 cm on each side.
        val bareState = seatedState(table = table(width = 0.15f, depth = 0.15f, contour = false))
        val bareResponse = client.evaluate(SpatialCopilotRequest.fromState(bareState, "diagnose case ALPHA"))
        fun pastCm(explode: Float, scale: Float) = TableFitPlanner.projectedFootprint(
            caseSpec = bareResponse.caseSpec!!, yawDeg = bareState.turntableYawDeg, explodeFraction = explode, scale = scale,
            pitchDeg = bareState.turntablePitchDeg
        ).corners.maxOf { (x, z) -> maxOf(abs(x), abs(z)) } * 100f - 2.5f
        assertEquals(
            String.format(
                Locale.US, "What this room changed · ROOM OVERFLOW REFUSED: TABLE 0.15 × 0.15 m, %.0f cm past the usable edge at 1.00x / 62%% " +
                    "(still %.0f cm past the usable edge at 0.65x / 0%%).", pastCm(0.62f, 1f), pastCm(0f, 0.65f)
            ),
            bareResponse.computedProposal!!.roomPlan!!.summaryLine
        )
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
            val state = seatedState(table = table(width = 0.72f, depth = 0.56f, contour = withContour))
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
        // Synthetic undersized fixture (below the 0.30 x 0.22 m TABLE detection minimum).
        val state = seatedState(table = table(width = 0.15f, depth = 0.15f, contour = true))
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

        val medium = seatedState(table = table(width = 0.72f, depth = 0.56f, contour = true))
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
        assertNotNull(receipt.roomPlanApplied)
        assertEquals(mediumProposal.roomPlan!!.plannedScale, receipt.roomPlanApplied!!.plannedScale, 0.001f)
        val json = EngineeringSignOffExporter().formatPrettyJson(receipt)
        assertTrue(json.contains("\"roomPlan\"") || json.contains("\"roomPlan\""))
        assertTrue(json.contains("\"plannedScale\""))
        assertTrue(json.contains("\"overrunCentimeters\""))

        val tinyResponse = client.evaluate(SpatialCopilotRequest.fromState(
            seatedState(table = table(width = 0.15f, depth = 0.15f, contour = true)),
            "diagnose case ALPHA"
        ))
        assertEquals(com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone.RED, tinyResponse.computedProposal!!.roomPlan.contourTone())
    }

    @Test
    fun museumRoundTableAt165SwitchesToSectionCutWithoutShrinkingScale() {
        val museumTable = table(width = 0.995f, depth = 0.995f, contour = true).copy(
            elevationYMeters = 1.565f,
            surfaceId = "PICO-MESH-MUSEUM"
        )
        val state = seatedState(table = museumTable).copy(
            assemblyScale = 1.65f,
            explodeFactor = 0f
        )
        val client = OfflineGeometryCopilotClient()
        val response = client.evaluate(SpatialCopilotRequest.fromState(state, "diagnose case ALPHA"))
        val proposal = response.computedProposal!!
        val plan = proposal.roomPlan!!
        assertEquals(RoomPlanViewMode.SECTION, plan.viewMode)
        assertEquals(1.65f, plan.plannedScale, 0.001f)
        assertEquals(0f, plan.plannedExplodeFraction, 0.001f)
        assertTrue(plan.fits)
        assertFalse(plan.refused)
        assertTrue("overrun=${plan.overrunMeters}", plan.overrunMeters > 0.08f)
        assertTrue(plan.summaryLine, plan.summaryLine.contains("1.65×"))
        assertTrue(plan.summaryLine, plan.summaryLine.contains("section cut"))
        assertEquals(RoomPlanContourTone.AMBER, plan.contourTone())
        assertEquals(DiagnosisStatus.CANDIDATE, proposal.status)
        assertTrue(proposal.actions.any { it is SpatialAction.SetSectionCut && it.enabled })
        assertTrue(
            proposal.actions.filterIsInstance<SpatialAction.SetExplodeFactor>().all { it.factor < 0.001f }
        )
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
        assertEquals(1.65f, confirmed.assemblyScale, 0.001f)
        assertEquals(0f, confirmed.explodeFactor, 0.001f)
        assertTrue(confirmed.sectionCutEnabled)
        assertTrue(confirmed.isolatedPartIds.isEmpty())
        assertTrue(TableFitPlanner.fitsAt(confirmed))
        assertEquals(RoomPlanViewMode.SECTION, confirmed.displayedRoomPlan!!.viewMode)
    }

    @Test
    fun bedsideRoundTableIsolatesConflictPairAt065OnCaseGeometry() {
        val bedside = table(width = 0.318f, depth = 0.318f, contour = true).copy(
            elevationYMeters = 0.743f,
            surfaceId = "PICO-MESH-BEDSIDE"
        )
        val state = seatedState(table = bedside)
        val client = OfflineGeometryCopilotClient()
        val response = client.evaluate(SpatialCopilotRequest.fromState(state, "diagnose case ALPHA"))
        val proposal = response.computedProposal!!
        val plan = proposal.roomPlan!!
        assertEquals(RoomPlanViewMode.ISOLATE, plan.viewMode)
        // C2: ALPHA moves AVN to -0.140 m, so the AVN+CORE pair is 0.2805 m wide and fits
        // the 0.318 m round table at 0.65x; the planner must use these case boxes, not nominal.
        assertEquals(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD), plan.isolatedPartIds)
        assertEquals(0.65f, plan.plannedScale, 0.001f)
        assertEquals(0f, plan.plannedExplodeFraction, 0.001f)
        assertTrue(plan.fits)
        assertFalse(plan.refused)
        assertEquals(RoomPlanContourTone.RED, plan.contourTone())
        assertTrue(plan.summaryLine, plan.summaryLine.contains("32 cm table"))
        assertTrue(plan.summaryLine, plan.summaryLine.contains("avionics bay + core manifold, 0.65x"))
        assertFalse(plan.summaryLine, plan.summaryLine.contains("true size"))
        assertEquals(DiagnosisStatus.CANDIDATE, proposal.status)
        assertTrue(
            proposal.actions.any {
                it == SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD))
            }
        )
        assertTrue(proposal.actions.any { it == SpatialAction.SetSectionCut(false) })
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
        assertEquals(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD), confirmed.isolatedPartIds)
        assertEquals(PartId.AVIONICS_BAY, confirmed.selectedPartId)
        assertEquals(0f, confirmed.explodeFactor, 0.001f)
        assertEquals(0.65f, confirmed.assemblyScale, 0.001f)
        assertFalse(confirmed.sectionCutEnabled)
        assertTrue(TableFitPlanner.fitsAt(confirmed))
        assertEquals(RoomPlanViewMode.ISOLATE, confirmed.displayedRoomPlan!!.viewMode)
        val avnOffset = confirmed.displayOffsetFor(PartId.AVIONICS_BAY)
        val coreOffset = confirmed.displayOffsetFor(PartId.CORE_MANIFOLD)
        assertEquals(-0.06975f, avnOffset.x, 0.002f)
        assertEquals(0.07025f, coreOffset.x, 0.002f)
        assertEquals(-0.057f, avnOffset.y, 0.002f)
        assertEquals(-0.077f, coreOffset.y, 0.002f)
        val json = EngineeringSignOffExporter().formatPrettyJson(
            EngineeringSignOffExporter().generateBrief(confirmed)
        )
        assertTrue(json.contains("\"viewMode\": \"ISOLATE\""))
        assertTrue(json.contains("\"isolatedParts\": [\"AVIONICS_BAY\", \"CORE_MANIFOLD\"]"))
    }

    @Test
    fun isolatedBedsidePartRefusesTranslationAndKeepsPivotAndExportCoherent() {
        val bedside = table(width = 0.318f, depth = 0.318f, contour = true).copy(
            elevationYMeters = 0.743f,
            surfaceId = "PICO-MESH-BEDSIDE-SLIDE"
        )
        val state = seatedState(table = bedside)
        val client = OfflineGeometryCopilotClient()
        val response = client.evaluate(SpatialCopilotRequest.fromState(state, "diagnose case ALPHA"))
        val proposed = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ProposeCopilotPlan(
                proposal = response.computedProposal!!,
                caseSpec = response.caseSpec!!,
                overrides = response.caseOverrides
            )
        )
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD), confirmed.isolatedPartIds)
        val pivotBefore = confirmed.effectivePivotMeters
        val exporter = EngineeringSignOffExporter { "2026-12-18T20:00:00Z" }
        val exportBefore = exporter.generateBrief(confirmed)

        val slid = SpatialSpecReducer.reduce(
            confirmed,
            SpatialAction.TranslateOnSurface(deltaXMeters = 0.20f, deltaZMeters = 0f)
        )
        assertEquals("surface offset X must stay locked", 0f, slid.surfaceOffsetXMeters, 0.0001f)
        assertEquals("surface offset Z must stay locked", 0f, slid.surfaceOffsetZMeters, 0.0001f)
        val pivotAfter = slid.effectivePivotMeters
        assertEquals(pivotBefore.x, pivotAfter.x, 0.0001f)
        assertEquals(pivotBefore.y, pivotAfter.y, 0.0001f)
        assertEquals(pivotBefore.z, pivotAfter.z, 0.0001f)
        val refusal = slid.tableFitRefusalMessage
        assertNotNull("a refused isolation slide must explain itself", refusal)
        assertTrue("refusal=$refusal", refusal!!.contains("locked", ignoreCase = true))
        assertTrue("refusal=$refusal", refusal.contains("isolat", ignoreCase = true))
        assertEquals(RoomPlanViewMode.ISOLATE, slid.displayedRoomPlan?.viewMode)
        assertEquals(
            listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD),
            slid.displayedRoomPlan?.isolatedPartIds
        )

        val exportAfter = exporter.generateBrief(slid)
        assertEquals(exportBefore.spatialState, exportAfter.spatialState)
        assertEquals(exportBefore.roomPlanApplied, exportAfter.roomPlanApplied)
        assertEquals(exportBefore.appliedMutations, exportAfter.appliedMutations)
        val json = EngineeringSignOffExporter { "2026-12-18T20:00:00Z" }.formatPrettyJson(exportAfter)
        assertTrue(json.contains("\"viewMode\": \"ISOLATE\""))
        assertTrue(json.contains("\"isolatedParts\": [\"AVIONICS_BAY\", \"CORE_MANIFOLD\"]"))
        assertEquals(0f, exportAfter.spatialState.surfaceOffsetXMeters, 0.0001f)
        assertEquals(0f, exportAfter.spatialState.surfaceOffsetZMeters, 0.0001f)
        assertTrue(json.contains("\"offsetXMeters\": 0.000"))
        assertTrue(json.contains("\"offsetZMeters\": 0.000"))
    }

    @Test
    fun fixedOldOffsetSalonPlanCase() {
        val realContour = listOf(
            -0.6613929f to -0.6665172f, -0.65765405f to -0.72465867f, -0.61366844f to -0.83760005f,
            -0.5235591f to -0.9402383f, -0.46254158f to -0.9858025f, -0.31464338f to -1.06111f,
            -0.13938689f to -1.1119757f, -0.044891596f to -1.1271751f, 0.15039682f to -1.1359122f,
            0.3438095f to -1.1154971f, 0.43598676f to -1.0946889f, 0.60403347f to -1.0335102f,
            0.6775503f to -0.9939303f, 0.7419964f to -0.9494441f, 0.840592f to -0.8481609f,
            0.89366996f to -0.73598593f, 0.8987634f to -0.61970824f, 0.882774f to -0.56238264f,
            0.8205453f to -0.4600088f, 0.8037933f to -0.4405052f, 0.7646673f to -0.4041292f,
            0.63404226f to -0.31828254f, 0.55575264f to -0.2832567f, 0.4708879f to -0.25452918f,
            0.2860005f to -0.2171914f, 0.09072733f to -0.20891422f, -0.006999016f to -0.21505636f,
            -0.1948762f to -0.24967808f, -0.3629229f to -0.31085628f, -0.43613982f to -0.3502614f,
            -0.5555208f to -0.44377154f, -0.632087f to -0.55139273f
        ).map { (x, z) -> SurfaceContourPoint(x, z) }
        val living = table(width = 1.5638965f, depth = 0.9273446f, cx = 0.12055534f, cz = -0.6722399f, contour = false)
            .copy(
                surfaceId = "PICO-MESH-LIVING-REAL",
                contourXZ = realContour
            )
        val state = seatedState(table = living).copy(
            surfaceOffsetXMeters = 0.071f,
            surfaceOffsetZMeters = -0.245f,
            surfaceSnappedToCenter = false,
            surfaceAutoPlaced = true,
            surfaceViewerPoseAvailable = true,
            surfaceViewerX = 0f,
            surfaceViewerZ = -0.256f
        )
        val client = OfflineGeometryCopilotClient()
        val alphaResponse = client.evaluate(SpatialCopilotRequest.fromState(state, "diagnose case ALPHA"))
        val alphaPlan = alphaResponse.computedProposal!!.roomPlan!!
        assertEquals(0.6245f, alphaPlan.requestedExplodeFraction, 0.002f)
        // C4 projects the real view corners including the ALPHA target yaw (-24°); on this
        // contour/offset the requested 62% now fits.
        assertEquals(0.6245f, alphaPlan.plannedExplodeFraction, 0.01f)
        assertFalse(alphaPlan.changedExplode)
        val alphaConfirmed = SpatialSpecReducer.reduce(
            SpatialSpecReducer.reduce(
                state,
                SpatialAction.ProposeCopilotPlan(alphaResponse.computedProposal!!, alphaResponse.caseSpec!!, alphaResponse.caseOverrides)
            ),
            SpatialAction.ConfirmCopilotProposal
        )
        assertEquals(0.6245f, alphaConfirmed.explodeFactor, 0.01f)
        assertTrue(TableFitPlanner.fitsAt(alphaConfirmed))

        val betaResponse = client.evaluate(SpatialCopilotRequest.fromState(alphaConfirmed, "diagnose case BETA"))
        val betaPlan = betaResponse.computedProposal!!.roomPlan!!
        assertEquals(0.692f, betaPlan.requestedExplodeFraction, 0.002f)
        // Fixed legacy offset, calibrated geometry: BETA still fits at its requested separation.
        assertEquals(0.692f, betaPlan.plannedExplodeFraction, 0.01f)
        assertFalse(betaPlan.changedExplode)
        val betaConfirmed = SpatialSpecReducer.reduce(
            SpatialSpecReducer.reduce(
                alphaConfirmed,
                SpatialAction.ProposeCopilotPlan(betaResponse.computedProposal!!, betaResponse.caseSpec!!, betaResponse.caseOverrides)
            ),
            SpatialAction.ConfirmCopilotProposal
        )
        assertEquals(0.692f, betaConfirmed.explodeFactor, 0.01f)
        assertTrue(TableFitPlanner.fitsAt(betaConfirmed))
    }

    @Test
    fun admissibleContourAboveDetectionMinimumStillRefusesWhenIsolationCannotFit() {
        // A diamond contour with full extents 0.30 x 0.22 m (the TABLE detection minimum);
        // the 50 mm inset leaves too little room even for a single 0.65x part.
        val diamond = listOf(
            SurfaceContourPoint(0.15f, 0f),
            SurfaceContourPoint(0f, 0.11f),
            SurfaceContourPoint(-0.15f, 0f),
            SurfaceContourPoint(0f, -0.11f)
        )
        val surface = table(width = 0.30f, depth = 0.22f, contour = false).copy(
            surfaceId = "PICO-MESH-ADMISSIBLE-DIAMOND",
            centerXMeters = 0f,
            centerZMeters = 0f,
            contourXZ = diamond
        )
        assertTrue(surface.widthMeters >= com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog.MIN_TABLE_WIDTH_M)
        assertTrue(surface.depthMeters >= com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog.MIN_TABLE_DEPTH_M)
        val client = OfflineGeometryCopilotClient()
        val state = seatedState(table = surface)
        val response = client.evaluate(SpatialCopilotRequest.fromState(state, "diagnose case ALPHA"))
        val proposal = response.computedProposal!!
        val plan = proposal.roomPlan!!
        assertTrue("admissible contour must still allow an honest refusal", plan.refused)
        assertTrue(plan.summaryLine.contains("ROOM OVERFLOW REFUSED"))
        assertEquals(DiagnosisStatus.INFEASIBLE, proposal.status)
        assertTrue(proposal.actions.isEmpty())
        val proposed = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ProposeCopilotPlan(proposal, response.caseSpec!!, response.caseOverrides)
        )
        val unchanged = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(state.activeGeometryCaseId, unchanged.activeGeometryCaseId)
        assertTrue(unchanged.isolatedPartIds.isEmpty())
    }

    @Test
    fun singlePartFallbackAt065NeverClaimsTrueSize() {
        val tinyRound = table(width = 0.30f, depth = 0.22f, contour = true).copy(
            elevationYMeters = 0.75f,
            surfaceId = "PICO-MESH-TINY-ROUND"
        )
        val state = SpatialSpecReducer.reduce(
            seatedState(table = tinyRound),
            SpatialAction.SnapToSurface(tinyRound)
        )
        val client = OfflineGeometryCopilotClient()
        val response = client.evaluate(SpatialCopilotRequest.fromState(state, "diagnose case ALPHA"))
        val proposal = response.computedProposal!!
        val plan = proposal.roomPlan!!
        assertEquals(RoomPlanViewMode.ISOLATE, plan.viewMode)
        assertEquals(listOf(PartId.AVIONICS_BAY), plan.isolatedPartIds)
        assertEquals(0.65f, plan.plannedScale, 0.001f)
        assertTrue("summary=${plan.summaryLine}", plan.summaryLine.contains("avionics bay only, 0.65x"))
        assertFalse("summary=${plan.summaryLine}", plan.summaryLine.contains("true size"))
        val proposed = SpatialSpecReducer.reduce(
            state,
            SpatialAction.ProposeCopilotPlan(proposal, response.caseSpec!!, response.caseOverrides)
        )
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(0.65f, confirmed.assemblyScale, 0.001f)
        val verdict = com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy.evaluate(confirmed)
        assertTrue("secondary=${verdict.secondary}", verdict.secondary.orEmpty().contains("0.65x"))
        assertFalse("secondary=${verdict.secondary}", verdict.secondary.orEmpty().contains("true size"))
    }

    @Test
    fun pairIsolationIsChosenOnlyWhenRealContourAcceptsIt() {
        val largerBedside = table(width = 0.38f, depth = 0.38f, contour = true).copy(
            elevationYMeters = 0.75f,
            surfaceId = "PICO-MESH-BEDSIDE-LARGE"
        )
        val client = OfflineGeometryCopilotClient()
        val response = client.evaluate(
            SpatialCopilotRequest.fromState(seatedState(table = largerBedside), "diagnose case ALPHA")
        )
        val plan = response.computedProposal!!.roomPlan!!
        assertEquals(RoomPlanViewMode.ISOLATE, plan.viewMode)
        assertEquals(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD), plan.isolatedPartIds)
        assertEquals(0.65f, plan.plannedScale, 0.001f)
        assertTrue(plan.fits)
        assertTrue(plan.summaryLine.contains("0.65x"))
    }

    @Test
    fun museumScaleUpTo165AutoEngagesSectionCut() {
        val museumTable = table(width = 0.995f, depth = 0.995f, contour = true).copy(
            elevationYMeters = 1.565f,
            surfaceId = "PICO-MESH-MUSEUM"
        )
        val state = seatedState(table = museumTable).copy(
            assemblyScale = 1.0f,
            explodeFactor = 0f
        )
        val scaled = SpatialSpecReducer.reduce(state, SpatialAction.SetAssemblyScale(1.65f))
        assertEquals(1.65f, scaled.assemblyScale, 0.001f)
        assertEquals(0f, scaled.explodeFactor, 0.001f)
        assertTrue(scaled.sectionCutEnabled)
        assertEquals(RoomPlanViewMode.SECTION, scaled.lastAppliedRoomPlan?.viewMode)
        assertTrue(TableFitPlanner.fitsAt(scaled))
        assertTrue(scaled.copilotHeadline.contains("Section cut"))
    }

    @Test
    fun livingRoomScaleUpTo165KeepsNormalFitWithoutSectionCut() {
        val living = table(width = 1.564f, depth = 0.927f, contour = true)
        val state = seatedState(table = living).copy(
            assemblyScale = 1.0f,
            explodeFactor = 0f
        )
        val scaled = SpatialSpecReducer.reduce(state, SpatialAction.SetAssemblyScale(1.65f))
        assertEquals(1.65f, scaled.assemblyScale, 0.001f)
        assertFalse(scaled.sectionCutEnabled)
        assertTrue(TableFitPlanner.fitsAt(scaled))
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
