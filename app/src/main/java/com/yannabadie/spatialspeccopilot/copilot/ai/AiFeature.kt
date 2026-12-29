package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.BuildConfig
import java.net.URI

/**
 * Single feature gate for the Gemini card.
 *
 * [relayTransport] prefers the debug-only fake relay, then the real HTTPS transport only when a
 * relay base URL was configured at build time. With the default empty URL it returns null and the
 * live controls stay hidden. Recorded proposals remain available offline.
 */
object AiFeature {
    fun relayTransport(): AiRelayTransport? {
        DebugRelay.relayTransport()?.let { return it }
        val baseUrl = BuildConfig.AI_RELAY_BASE_URL
        if (baseUrl.isEmpty() || !isAllowedRelayBaseUrl(baseUrl, BuildConfig.DEBUG)) return null
        return HttpsAiRelayTransport(baseUrl, allowLoopback = BuildConfig.DEBUG)
    }

    fun liveAvailable(): Boolean = relayTransport() != null

    fun isFakeRelayVisible(): Boolean = DebugRelay.isFakeRelay()

    /**
     * Empty means no transport. A configured relay must be an HTTPS Cloud Run host, except in
     * debug builds where a numeric loopback address is allowed for local tests.
     */
    fun isAllowedRelayBaseUrl(url: String, debug: Boolean): Boolean {
        if (url.isEmpty()) return true
        if (isHttpsRunAppUrl(url)) return true
        if (!debug) return false
        if (url == "http://127.0.0.1") return true
        return url.startsWith("http://127.0.0.1:") || url.startsWith("http://127.0.0.1/")
    }

    private fun isHttpsRunAppUrl(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }
        val host = uri.host
        return uri.scheme == "https" &&
            uri.userInfo == null &&
            uri.query == null &&
            uri.fragment == null &&
            (uri.path.isNullOrEmpty() || uri.path == "/") &&
            (uri.port == -1 || uri.port == 443) &&
            host != null &&
            host.endsWith(".run.app") &&
            host.length > ".run.app".length
    }
}
