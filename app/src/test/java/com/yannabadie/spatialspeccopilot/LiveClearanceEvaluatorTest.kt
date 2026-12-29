package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.LiveClearanceEvaluator
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveClearanceEvaluatorTest {

    @Test
    fun defaultRevAAndRevBMatchUnifiedUsdzMargins() {
        val revA = LiveClearanceEvaluator.evaluate(SpatialSpecState())
        assertEquals(19.5f, revA.avnCore.measuredGapMm, 0.05f)
        assertEquals(-10.5f, revA.avnCore.marginMm, 0.05f)
        assertEquals(5.0f, revA.optAvn.measuredGapMm, 0.05f)
        assertEquals(-20.0f, revA.optAvn.marginMm, 0.05f)

        val revBState = SpatialSpecState(designVariant = DesignVariant.REV_B_MITIGATED)
        val revB = LiveClearanceEvaluator.evaluate(revBState)
        assertEquals(61.5f, revB.avnCore.measuredGapMm, 0.05f)
        assertEquals(31.5f, revB.avnCore.marginMm, 0.05f)
        assertEquals(55.0f, revB.optAvn.measuredGapMm, 0.05f)
        assertEquals(30.0f, revB.optAvn.marginMm, 0.05f)
    }

    @Test
    fun manualAvionicsMoveUpdatesBothLiveMarginsImmediately() {
        val base = SpatialSpecState()
        val moved = SpatialSpecReducer.reduce(
            base,
            SpatialAction.ManuallyMoveAvionics(deltaXMeters = 0.005f, deltaYMeters = 0f)
        )
        val live = LiveClearanceEvaluator.evaluate(moved)
        // Moving AVN +5 mm toward the core closes AVN-CORE by 5 mm; OPT-AVN unchanged in Y.
        assertEquals(14.5f, live.avnCore.measuredGapMm, 0.05f)
        assertEquals(-15.5f, live.avnCore.marginMm, 0.05f)
        assertEquals(5.0f, live.optAvn.measuredGapMm, 0.05f)
        assertEquals("Bay moved by hand · cable gap 14.5 mm · LiDAR gap 5.0 mm", moved.copilotHeadline)
        assertTrue(moved.copilotAdvisory.contains("margin -15.5 mm"))

        val lowered = SpatialSpecReducer.reduce(
            moved,
            SpatialAction.ManuallyMoveAvionics(deltaXMeters = 0f, deltaYMeters = -0.010f)
        )
        val liveLowered = LiveClearanceEvaluator.evaluate(lowered)
        // Lowering AVN by 10 mm opens OPT-AVN by 10 mm.
        assertEquals(15.0f, liveLowered.optAvn.measuredGapMm, 0.05f)
        assertEquals(-10.0f, liveLowered.optAvn.marginMm, 0.05f)
        assertEquals(
            0.005f,
            SpatialSpecReducer.reduce(lowered, SpatialAction.ManuallyMoveAvionics(0f, 0f)).worldOffsetFor(com.yannabadie.spatialspeccopilot.model.PartId.AVIONICS_BAY).x -
                lowered.copy(manualAvionicsOffsetXMeters = 0f).worldOffsetFor(com.yannabadie.spatialspeccopilot.model.PartId.AVIONICS_BAY).x,
            0.0005f
        )

        val clamped = SpatialSpecReducer.reduce(base, SpatialAction.ManuallyMoveAvionics(1.0f, 1.0f))
        assertTrue(clamped.manualAvionicsOffsetXMeters <= 0.10f)
        assertTrue(clamped.manualAvionicsOffsetYMeters <= 0.10f)
        val reset = SpatialSpecReducer.reduce(clamped, SpatialAction.ResetWorkspace)
        assertEquals(0f, reset.manualAvionicsOffsetXMeters, 0.0001f)
        assertEquals(0f, reset.manualAvionicsOffsetYMeters, 0.0001f)
    }
}
