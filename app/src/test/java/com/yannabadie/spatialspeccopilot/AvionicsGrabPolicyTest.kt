package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.AvionicsGrabPolicy
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvionicsGrabPolicyTest {

    @Test
    fun avionicsBayGetsEnlargedGrabZoneAndOtherPartsKeepNominalBox() {
        assertEquals(1.75f, AvionicsGrabPolicy.grabZoneScale(PartId.AVIONICS_BAY), 0.0001f)
        assertEquals(1.0f, AvionicsGrabPolicy.grabZoneScale(PartId.CORE_MANIFOLD), 0.0001f)
        val avnSize = AvionicsGrabPolicy.grabZoneSize(
            PartId.AVIONICS_BAY,
            Vec3(0.141f, 0.120f, 0.113f)
        )
        assertEquals(0.141f * 1.75f, avnSize.x, 0.0001f)
        assertEquals(0.120f * 1.75f, avnSize.y, 0.0001f)
        assertEquals(0.113f * 1.75f, avnSize.z, 0.0001f)
    }

    @Test
    fun repeatedOneMillimetreStepsMoveAvionicsBayAndUpdateLiveMarginLikeDrag() {
        var state = SpatialSpecState()
        assertEquals(-10.5f, state.liveClearances.avnCore.marginMm, 0.05f)
        assertEquals(-20.0f, state.liveClearances.optAvn.marginMm, 0.05f)
        repeat(12) {
            state = SpatialSpecReducer.reduce(state, AvionicsGrabPolicy.stepAvionicsX(-1))
        }
        assertEquals(-0.012f, state.manualAvionicsOffsetXMeters, 0.0001f)
        assertEquals(0.0f, state.manualAvionicsOffsetYMeters, 0.0001f)
        assertEquals(1.5f, state.liveClearances.avnCore.marginMm, 0.05f)
        assertEquals(-20.0f, state.liveClearances.optAvn.marginMm, 0.05f)
        assertEquals("Bay moved by hand · cable gap 31.5 mm · LiDAR gap 5.0 mm", state.copilotHeadline)
        assertTrue(state.recentActions.any { it.contains("Bay moved by hand to (-12.0, +0.0) mm") })
    }

    @Test
    fun oneMillimetreStepsStayBoundedAndResetClearsTheOffset() {
        var state = SpatialSpecState()
        repeat(200) {
            state = SpatialSpecReducer.reduce(state, AvionicsGrabPolicy.stepAvionicsX(-1))
        }
        assertEquals(-0.090f, state.manualAvionicsOffsetXMeters, 0.0001f)
        repeat(300) {
            state = SpatialSpecReducer.reduce(state, AvionicsGrabPolicy.stepAvionicsX(1))
        }
        assertEquals(0.090f, state.manualAvionicsOffsetXMeters, 0.0001f)
        val reset = SpatialSpecReducer.reduce(state, SpatialAction.ResetWorkspace)
        assertEquals(0.0f, reset.manualAvionicsOffsetXMeters, 0.0001f)
        assertEquals(0.0f, reset.manualAvionicsOffsetYMeters, 0.0001f)
    }
}
