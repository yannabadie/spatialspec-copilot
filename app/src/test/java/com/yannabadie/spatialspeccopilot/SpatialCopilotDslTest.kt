package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineDeterministicCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotResponse
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SectionPartState
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialCopilotDslTest {

    private val copilot: SpatialCopilotClient = OfflineDeterministicCopilotClient()

    @Test
    fun revAVsRevB_appliesRealGeometricShiftsAndClearsAllAdvisories() {
        val revAState = SpatialSpecState()
        val revASummary = revAState.auditSummary
        assertEquals(DesignVariant.REV_A_BASELINE, revASummary.variant)
        assertEquals(2, revASummary.warningParts)
        assertEquals(3, revASummary.passingParts)

        val avnRevAPos = revAState.worldOffsetFor(PartId.AVIONICS_BAY)
        val optRevAPos = revAState.worldOffsetFor(PartId.LIDAR_DOME)

        val revBState = SpatialSpecReducer.reduce(
            revAState,
            SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED)
        )
        val revBSummary = revBState.auditSummary
        assertEquals(DesignVariant.REV_B_MITIGATED, revBState.designVariant)
        assertEquals(0, revBSummary.warningParts)
        assertEquals(5, revBSummary.passingParts)

        // Verify real geometric shifts: -42 mm X / -18 mm Y on M4-AVN-210 and +32 mm Y on M4-OPT-402
        val avnRevBPos = revBState.worldOffsetFor(PartId.AVIONICS_BAY)
        val optRevBPos = revBState.worldOffsetFor(PartId.LIDAR_DOME)
        assertEquals(-0.042f, avnRevBPos.x - avnRevAPos.x, 0.0005f)
        assertEquals(-0.018f, avnRevBPos.y - avnRevAPos.y, 0.0005f)
        assertEquals(0.032f, optRevBPos.y - optRevAPos.y, 0.0005f)

        // All 5 modules pass keep-out constraints in Rev B
        assertTrue(revBState.activeParts.all { it.worstStatus == ConstraintStatus.PASS })

        // Toggle back to Rev A restores baseline positions and 2 advisories
        val toggledBack = SpatialSpecReducer.reduce(revBState, SpatialAction.ToggleDesignVariant)
        assertEquals(DesignVariant.REV_A_BASELINE, toggledBack.designVariant)
        assertEquals(2, toggledBack.auditSummary.warningParts)
        assertEquals(avnRevAPos, toggledBack.worldOffsetFor(PartId.AVIONICS_BAY))
    }

    @Test
    fun measurementPins_anchorCriticalDefectsAndTrackExplodeAndVariant() {
        val stateA = SpatialSpecReducer.reduce(
            SpatialSpecState(),
            SpatialAction.ToggleMeasurementPins
        )
        assertTrue(stateA.showMeasurementPins)
        assertEquals(2, stateA.measurementPins.size)

        val avnPinA = stateA.measurementPins.first { it.partId == PartId.AVIONICS_BAY }
        val optPinA = stateA.measurementPins.first { it.partId == PartId.LIDAR_DOME }
        assertEquals("M4-AVN-210", avnPinA.partCode)
        assertEquals(-10.5f, avnPinA.marginMm, 0.01f)
        assertEquals("-10.5 mm", avnPinA.formattedMargin)
        assertEquals(ConstraintStatus.WARNING, avnPinA.status)

        assertEquals("M4-OPT-402", optPinA.partCode)
        assertEquals(-20.0f, optPinA.marginMm, 0.01f)
        assertEquals("-20.0 mm", optPinA.formattedMargin)
        assertEquals(ConstraintStatus.WARNING, optPinA.status)

        // Exploding assembly moves pin world anchors with their parent sub-assemblies
        val exploded = SpatialSpecReducer.reduce(stateA, SpatialAction.SetExplodeFactor(1.0f))
        val avnPinExploded = exploded.measurementPins.first { it.partId == PartId.AVIONICS_BAY }
        assertTrue(avnPinExploded.worldAnchorOffset.x < avnPinA.worldAnchorOffset.x - 0.14f)

        // Switching to Rev B turns both pins PASS (+31.5 mm / +30.0 mm)
        val stateB = SpatialSpecReducer.reduce(
            exploded,
            SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED)
        )
        assertTrue(stateB.measurementPins.all { it.status == ConstraintStatus.PASS })
        assertEquals(
            setOf("+31.5 mm", "+30.0 mm"),
            stateB.measurementPins.map { it.formattedMargin }.toSet()
        )
    }

    @Test
    fun sectionCut_masksAndSlicesSubAssembliesAcrossAxesAndClampsDepth() {
        // Lateral X-cut at 50% (X = 0.00 m):
        // Starboard radiator (+0.165 m) is MASKED, Core (0.00 m) is SLICED, Port Avionics (-0.16 m) is FULL
        var state = SpatialSpecState(showClearanceZones = true, showMeasurementPins = true)
        state = SpatialSpecReducer.reduce(
            state,
            SpatialAction.SetSectionCut(enabled = true, axis = SectionAxis.X_LATERAL, depth = 0.50f)
        )

        assertTrue(state.sectionCutEnabled)
        assertEquals(0.0f, state.sectionPlaneMeters, 0.0001f)
        assertEquals(SectionPartState.MASKED, state.sectionSliceFor(PartId.THERMAL_RADIATOR).state)
        assertFalse(state.sectionSliceFor(PartId.THERMAL_RADIATOR).visible)
        assertFalse(state.shouldShowClearanceFor(PartId.THERMAL_RADIATOR))

        val coreSlice = state.sectionSliceFor(PartId.CORE_MANIFOLD)
        assertEquals(SectionPartState.SLICED, coreSlice.state)
        assertTrue(coreSlice.visible)
        assertEquals(0.50f, coreSlice.scaleFraction, 0.02f)
        assertEquals(-0.035f, coreSlice.localAxisShiftMeters, 0.002f)

        assertEquals(SectionPartState.FULL, state.sectionSliceFor(PartId.AVIONICS_BAY).state)
        assertTrue(state.shouldShowPin(state.measurementPins.first { it.partId == PartId.AVIONICS_BAY }))

        // Axial Y-cut at 55% (Y = +0.024 m): masks top LiDAR turret (+0.16 m) and its 3D pin
        val yCut = SpatialSpecReducer.reduce(
            state,
            SpatialAction.SetSectionCut(enabled = true, axis = SectionAxis.Y_AXIAL, depth = 0.55f)
        )
        assertEquals(SectionAxis.Y_AXIAL, yCut.sectionAxis)
        assertEquals(SectionPartState.MASKED, yCut.sectionSliceFor(PartId.LIDAR_DOME).state)
        assertFalse(yCut.shouldShowPin(yCut.measurementPins.first { it.partId == PartId.LIDAR_DOME }))
        assertEquals(SectionPartState.FULL, yCut.sectionSliceFor(PartId.BASE_RING).state)

        // Clamping out-of-range depths [0..1] -> [-0.24..+0.24 m]
        val clampedHigh = SpatialSpecReducer.reduce(yCut, SpatialAction.SetSectionDepth(3.0f))
        assertEquals(1.0f, clampedHigh.sectionDepth, 0.0001f)
        assertEquals(0.24f, clampedHigh.sectionPlaneMeters, 0.0001f)

        val clampedLow = SpatialSpecReducer.reduce(clampedHigh, SpatialAction.SetSectionDepth(-2.0f))
        assertEquals(0.0f, clampedLow.sectionDepth, 0.0001f)
        assertEquals(-0.24f, clampedLow.sectionPlaneMeters, 0.0001f)
    }

    @Test
    fun offlineCopilot_executesAllFiveNaturalLanguageScenariosAndRecordsStructuredIntentLog() {
        assertTrue(copilot.isOfflineCapable)
        assertEquals(5, copilot.presetScenarios.size)

        var state = SpatialSpecState()

        // 1. Full Clearance Audit (NL query)
        val r1 = runSuspend {
            copilot.generatePlan(
                SpatialCopilotRequest.fromState(
                    state,
                    "Please run a complete spatial clearance audit on all 5 modules."
                )
            )
        }
        assertEquals(CopilotScenarioId.FULL_CLEARANCE_AUDIT, r1.scenarioId)
        state = SpatialSpecReducer.reduce(state, r1.toExecutableAction())
        assertEquals(DesignVariant.REV_A_BASELINE, state.designVariant)
        assertTrue(state.showClearanceZones)
        assertTrue(state.showMeasurementPins)
        assertEquals(45, state.explodePercent)
        assertEquals(1, state.intentLog.size)
        assertEquals("typed, a view: only the button runs the scenario from Rev A", "INT-FREE-NL", state.intentLog.first().intentId)
        assertEquals(2, state.intentLog.first().resultingAdvisories)

        // 2. Isolate Critical Gaps (NL query)
        val r2 = copilot.evaluate(
            SpatialCopilotRequest.fromState(
                state,
                "Isolate the critical -10.5 mm harness bend and -20.0 mm baffle gaps."
            )
        )
        assertEquals(CopilotScenarioId.ISOLATE_CRITICAL_GAPS, r2.scenarioId)
        state = SpatialSpecReducer.reduce(state, r2.toExecutableAction())
        assertEquals(75, state.explodePercent)
        assertEquals(-28.0f, state.turntableYawDeg, 0.01f)
        assertEquals(PartId.AVIONICS_BAY, state.selectedPartId)
        assertEquals(2, state.intentLog.size)
        assertEquals("INT-FREE-NL", state.intentLog.first().intentId)

        // 3. Thermal / Avionics Cross-Section Cut (FR/EN NL query)
        val r3 = copilot.evaluate(
            SpatialCopilotRequest.fromState(
                state,
                "Active une coupe thermique et avionique à travers le collecteur central."
            )
        )
        assertEquals(CopilotScenarioId.AVIONICS_THERMAL_SECTION, r3.scenarioId)
        state = SpatialSpecReducer.reduce(state, r3.toExecutableAction())
        assertTrue(state.sectionCutEnabled)
        assertEquals(SectionAxis.X_LATERAL, state.sectionAxis)
        assertEquals(50, state.sectionPercent)
        assertEquals(SectionPartState.MASKED, state.sectionSliceFor(PartId.THERMAL_RADIATOR).state)
        assertEquals("INT-FREE-NL", state.intentLog.first().intentId)

        // 4. Simulate Rev B Mitigation (NL query)
        val r4 = copilot.evaluate(
            SpatialCopilotRequest.fromState(
                state,
                "Simulate the mitigated Rev B variant to verify 0 advisory."
            )
        )
        assertEquals(CopilotScenarioId.SIMULATE_REV_B_MITIGATION, r4.scenarioId)
        state = SpatialSpecReducer.reduce(state, r4.toExecutableAction())
        assertEquals(DesignVariant.REV_B_MITIGATED, state.designVariant)
        assertFalse(state.sectionCutEnabled)
        assertTrue(state.showClearanceZones)
        assertTrue(state.showMeasurementPins)
        assertEquals(0, state.auditSummary.warningParts)
        assertEquals(5, state.auditSummary.passingParts)
        assertEquals(0, state.intentLog.first().resultingAdvisories)
        assertEquals("INT-REVB-04", state.intentLog.first().intentId)
        assertTrue(state.intentLog.first().dslSummary.contains("SET_VARIANT(REV_B_MITIGATED)"))

        // 5. Nominal Stage Reset (NL query) — resets geometry while preserving structured intent trail
        val r5 = copilot.evaluate(
            SpatialCopilotRequest.fromState(
                state,
                "Reset stage to nominal docked configuration."
            )
        )
        assertEquals(CopilotScenarioId.NOMINAL_STAGE_RESET, r5.scenarioId)
        state = SpatialSpecReducer.reduce(state, r5.toExecutableAction())
        assertEquals(DesignVariant.REV_A_BASELINE, state.designVariant)
        assertEquals(0, state.explodePercent)
        assertFalse(state.showClearanceZones)
        assertFalse(state.showMeasurementPins)
        assertFalse(state.sectionCutEnabled)
        assertEquals(5, state.intentLog.size)
        assertEquals(5, state.intentLog.first().sequence)
        assertEquals("INT-RST-05", state.intentLog.first().intentId)
    }

    @Test
    fun dslFormattingAndExternalParser_coverExtendedJ2Commands() {
        val secCmd = SpatialSpecReducer.parseExternalCommand(
            command = "SET_SECTION",
            axisName = "Z",
            value = 0.65f
        )
        assertNotNull(secCmd)
        assertEquals("SET_SECTION_CUT(ON, axis=Z_FORE_AFT, depth=0.65)", secCmd!!.toDslString())

        val revBCmd = SpatialSpecReducer.parseExternalCommand(
            command = "SET_VARIANT",
            variantName = "REV_B"
        )
        assertEquals(SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED), revBCmd)
        assertEquals("SET_VARIANT(REV_B_MITIGATED)", revBCmd!!.toDslString())

        val selectByCode = SpatialSpecReducer.parseExternalCommand(
            command = "SELECT_PART",
            partName = "M4-OPT-402"
        )
        assertEquals(SpatialAction.SelectPart(PartId.LIDAR_DOME), selectByCode)
        assertEquals(
            SpatialSpecCatalog.requirePart(PartId.LIDAR_DOME, DesignVariant.REV_B_MITIGATED).code,
            "M4-OPT-402"
        )
    }

    private fun runSuspend(block: suspend () -> SpatialCopilotResponse): SpatialCopilotResponse {
        var outcome: Result<SpatialCopilotResponse>? = null
        block.startCoroutine(object : Continuation<SpatialCopilotResponse> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<SpatialCopilotResponse>) {
                outcome = result
            }
        })
        return outcome!!.getOrThrow()
    }
}
