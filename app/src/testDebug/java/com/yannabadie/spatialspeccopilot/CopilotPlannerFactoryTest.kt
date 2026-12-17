package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.CopilotHttpResponse
import com.yannabadie.spatialspeccopilot.copilot.CopilotPlannerFactory
import com.yannabadie.spatialspeccopilot.copilot.GeminiCopilotConfig
import com.yannabadie.spatialspeccopilot.copilot.GeminiSpatialCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CopilotPlannerFactoryTest {

    @Test
    fun debugFactory_onlyEnablesGeminiWithExplicitConsentAndRelayToken() {
        assertTrue(CopilotPlannerFactory.SUPPORTS_LIVE_GEMINI)
        val noConsent = CopilotPlannerFactory.createPlannerFor(consentGranted = false, relayToken = "loopback-token")
        assertTrue(noConsent is OfflineGeometryCopilotClient)
        assertEquals("offline-rule-diagnosis-v1", noConsent.providerId)

        val noToken = CopilotPlannerFactory.createPlannerFor(consentGranted = true, relayToken = "   ")
        assertTrue(noToken is OfflineGeometryCopilotClient)

        val consented = CopilotPlannerFactory.createPlannerFor(consentGranted = true, relayToken = "loopback-token")
        assertTrue(consented is GeminiSpatialCopilotClient)
    }

    @Test
    fun geminiBlankKeyDiagnosis_usesComputedFallbackAndNeverCallsTransport() {
        var transportCalls = 0
        val client = GeminiSpatialCopilotClient(
            config = GeminiCopilotConfig(apiKey = "", demoRelayToken = ""),
            transport = { _, _, _, _ ->
                transportCalls++
                error("Transport must not be invoked without key or relay consent")
            }
        )
        val response = runSuspend {
            client.generatePlan(SpatialCopilotRequest.fromState(SpatialSpecState(), "diagnose case ALPHA"))
        }
        assertEquals(0, transportCalls)
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, response.executionMode)
        assertEquals("offline-rule-diagnosis-v1", response.providerId)
        assertTrue(response.computedProposal?.caseId == "ALPHA")
        assertTrue(response.rationale.contains("OFFLINE · COMPUTED (fallback:"))
        assertFalse(response.dslStatements.any { it.startsWith("EXEC_PLAN") })
    }

    @Test
    fun geminiDiagnosisFailure_fallsBackToComputedProposalWithExplicitLabel() {
        val client = GeminiSpatialCopilotClient(
            config = GeminiCopilotConfig(apiKey = "unit-test-key"),
            transport = { _, _, _, _ -> CopilotHttpResponse(503, "relay offline") }
        )
        val response = runSuspend {
            client.generatePlan(SpatialCopilotRequest.fromState(SpatialSpecState(), "diagnose case BETA"))
        }
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, response.executionMode)
        assertEquals("BETA", response.computedProposal?.caseId)
        assertTrue(response.rationale.contains("fallback: Gemini unavailable"))
        assertTrue(response.toProposalAction() != null)
    }

    @Test
    fun geminiLiveJsonParserStillHandlesSnapAndScale() {
        val client = GeminiSpatialCopilotClient(
            config = GeminiCopilotConfig(apiKey = "unit-test-mock-key"),
            transport = { _, _, _, _ ->
                CopilotHttpResponse(
                    statusCode = 200,
                    body = """{"headline":"Tabletop Lock","rationale":"Anchored on plane","actions":[{"type":"SNAP_TO_SURFACE"},{"type":"SET_SCALE","scale":1.35}]}"""
                )
            }
        )
        val response = runSuspend {
            client.generatePlan(
                SpatialCopilotRequest.fromState(SpatialSpecState(), "Place on table at 1.35x")
            )
        }
        val after = SpatialSpecReducer.reduce(SpatialSpecState(), response.toExecutableAction())
        assertTrue(after.isSurfaceLocked)
        assertEquals(1.35f, after.assemblyScale, 0.001f)
    }

    private fun <T> runSuspend(block: suspend () -> T): T {
        var outcome: Result<T>? = null
        block.startCoroutine(object : Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<T>) {
                outcome = result
            }
        })
        return outcome!!.getOrThrow()
    }
}
