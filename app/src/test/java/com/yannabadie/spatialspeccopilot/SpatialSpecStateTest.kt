package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineDeterministicCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialSpecStateTest {

    @Test
    fun catalog_definesFiveModularPartsWithDeterministicAuditSummary() {
        assertEquals(5, SpatialSpecCatalog.parts.size)
        val summary = SpatialSpecCatalog.computeAuditSummary()
        assertEquals(5, summary.totalParts)
        assertEquals(3, summary.passingParts)
        assertEquals(2, summary.warningParts)
        assertEquals(37.1f, summary.totalMassKg, 0.01f)
        assertEquals(PartId.LIDAR_DOME, summary.tightestPartId)
        assertEquals("M4-OPT-402", summary.tightestPartCode)
        assertEquals(-20.0f, summary.tightestMarginMm, 0.01f)
    }

    @Test
    fun initialState_startsDockedClearancesHiddenAndValidSelection() {
        val initial = SpatialSpecState()
        assertEquals(PartId.AVIONICS_BAY, initial.selectedPartId)
        assertEquals("M4-AVN-210", initial.selectedPart.code)
        assertEquals(0.0f, initial.explodeFactor, 0.0001f)
        assertEquals(0, initial.explodePercent)
        assertFalse(initial.isExploded)
        assertFalse(initial.showClearanceZones)
        assertEquals(-18.0f, initial.turntableYawDeg, 0.0001f)
    }

    @Test
    fun selectPart_returnsNewImmutableStateAndUpdatesInspectorContext() {
        val s0 = SpatialSpecState()
        val s1 = SpatialSpecReducer.reduce(s0, SpatialAction.SelectPart(PartId.THERMAL_RADIATOR))

        assertNotSame(s0, s1)
        assertEquals(PartId.AVIONICS_BAY, s0.selectedPartId)
        assertEquals(PartId.THERMAL_RADIATOR, s1.selectedPartId)
        assertEquals("M4-THM-305", s1.selectedPart.code)
        assertEquals(ConstraintStatus.PASS, s1.selectedPart.worstStatus)
        assertEquals("Radiator selected · all clear", s1.copilotHeadline)
        assertEquals(1, s1.revision)
    }

    @Test
    fun toggleExplodedView_displacesPeripheralModulesWhileKeepingCoreDatumFixed() {
        val s0 = SpatialSpecState()
        val coreDocked = s0.worldOffsetFor(PartId.CORE_MANIFOLD)
        val lidarDocked = s0.worldOffsetFor(PartId.LIDAR_DOME)

        val s1 = SpatialSpecReducer.reduce(s0, SpatialAction.ToggleExplodedView)
        assertTrue(s1.isExploded)
        assertEquals(100, s1.explodePercent)
        assertEquals(coreDocked, s1.worldOffsetFor(PartId.CORE_MANIFOLD))
        assertTrue(s1.worldOffsetFor(PartId.LIDAR_DOME).y > lidarDocked.y + 0.14f)
        assertTrue(s1.worldOffsetFor(PartId.BASE_RING).y < s0.worldOffsetFor(PartId.BASE_RING).y - 0.14f)

        val s2 = SpatialSpecReducer.reduce(s1, SpatialAction.ToggleExplodedView)
        assertFalse(s2.isExploded)
        assertEquals(0, s2.explodePercent)
        assertEquals(lidarDocked, s2.worldOffsetFor(PartId.LIDAR_DOME))
    }

    @Test
    fun setExplodeFactor_clampsOutOfBoundsValuesAndInterpolatesLinearly() {
        val s0 = SpatialSpecState()
        val over = SpatialSpecReducer.reduce(s0, SpatialAction.SetExplodeFactor(2.4f))
        assertEquals(1.0f, over.explodeFactor, 0.0001f)

        val under = SpatialSpecReducer.reduce(over, SpatialAction.SetExplodeFactor(-0.5f))
        assertEquals(0.0f, under.explodeFactor, 0.0001f)

        val half = SpatialSpecReducer.reduce(under, SpatialAction.SetExplodeFactor(0.5f))
        assertEquals(50, half.explodePercent)
        val baseRing = SpatialSpecCatalog.requirePart(PartId.BASE_RING)
        val expectedY = baseRing.basePosition.y + baseRing.explosionVector.y * 0.5f
        assertEquals(expectedY, half.worldOffsetFor(PartId.BASE_RING).y, 0.0001f)
    }

    @Test
    fun toggleClearanceZones_switchesEnvelopeVisibilityAndSurfacesAdvisoryCounts() {
        val s0 = SpatialSpecState()
        val s1 = SpatialSpecReducer.reduce(s0, SpatialAction.ToggleClearanceZones)
        assertTrue(s1.showClearanceZones)
        assertTrue(s1.shouldShowClearanceFor(PartId.AVIONICS_BAY))
        assertTrue(s1.copilotHeadline.contains("2 Advisories"))

        val s2 = SpatialSpecReducer.reduce(s1, SpatialAction.ToggleClearanceZones)
        assertFalse(s2.showClearanceZones)
    }

    @Test
    fun focusTightestClearance_selectsTightestPartEnablesEnvelopesAndOpensLineOfSight() {
        val s0 = SpatialSpecState(selectedPartId = PartId.BASE_RING, explodeFactor = 0.0f, showClearanceZones = false)
        val s1 = SpatialSpecReducer.reduce(s0, SpatialAction.FocusTightestClearance)

        assertEquals(PartId.LIDAR_DOME, s1.selectedPartId)
        assertTrue(s1.showClearanceZones)
        assertEquals(0.55f, s1.explodeFactor, 0.0001f)
        assertTrue(s1.copilotHeadline.contains("M4-OPT-402"))
    }

    @Test
    fun rotateTurntable_and_resetWorkspace_restoreNominalStateDeterministically() {
        var state = SpatialSpecState()
        state = SpatialSpecReducer.reduce(state, SpatialAction.SelectPart(PartId.LIDAR_DOME))
        state = SpatialSpecReducer.reduce(state, SpatialAction.ToggleExplodedView)
        state = SpatialSpecReducer.reduce(state, SpatialAction.ToggleClearanceZones)
        state = SpatialSpecReducer.reduce(state, SpatialAction.RotateTurntable(220.0f))

        // -18 + 220 = +202 -> normalized to -158 deg
        assertEquals(-158.0f, state.turntableYawDeg, 0.001f)

        val reset = SpatialSpecReducer.reduce(state, SpatialAction.ResetWorkspace)
        assertEquals(SpatialSpecState.DEFAULT_SELECTED_PART, reset.selectedPartId)
        assertEquals(0.0f, reset.explodeFactor, 0.0001f)
        assertFalse(reset.showClearanceZones)
        assertEquals(SpatialSpecState.DEFAULT_TURNTABLE_YAW_DEG, reset.turntableYawDeg, 0.0001f)
        assertEquals(5, reset.revision)
        assertTrue(reset.recentActions.size <= 4)
    }

    @Test
    fun parseExternalCommand_mapsSpatialCommandsDeterministically() {
        assertEquals(
            SpatialAction.ToggleExplodedView,
            SpatialSpecReducer.parseExternalCommand("explode")
        )
        assertEquals(
            SpatialAction.ToggleClearanceZones,
            SpatialSpecReducer.parseExternalCommand("TOGGLE_CLEARANCE")
        )
        assertEquals(
            SpatialAction.SelectPart(PartId.LIDAR_DOME),
            SpatialSpecReducer.parseExternalCommand("SELECT_PART", partName = "lidar_dome")
        )
        assertEquals(
            SpatialAction.SetExplodeFactor(0.75f),
            SpatialSpecReducer.parseExternalCommand("SET_EXPLODE", value = 0.75f)
        )
        assertEquals(
            SpatialAction.ResetWorkspace,
            SpatialSpecReducer.parseExternalCommand("RESET")
        )
        assertEquals(
            SpatialAction.DismissOnboarding,
            SpatialSpecReducer.parseExternalCommand("onboarding=dismiss")
        )
        assertEquals(
            SpatialAction.ShowOnboarding,
            SpatialSpecReducer.parseExternalCommand(null, onboardingMode = "show")
        )
        assertEquals(null, SpatialSpecReducer.parseExternalCommand("UNKNOWN_CMD"))
    }

    @Test
    fun onboardingLifecycle_visibleAtLaunchDismissesOnFirstInteractionAndPreservesAcrossReset() {
        val initial = SpatialSpecState()
        assertTrue(initial.showOnboarding)
        assertEquals(CopilotExecutionMode.OFFLINE_DETERMINISTIC, initial.lastExecutionMode)

        // Syncing startup USDZ mesh load status must NOT auto-hide onboarding
        val synced = SpatialSpecReducer.reduce(
            initial,
            SpatialAction.SyncMeshLoadStatus(PartId.entries.toSet())
        )
        assertTrue(synced.showOnboarding)
        assertEquals("USDZ PBR 5/5", synced.meshStatusBadge)

        // Manual DismissOnboarding & ShowOnboarding toggle explicitly
        val dismissed = SpatialSpecReducer.reduce(synced, SpatialAction.DismissOnboarding)
        assertFalse(dismissed.showOnboarding)
        val shownAgain = SpatialSpecReducer.reduce(dismissed, SpatialAction.ShowOnboarding)
        assertTrue(shownAgain.showOnboarding)

        // Every first user interaction auto-dismisses onboarding
        val copilotResponse = OfflineDeterministicCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(shownAgain, "Run full clearance audit")
        )
        val interactionActions = listOf(
            SpatialAction.SelectPart(PartId.CORE_MANIFOLD),
            SpatialAction.SetExplodeFactor(0.4f),
            SpatialAction.ToggleClearanceZones,
            SpatialAction.ToggleSectionCut,
            SpatialAction.SetSectionAxis(SectionAxis.Y_AXIAL),
            SpatialAction.SetSectionDepth(0.6f),
            SpatialAction.ToggleMeasurementPins,
            SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED),
            SpatialAction.RotateTurntable(15f),
            copilotResponse.toExecutableAction()
        )
        interactionActions.forEach { action ->
            val after = SpatialSpecReducer.reduce(shownAgain, action)
            assertFalse("Expected onboarding auto-dismiss on $action", after.showOnboarding)
        }

        // ResetWorkspace keeps onboarding hidden and preserves loaded USDZ status
        val reset = SpatialSpecReducer.reduce(
            SpatialSpecReducer.reduce(shownAgain, SpatialAction.SelectPart(PartId.LIDAR_DOME)),
            SpatialAction.ResetWorkspace
        )
        assertFalse(reset.showOnboarding)
        assertEquals(PartId.entries.toSet(), reset.usdzLoadedParts)
    }

    @Test
    fun advancedDrawerStartsCollapsedAndTogglesWithoutWritingDslLog() {
        val initial = SpatialSpecState()
        assertFalse(initial.advancedDrawerOpen)
        val opened = SpatialSpecReducer.reduce(initial, SpatialAction.ToggleAdvancedDrawer)
        assertTrue(opened.advancedDrawerOpen)
        assertEquals(initial.dslCommandLog, opened.dslCommandLog)
        val closed = SpatialSpecReducer.reduce(opened, SpatialAction.ToggleAdvancedDrawer)
        assertFalse(closed.advancedDrawerOpen)
        assertEquals(initial.dslCommandLog, closed.dslCommandLog)
    }
}
