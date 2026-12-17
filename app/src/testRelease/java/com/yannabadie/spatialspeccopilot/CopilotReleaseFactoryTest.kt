package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.CopilotPlannerFactory
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CopilotReleaseFactoryTest {

    @Test
    fun releaseFactory_neverExposesLiveGeminiEvenWithConsentAndToken() {
        assertFalse(CopilotPlannerFactory.SUPPORTS_LIVE_GEMINI)
        val planner = CopilotPlannerFactory.createPlannerFor(
            consentGranted = true,
            relayToken = "should-be-ignored-in-release"
        )
        assertTrue(planner is OfflineGeometryCopilotClient)
        assertEquals("offline-rule-diagnosis-v1", planner.providerId)
        val response = planner.evaluate(
            SpatialCopilotRequest.fromState(SpatialSpecState(), "diagnose case ALPHA")
        )
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, response.executionMode)
        assertEquals("ALPHA", response.computedProposal?.caseId)
    }
}
