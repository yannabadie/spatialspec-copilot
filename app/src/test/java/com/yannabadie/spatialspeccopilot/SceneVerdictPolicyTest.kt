package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SceneVerdictTone
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneVerdictPolicyTest {

    private fun roundTable(width: Float, id: String): DetectedHorizontalSurface {
        val cx = 0.12f
        val cz = -0.416f
        val contour = (0 until 32).map { index ->
            val angle = (index.toDouble() / 32.0) * Math.PI * 2.0
            SurfaceContourPoint(
                cx + (kotlin.math.cos(angle) * width * 0.5f).toFloat(),
                cz + (kotlin.math.sin(angle) * width * 0.5f).toFloat()
            )
        }
        return DetectedHorizontalSurface(
            surfaceId = id,
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 0.742f,
            centerXMeters = cx,
            centerZMeters = cz,
            widthMeters = width,
            depthMeters = width,
            anchorUuid = "$id-anchor",
            source = SurfaceSource.MESH_ANCHOR,
            contourXZ = contour
        )
    }

    private fun seated(table: DetectedHorizontalSurface) = SpatialSpecState(
        detectedSurface = table,
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceCandidates = listOf(table),
        selectedSurfaceCandidateId = table.surfaceId
    )

    @Test
    fun floatingStageHasNoInSceneVerdict() {
        val verdict = SceneVerdictPolicy.evaluate(SpatialSpecState())
        assertFalse(verdict.visible)
    }

    @Test
    fun seatedCoffeeTableFitsButTheSignStaysAmberWhileGapsAreShort() {
        val state = seated(roundTable(1.564f, "PICO-MESH-LIVING"))
        val verdict = SceneVerdictPolicy.evaluate(state)
        assertTrue(verdict.visible)
        assertEquals(SceneVerdictTone.AMBER, verdict.tone)
        assertEquals("FITS THE TABLE · 2 gaps too small", verdict.primary)
    }

    @Test
    fun appliedMuseumSectionPlanShowsAmberSectionVerdict() {
        val client = OfflineGeometryCopilotClient()
        val base = seated(roundTable(0.995f, "PICO-MESH-MUSEUM")).copy(
            assemblyScale = 1.65f,
            explodeFactor = 0f
        )
        val response = client.evaluate(SpatialCopilotRequest.fromState(base, "diagnose case ALPHA"))
        val proposed = SpatialSpecReducer.reduce(
            base,
            SpatialAction.ProposeCopilotPlan(
                proposal = response.computedProposal!!,
                caseSpec = response.caseSpec!!,
                overrides = response.caseOverrides
            )
        )
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        val verdict = SceneVerdictPolicy.evaluate(confirmed)
        assertTrue(verdict.visible)
        assertEquals(SceneVerdictTone.AMBER, verdict.tone)
        assertTrue(verdict.primary, verdict.primary.contains("1.65×"))
        assertTrue(verdict.primary, verdict.primary.contains("section cut"))
    }

    @Test
    fun appliedBedsideIsolationShowsRedConflictVerdict() {
        val client = OfflineGeometryCopilotClient()
        val base = seated(roundTable(0.318f, "PICO-MESH-BEDSIDE"))
        val response = client.evaluate(SpatialCopilotRequest.fromState(base, "diagnose case ALPHA"))
        val proposed = SpatialSpecReducer.reduce(
            base,
            SpatialAction.ProposeCopilotPlan(
                proposal = response.computedProposal!!,
                caseSpec = response.caseSpec!!,
                overrides = response.caseOverrides
            )
        )
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        val verdict = SceneVerdictPolicy.evaluate(confirmed)
        assertTrue(verdict.visible)
        assertEquals(SceneVerdictTone.RED, verdict.tone)
        assertEquals("TOO SMALL · showing the 2 parts in worst conflict", verdict.primary)
        assertTrue(verdict.secondary.orEmpty().contains("avionics bay + core manifold, 0.65x"))
    }

    @Test
    fun forcedIsolationCountsThePartsItShows() {
        val bedside = seated(roundTable(0.318f, "PICO-MESH-BEDSIDE"))
        val one = bedside.copy(isolatedPartIds = listOf(PartId.AVIONICS_BAY))
        val two = bedside.copy(isolatedPartIds = listOf(PartId.LIDAR_DOME, PartId.AVIONICS_BAY))
        val otherPair = bedside.copy(isolatedPartIds = listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD))
        assertEquals("TOO SMALL · showing the part in worst conflict", SceneVerdictPolicy.evaluate(one).primary)
        assertEquals("TOO SMALL · showing the 2 parts in worst conflict", SceneVerdictPolicy.evaluate(two).primary)
        assertEquals("Rev A is shorter at the optics", "TOO SMALL · showing 2 of 5 parts · 2 gaps too small", SceneVerdictPolicy.evaluate(otherPair).primary)

        fun advisory(vararg parts: PartId) =
            SpatialSpecReducer.reduce(bedside, SpatialAction.SetIsolation(parts.toList())).copilotAdvisory
        assertTrue(advisory(PartId.AVIONICS_BAY).startsWith("Showing only the part in worst conflict, "))
        assertTrue(advisory(PartId.LIDAR_DOME, PartId.AVIONICS_BAY).startsWith("Showing only the 2 parts in worst conflict, "))
        assertTrue(advisory(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD).startsWith("Showing only 2 of 5 parts, "))
    }

    @Test
    fun seatedOverflowWithoutPlanShowsRedTooSmallVerdict() {
        val state = seated(roundTable(0.318f, "PICO-MESH-BEDSIDE")).copy(
            assemblyScale = 1.0f,
            explodeFactor = 0.0f
        )
        val verdict = SceneVerdictPolicy.evaluate(state)
        assertTrue(verdict.visible)
        assertEquals(SceneVerdictTone.RED, verdict.tone)
        assertEquals("TOO SMALL · assembly overflows", verdict.primary)
    }

    @Test
    fun proposedBedsideIsolationSaysProposedNotShowing() {
        val client = OfflineGeometryCopilotClient()
        val base = seated(roundTable(0.318f, "PICO-MESH-BEDSIDE"))
        val response = client.evaluate(SpatialCopilotRequest.fromState(base, "diagnose case ALPHA"))
        val proposed = SpatialSpecReducer.reduce(
            base,
            SpatialAction.ProposeCopilotPlan(
                proposal = response.computedProposal!!,
                caseSpec = response.caseSpec!!,
                overrides = response.caseOverrides
            )
        )
        val verdict = SceneVerdictPolicy.evaluate(proposed)
        assertTrue(verdict.visible)
        assertEquals("Proposed · avionics bay + core manifold", verdict.primary)
        assertFalse(verdict.primary.contains("showing"))
        assertTrue(verdict.secondary.orEmpty().contains("avionics bay + core manifold, 0.65x"))
        assertEquals(SceneVerdictTone.AMBER, verdict.tone)
    }

    @Test
    fun openSignOffReceiptIsAmberWithOneWarnAndHidesTheVerdict() {
        val client = OfflineGeometryCopilotClient()
        var base = seated(roundTable(1.564f, "PICO-MESH-LIVING"))
        listOf("diagnose case ALPHA", "diagnose case BETA").forEach { prompt ->
            val response = client.evaluate(SpatialCopilotRequest.fromState(base, prompt))
            val proposed = SpatialSpecReducer.reduce(
                base,
                SpatialAction.ProposeCopilotPlan(
                    proposal = response.computedProposal!!,
                    caseSpec = response.caseSpec!!,
                    overrides = response.caseOverrides
                )
            )
            base = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        }
        val brief = EngineeringSignOffExporter { "2026-12-18T20:00:00Z" }.generateBrief(base)
        assertEquals("4/5 PASS (1 WARN)", brief.complianceStatus)
        assertFalse(brief.signOffReady)
        val withReceipt = base.copy(showSignOffCard = true, lastSignOffBrief = brief)
        assertFalse("receipt must not be covered by the verdict", SceneVerdictPolicy.evaluate(withReceipt).visible)
        val dismissed = SpatialSpecReducer.reduce(withReceipt, SpatialAction.DismissSignOffCard)
        assertTrue(SceneVerdictPolicy.evaluate(dismissed).visible)
    }

    @Test
    fun disablingMuseumSectionClearsTheStalePlanAndShowsTheObtainedFit() {
        val client = OfflineGeometryCopilotClient()
        val base = seated(roundTable(0.995f, "PICO-MESH-MUSEUM")).copy(
            assemblyScale = 1.65f,
            explodeFactor = 0f
        )
        val response = client.evaluate(SpatialCopilotRequest.fromState(base, "diagnose case ALPHA"))
        val proposed = SpatialSpecReducer.reduce(
            base,
            SpatialAction.ProposeCopilotPlan(
                proposal = response.computedProposal!!,
                caseSpec = response.caseSpec!!,
                overrides = response.caseOverrides
            )
        )
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(SceneVerdictTone.AMBER, SceneVerdictPolicy.evaluate(confirmed).tone)
        val sectionOff = SpatialSpecReducer.reduce(confirmed, SpatialAction.SetSectionCut(enabled = false))
        val verdict = SceneVerdictPolicy.evaluate(sectionOff)
        assertEquals("FITS THE TABLE · 1.65x · 2 gaps too small", verdict.primary)
        assertEquals("ALPHA leaves both gaps short", SceneVerdictTone.AMBER, verdict.tone)
        assertFalse(verdict.primary.contains("section cut"))
        org.junit.Assert.assertNull(sectionOff.displayedRoomPlan)
    }

    @Test
    fun scaleOrSurfaceChangeInvalidatesTheActiveNormalPlan() {
        val client = OfflineGeometryCopilotClient()
        val base = seated(roundTable(1.564f, "PICO-MESH-LIVING"))
        val response = client.evaluate(SpatialCopilotRequest.fromState(base, "diagnose case ALPHA"))
        val proposed = SpatialSpecReducer.reduce(
            base,
            SpatialAction.ProposeCopilotPlan(
                proposal = response.computedProposal!!,
                caseSpec = response.caseSpec!!,
                overrides = response.caseOverrides
            )
        )
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        org.junit.Assert.assertNotNull(confirmed.displayedRoomPlan)
        val rescaled = SpatialSpecReducer.reduce(confirmed, SpatialAction.SetAssemblyScale(1.2f))
        org.junit.Assert.assertNull(rescaled.displayedRoomPlan)
        val otherTable = roundTable(1.10f, "PICO-MESH-OTHER")
        val moved = SpatialSpecReducer.reduce(confirmed, SpatialAction.SyncDetectedSurface(otherTable))
        org.junit.Assert.assertNull(moved.displayedRoomPlan)
    }
}
