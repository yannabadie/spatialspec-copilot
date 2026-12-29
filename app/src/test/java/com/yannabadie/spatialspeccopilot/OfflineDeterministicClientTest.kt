package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineDeterministicCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineDeterministicClientTest {

    @Test
    fun offlineDeterministicClient_parsesFineGrainedFreeFormPrompts() {
        val offline = OfflineDeterministicCopilotClient()
        val state = SpatialSpecState()

        val sliceResponse = offline.evaluate(
            SpatialCopilotRequest.fromState(
                state,
                "Slice X at 50%, explode 35% and show 3D pins on avionics"
            )
        )
        assertEquals(OfflineDeterministicCopilotClient.FREE_PROMPT_INTENT_ID, sliceResponse.intentId)
        val afterSlice = SpatialSpecReducer.reduce(state, sliceResponse.toExecutableAction())
        assertTrue(afterSlice.sectionCutEnabled)
        assertEquals(SectionAxis.X_LATERAL, afterSlice.sectionAxis)
        assertEquals(50, afterSlice.sectionPercent)
        assertEquals(35, afterSlice.explodePercent)
        assertTrue(afterSlice.showMeasurementPins)
        assertEquals(PartId.AVIONICS_BAY, afterSlice.selectedPartId)

        val zCutResponse = offline.evaluate(
            SpatialCopilotRequest.fromState(
                afterSlice,
                "Cut Z axis 70% rotate 45 on radiator"
            )
        )
        val afterZ = SpatialSpecReducer.reduce(afterSlice, zCutResponse.toExecutableAction())
        assertEquals(SectionAxis.Z_FORE_AFT, afterZ.sectionAxis)
        assertEquals(70, afterZ.sectionPercent)
        assertEquals(PartId.THERMAL_RADIATOR, afterZ.selectedPartId)
    }
}
