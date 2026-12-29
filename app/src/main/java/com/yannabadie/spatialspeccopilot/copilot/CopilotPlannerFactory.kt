package com.yannabadie.spatialspeccopilot.copilot

import android.content.Context

/**
 * Planner factory: offline rule-based computed planner only.
 * The optional Gemini proposals do not use it: their code is in `copilot/ai/`.
 */
object CopilotPlannerFactory {
    const val SUPPORTS_LIVE_GEMINI: Boolean = false

    fun loadConsent(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = false

    fun saveConsent(
        @Suppress("UNUSED_PARAMETER") context: Context,
        @Suppress("UNUSED_PARAMETER") enabled: Boolean
    ) = Unit

    fun readRelayToken(@Suppress("UNUSED_PARAMETER") context: Context): String = ""

    fun relayTokenPresent(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = false

    fun createPlanner(
        @Suppress("UNUSED_PARAMETER") context: Context,
        @Suppress("UNUSED_PARAMETER") consentGranted: Boolean
    ): SpatialCopilotClient = OfflineGeometryCopilotClient()

    fun createPlannerFor(
        @Suppress("UNUSED_PARAMETER") consentGranted: Boolean,
        @Suppress("UNUSED_PARAMETER") relayToken: String
    ): SpatialCopilotClient = OfflineGeometryCopilotClient()
}
