package com.yannabadie.spatialspeccopilot.copilot

import android.content.Context
import java.io.File

/**
 * DEBUG-only planner factory.
 *
 * Live Gemini is opt-in: it is only constructed when BOTH
 *  1. the user explicitly enabled debug relay consent (off by default), and
 *  2. a loopback demo relay token exists in no_backup/copilot-relay-token.
 * Otherwise the release-grade offline computed planner is used and no network path exists.
 */
object CopilotPlannerFactory {
    const val SUPPORTS_LIVE_GEMINI: Boolean = true
    private const val PREFS_NAME = "copilot_debug_consent"
    private const val PREFS_KEY = "live_gemini_enabled"
    private const val RELAY_TOKEN_FILE = "copilot-relay-token"

    fun loadConsent(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREFS_KEY, false)

    fun saveConsent(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(PREFS_KEY, enabled)
            .apply()
    }

    fun readRelayToken(context: Context): String =
        runCatching { File(context.noBackupFilesDir, RELAY_TOKEN_FILE).readText().trim() }
            .getOrDefault("")

    fun relayTokenPresent(context: Context): Boolean = readRelayToken(context).isNotEmpty()

    fun createPlanner(context: Context, consentGranted: Boolean): SpatialCopilotClient =
        createPlannerFor(consentGranted, readRelayToken(context))

    fun createPlannerFor(consentGranted: Boolean, relayToken: String): SpatialCopilotClient {
        val token = relayToken.trim()
        return if (consentGranted && token.isNotEmpty()) {
            GeminiSpatialCopilotClient(
                config = GeminiCopilotConfig(
                    demoRelayToken = token,
                    timeoutMs = GeminiCopilotConfig.DEMO_RELAY_TIMEOUT_MS
                ),
                fallbackClient = OfflineGeometryCopilotClient()
            )
        } else {
            OfflineGeometryCopilotClient()
        }
    }
}
