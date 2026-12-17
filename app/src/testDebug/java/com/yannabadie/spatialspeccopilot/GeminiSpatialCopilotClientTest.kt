package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.CopilotHttpResponse
import com.yannabadie.spatialspeccopilot.copilot.CopilotHttpTransport
import com.yannabadie.spatialspeccopilot.copilot.GeminiCopilotConfig
import com.yannabadie.spatialspeccopilot.copilot.GeminiSpatialCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.OfflineDeterministicCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotResponse
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import java.net.SocketTimeoutException
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiSpatialCopilotClientTest {

    @Test
    fun blankApiKey_makesZeroTransportCallsAndFallsBackOffline() {
        var transportCalls = 0
        val spyTransport = CopilotHttpTransport { _, _, _, _ ->
            transportCalls++
            error("Transport must not be invoked when apiKey is blank")
        }
        val client = GeminiSpatialCopilotClient(
            config = GeminiCopilotConfig(apiKey = "", endpoint = ""),
            transport = spyTransport
        )

        val state = SpatialSpecState()
        val response = runSuspend {
            client.generatePlan(
                SpatialCopilotRequest.fromState(
                    state,
                    "Slice along Y axis at 60% with 3D pins on LiDAR"
                )
            )
        }

        assertEquals(0, transportCalls)
        assertEquals(CopilotExecutionMode.OFFLINE_DETERMINISTIC, response.executionMode)
        assertEquals(OfflineDeterministicCopilotClient.PROVIDER_ID, response.providerId)

        val updated = SpatialSpecReducer.reduce(state, response.toExecutableAction())
        assertFalse(updated.showOnboarding)
        assertTrue(updated.sectionCutEnabled)
        assertEquals(SectionAxis.Y_AXIAL, updated.sectionAxis)
        assertEquals(60, updated.sectionPercent)
        assertTrue(updated.showMeasurementPins)
        assertEquals(PartId.LIDAR_DOME, updated.selectedPartId)
        assertEquals(CopilotExecutionMode.OFFLINE_DETERMINISTIC, updated.lastExecutionMode)
    }

    @Test
    fun http200FencedGeminiResponse_returnsLiveGeminiAndExecutesActions() {
        var capturedUrl = ""
        var capturedHeaders = emptyMap<String, String>()
        var capturedBody = ""
        val mockTransport = CopilotHttpTransport { url, headers, body, _ ->
            capturedUrl = url
            capturedHeaders = headers
            capturedBody = body
            CopilotHttpResponse(
                statusCode = 200,
                body = """
                    {
                      "candidates": [
                        {
                          "content": {
                            "parts": [
                              {
                                "text": "```json\n{\"headline\":\"Gemini Verified Rev B + Y Slice\",\"rationale\":\"Applied Rev B mitigation and Y axial slice at 65%.\",\"actions\":[{\"type\":\"SET_VARIANT\",\"variant\":\"REV_B\"},{\"type\":\"SET_EXPLODE\",\"factor\":0.40},{\"type\":\"SET_SECTION_CUT\",\"enabled\":true,\"axis\":\"Y\",\"depth\":0.65},{\"type\":\"SET_MEASUREMENT_PINS\",\"visible\":true},{\"type\":\"SELECT_PART\",\"partId\":\"M4-OPT-402\"}]}\n```"
                              }
                            ]
                          }
                        }
                      ]
                    }
                """.trimIndent()
            )
        }

        val client = GeminiSpatialCopilotClient(
            config = GeminiCopilotConfig(apiKey = "test-only-key-value", endpoint = ""),
            transport = mockTransport
        )
        val initial = SpatialSpecState()
        val response = runSuspend {
            client.generatePlan(
                SpatialCopilotRequest.fromState(
                    initial,
                    "Verify Rev B and slice Y at 65% on LiDAR"
                )
            )
        }

        assertEquals("gemini-4-neon", GeminiCopilotConfig.DEFAULT_MODEL)
        assertEquals(GeminiCopilotConfig.DEFAULT_ENDPOINT, capturedUrl)
        assertTrue(capturedUrl.contains("gemini-4-neon"))
        assertFalse(capturedUrl.contains("test-only-key-value"))
        assertEquals("test-only-key-value", capturedHeaders["x-goog-api-key"])
        assertTrue(capturedBody.contains("ORBITAL-DOCK-M4"))
        assertTrue(capturedBody.contains("REV_A_BASELINE"))

        assertEquals(CopilotExecutionMode.LIVE_GEMINI, response.executionMode)
        assertEquals(GeminiSpatialCopilotClient.PROVIDER_ID, response.providerId)
        assertEquals(5, response.actions.size)

        val next = SpatialSpecReducer.reduce(initial, response.toExecutableAction())
        assertFalse(next.showOnboarding)
        assertEquals(CopilotExecutionMode.LIVE_GEMINI, next.lastExecutionMode)
        assertEquals(DesignVariant.REV_B_MITIGATED, next.designVariant)
        assertEquals(40, next.explodePercent)
        assertTrue(next.sectionCutEnabled)
        assertEquals(SectionAxis.Y_AXIAL, next.sectionAxis)
        assertEquals(65, next.sectionPercent)
        assertTrue(next.showMeasurementPins)
        assertEquals(PartId.LIDAR_DOME, next.selectedPartId)
    }

    @Test
    fun http429AndHttp500_fallBackTransparentlyToOfflineDeterministic() {
        for (status in listOf(429, 500)) {
            val transport = CopilotHttpTransport { _, _, _, _ ->
                CopilotHttpResponse(statusCode = status, body = """{"error":"unavailable"}""")
            }
            val client = GeminiSpatialCopilotClient(
                config = GeminiCopilotConfig(apiKey = "dummy-key"),
                transport = transport
            )
            val response = runSuspend {
                client.generatePlan(
                    SpatialCopilotRequest.fromState(
                        SpatialSpecState(),
                        "Simulate Rev B mitigated geometry at 40% explode with 3D pins"
                    )
                )
            }
            assertEquals(
                "Expected offline fallback on HTTP $status",
                CopilotExecutionMode.OFFLINE_DETERMINISTIC,
                response.executionMode
            )
            assertTrue(response.actions.contains(SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED)))
        }
    }

    @Test
    fun demoRelay_usesOnlyLoopbackAndParsesFinalAnswerParts() {
        val transport = CopilotHttpTransport { url, headers, body, _ ->
            assertEquals(GeminiCopilotConfig.DEMO_RELAY_ENDPOINT, url)
            assertEquals(mapOf("Authorization" to "Bearer test-pairing"), headers)
            assertTrue(body.contains("Preset target=Rev B"))
            CopilotHttpResponse(200, """
                {"modelVersion":"gemini-4-neon","candidates":[{"finishReason":"STOP","content":{"parts":[
                    {"thought":true,"text":"private reasoning"},
                    {"text":"{\"headline\":\"Rev B"},
                    {"text":" verified\",\"actions\":[{\"type\":\"SET_VARIANT\",\"variant\":\"REV_B\"}]}"}
                ]}}]}
            """.trimIndent())
        }
        val client = GeminiSpatialCopilotClient(
            GeminiCopilotConfig(apiKey = "test-direct-key", endpoint = "https://example.test/", demoRelayToken = "test-pairing"),
            transport
        )
        val response = runSuspend {
            client.generatePlan(SpatialCopilotRequest.fromState(
                SpatialSpecState(), "Verify Rev B", CopilotScenarioId.SIMULATE_REV_B_MITIGATION
            ))
        }

        assertEquals(CopilotExecutionMode.LIVE_GEMINI, response.executionMode)
        assertEquals("Rev B verified", response.headline)
        assertEquals(listOf(SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED)), response.actions)
    }

    @Test
    fun unfinishedModelResponse_fallsBackWithoutApplyingPartialPlan() {
        val client = GeminiSpatialCopilotClient(
            GeminiCopilotConfig(demoRelayToken = "test-pairing"),
            CopilotHttpTransport { _, _, _, _ ->
                CopilotHttpResponse(200, """
                    {"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[
                        {"text":"{\"actions\":[{\"type\":\"SET_VARIANT\",\"variant\":\"REV_B\"}]}"}
                    ]}}]}
                """.trimIndent())
            }
        )
        val response = runSuspend {
            client.generatePlan(SpatialCopilotRequest.fromState(SpatialSpecState(), "Reset to nominal"))
        }

        assertEquals(CopilotExecutionMode.OFFLINE_DETERMINISTIC, response.executionMode)
        assertTrue(response.actions.contains(SpatialAction.ResetWorkspace))
    }

    @Test
    fun socketTimeoutException_fallsBackTransparentlyToOfflineDeterministic() {
        val transport = CopilotHttpTransport { _, _, _, _ ->
            throw SocketTimeoutException("Simulated Gemini timeout")
        }
        val client = GeminiSpatialCopilotClient(
            config = GeminiCopilotConfig(apiKey = "dummy-key", timeoutMs = 1500),
            transport = transport
        )

        val response = runSuspend {
            client.generatePlan(
                SpatialCopilotRequest.fromState(
                    SpatialSpecState(),
                    "Explode assembly to 80% and inspect berthing collar"
                )
            )
        }

        assertEquals(CopilotExecutionMode.OFFLINE_DETERMINISTIC, response.executionMode)
        assertTrue(response.actions.contains(SpatialAction.SelectPart(PartId.BASE_RING)))
        assertTrue(response.actions.contains(SpatialAction.SetExplodeFactor(0.80f)))
    }

    @Test
    fun malformedJsonEmptyActionsUnknownPartAndOutOfBoundsFactor_areStrictlyRejectedAndFallBack() {
        val invalidPayloads = listOf(
            "{not valid json",
            """{"candidates":[{"content":{"parts":[{"text":"{\"headline\":\"empty\",\"actions\":[]}"}]}}]}""",
            """{"candidates":[{"content":{"parts":[{"text":"{\"actions\":[{\"type\":\"SELECT_PART\",\"partId\":\"M4-FAKE-999\"}]}"}]}}]}""",
            """{"candidates":[{"content":{"parts":[{"text":"{\"actions\":[{\"type\":\"SET_EXPLODE\",\"factor\":1.45}]}"}]}}]}""",
            """{"candidates":[{"content":{"parts":[{"text":"{\"actions\":[{\"type\":\"DROP_TABLE\"}]}"}]}}]}"""
        )

        invalidPayloads.forEach { badPayload ->
            val transport = CopilotHttpTransport { _, _, _, _ ->
                CopilotHttpResponse(statusCode = 200, body = badPayload)
            }
            val client = GeminiSpatialCopilotClient(
                config = GeminiCopilotConfig(apiKey = "dummy-key"),
                transport = transport
            )
            val response = runSuspend {
                client.generatePlan(
                    SpatialCopilotRequest.fromState(
                        SpatialSpecState(),
                        "Slice X at 50%, explode 35% and show 3D pins on avionics"
                    )
                )
            }
            assertEquals(
                "Invalid Gemini payload must fall back offline: $badPayload",
                CopilotExecutionMode.OFFLINE_DETERMINISTIC,
                response.executionMode
            )
            assertEquals(OfflineDeterministicCopilotClient.PROVIDER_ID, response.providerId)
            assertTrue(response.actions.isNotEmpty())
        }
    }

    @Test
    fun serializeCompactState_producesDeterministicCompactJson() {
        val client = GeminiSpatialCopilotClient(
            config = GeminiCopilotConfig(apiKey = "")
        )
        val state = SpatialSpecReducer.reduceAll(
            SpatialSpecState(),
            listOf(
                SpatialAction.SetExplodeFactor(0.35f),
                SpatialAction.SetSectionCut(enabled = true, axis = SectionAxis.X_LATERAL, depth = 0.50f),
                SpatialAction.SetMeasurementPins(true)
            )
        )
        val json = client.serializeCompactState(state)
        assertFalse(json.contains("\n"))
        assertTrue(json.contains("\"assemblyId\":\"ORBITAL-DOCK-M4\""))
        assertTrue(json.contains("\"revision\":\"REV_A_BASELINE\""))
        assertTrue(json.contains("\"explodeFraction\":0.350"))
        assertTrue(json.contains("\"axis\":\"X_LATERAL\""))
        assertTrue(json.contains("\"code\":\"M4-AVN-210\""))
    }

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
