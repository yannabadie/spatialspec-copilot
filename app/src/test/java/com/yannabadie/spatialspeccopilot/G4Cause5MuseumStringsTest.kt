package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class G4Cause5MuseumStringsTest {
    @Test
    fun museumPreviewAndAlphaProposalUseDistinctVerifiedSubtitleValues() {
        val oval = G3Fixtures.table(0.9965252f, 0.9965229f, cx = -0.04312381f, cz = -2.6343086f, contour = true, id = "PICO-MESH-MUSEUM")
        var state = SpatialSpecReducer.reduce(
            G3Fixtures.seated(oval).copy(surfaceViewerX = 0f, surfaceViewerZ = -0.256f),
            SpatialAction.SnapToSurface(oval)
        )
        repeat(4) { state = SpatialSpecReducer.reduce(state, SpatialAction.ScaleAssemblyBy(1.14f)) }
        val preview = state.lastAppliedRoomPlan
        assertNotNull("four Scale + steps must engage the scale preview section plan", preview)
        assertEquals(RoomPlanViewMode.SECTION, preview!!.viewMode)
        assertEquals(
            "preview subtitle must carry the verified 11 cm preview value",
            true,
            preview.summaryLine.contains("62% exploded preview · 11 cm past the usable edge")
        )
        val proposed = G3Fixtures.proposeAlpha(state)
        val plan = proposed.pendingProposal?.roomPlan
        assertNotNull("ALPHA must compute a room plan on the museum table", plan)
        assertEquals(RoomPlanViewMode.SECTION, plan!!.viewMode)
        assertTrue(
            "ALPHA subtitle must carry the verified 8 cm requested value: ${plan.summaryLine}",
            plan.summaryLine.contains("62% requested explode · 8 cm past the usable edge")
        )
    }
}
