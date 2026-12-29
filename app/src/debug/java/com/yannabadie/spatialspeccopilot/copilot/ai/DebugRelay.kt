package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.BuildConfig

/**
 * DEBUG-only relay hook: the fake transport exists only in the debug source set so the signed
 * release never contains it.
 */
object DebugRelay {
    fun relayTransport(): AiRelayTransport? =
        if (BuildConfig.AI_FAKE_RELAY) FakeAiRelayTransport() else null

    fun isFakeRelay(): Boolean = BuildConfig.AI_FAKE_RELAY
}
