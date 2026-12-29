package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.HttpsAiRelayTransport
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class HttpsAiRelayTransportLoopbackGuardTest {

    @Test
    fun loopbackRejectedByDefaultInReleaseLikeConstruction() {
        for (url in listOf("http://127.0.0.1", "http://127.0.0.1:8080", "http://127.0.0.1:8080/v1")) {
            try {
                HttpsAiRelayTransport(url)
                fail("Default constructor must reject loopback URL: $url")
            } catch (_: IllegalArgumentException) {
                // Expected: loopback requires the explicit debug-only flag.
            }
        }
    }

    @Test
    fun loopbackAcceptedOnlyWithExplicitFlag() {
        assertNotNull(HttpsAiRelayTransport("http://127.0.0.1:8080", allowLoopback = true))
        assertNotNull(HttpsAiRelayTransport("http://127.0.0.1", allowLoopback = true))
    }

    @Test
    fun httpsRunAppAcceptedByDefault() {
        assertNotNull(HttpsAiRelayTransport("https://spatialspec-relay-abc.run.app"))
    }

    @Test
    fun featureGatePassesDebugFlagOnly() {
        val repo = listOf(File(".."), File(".")).first { File(it, "app/src/main").isDirectory }
        val feature = File(
            repo,
            "app/src/main/java/com/yannabadie/spatialspeccopilot/copilot/ai/AiFeature.kt"
        ).readText()
        assertTrue(feature.contains("allowLoopback = BuildConfig.DEBUG"))
    }
}
