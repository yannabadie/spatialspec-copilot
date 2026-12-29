package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiFeature
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiFeatureUrlValidationTest {

    @Test
    fun acceptsOnlyHttpsRunAppOrigins() {
        assertTrue(AiFeature.isAllowedRelayBaseUrl("" , debug = false))
        assertTrue(AiFeature.isAllowedRelayBaseUrl("", debug = true))
        assertTrue(
            AiFeature.isAllowedRelayBaseUrl(
                "https://spatialspec-relay-abc.run.app",
                debug = false
            )
        )
        assertTrue(
            AiFeature.isAllowedRelayBaseUrl(
                "https://spatialspec-relay-abc.run.app",
                debug = true
            )
        )
        assertTrue(
            AiFeature.isAllowedRelayBaseUrl(
                "https://spatialspec-relay-abc.run.app/",
                debug = false
            )
        )
        assertTrue(
            AiFeature.isAllowedRelayBaseUrl(
                "https://spatialspec-relay-abc.run.app:443",
                debug = false
            )
        )
    }

    @Test
    fun rejectsMaliciousRunAppUrlsInReleaseAndDebug() {
        val malicious = listOf(
            "https://attacker.example/fake.run.app",
            "https://attacker.example?x=.run.app",
            "https://attacker.example#.run.app",
            "https://user@a.run.app",
            "https://user@attacker.example/.run.app",
            "https://.run.app",
            "http://a.run.app",
            "https://a.run.app:8443",
            "https://a.run.app/v1",
            "https://a.run.app.evil.test",
            "https://run.app",
            "https://evil.run.app.attacker.test",
            "https://a.run.app?",
            "https://a.run.app#",
            "https://a.run.app?x=1",
            "https://a.run.app#frag",
            "https://[bad",
            " https://a.run.app",
            "https://a.run.app "
        )
        for (url in malicious) {
            assertFalse("release must reject $url", AiFeature.isAllowedRelayBaseUrl(url, debug = false))
            assertFalse("debug must reject $url", AiFeature.isAllowedRelayBaseUrl(url, debug = true))
        }
    }

    @Test
    fun debugLoopbackStaysRestrictedToLocalhost() {
        assertTrue(AiFeature.isAllowedRelayBaseUrl("http://127.0.0.1", debug = true))
        assertTrue(AiFeature.isAllowedRelayBaseUrl("http://127.0.0.1:8080", debug = true))
        assertTrue(AiFeature.isAllowedRelayBaseUrl("http://127.0.0.1:8080/v1", debug = true))
        assertFalse(AiFeature.isAllowedRelayBaseUrl("http://127.0.0.1:8080", debug = false))
        assertFalse(AiFeature.isAllowedRelayBaseUrl("http://localhost:8080", debug = true))
        assertFalse(AiFeature.isAllowedRelayBaseUrl("http://192.168.1.5:8080", debug = true))
        assertFalse(AiFeature.isAllowedRelayBaseUrl("http://127.0.0.1.evil.test", debug = true))
    }
}
