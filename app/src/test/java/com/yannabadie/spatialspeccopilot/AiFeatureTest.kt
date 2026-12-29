package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiFeature
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiFeatureTest {

    @Test
    fun withoutTransportLiveIsHidden() {
        assertNull(AiFeature.relayTransport())
        assertFalse(AiFeature.liveAvailable())
        assertFalse(AiFeature.isFakeRelayVisible())
    }

    @Test
    fun onlyRunAppOrDebugLoopback() {
        assertTrue(AiFeature.isAllowedRelayBaseUrl("", debug = false))
        assertTrue(AiFeature.isAllowedRelayBaseUrl("", debug = true))
        assertTrue(AiFeature.isAllowedRelayBaseUrl("https://picospace-relay-abc.run.app", debug = false))
        assertTrue(AiFeature.isAllowedRelayBaseUrl("https://picospace-relay-abc.run.app", debug = true))

        assertFalse(AiFeature.isAllowedRelayBaseUrl("http://picospace-relay-abc.run.app", debug = false))
        assertFalse(AiFeature.isAllowedRelayBaseUrl("https://picospace-relay-abc.example.com", debug = false))
        assertFalse(AiFeature.isAllowedRelayBaseUrl("https://evil.run.app.attacker.test", debug = false))
        assertFalse(AiFeature.isAllowedRelayBaseUrl("http://127.0.0.1:8080", debug = false))
        assertFalse(AiFeature.isAllowedRelayBaseUrl("http://localhost:8080", debug = true))
        assertFalse(AiFeature.isAllowedRelayBaseUrl("http://192.168.1.5:8080", debug = true))

        assertTrue(AiFeature.isAllowedRelayBaseUrl("http://127.0.0.1", debug = true))
        assertTrue(AiFeature.isAllowedRelayBaseUrl("http://127.0.0.1:8080", debug = true))
        assertTrue(AiFeature.isAllowedRelayBaseUrl("http://127.0.0.1:8080/v1", debug = true))
        assertFalse(AiFeature.isAllowedRelayBaseUrl("http://127.0.0.1.evil.test", debug = true))
    }
}
