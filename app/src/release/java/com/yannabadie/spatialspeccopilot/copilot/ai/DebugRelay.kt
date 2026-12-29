package com.yannabadie.spatialspeccopilot.copilot.ai

/** RELEASE build: no debug relay and no fake transport. */
object DebugRelay {
    fun relayTransport(): AiRelayTransport? = null

    fun isFakeRelay(): Boolean = false
}
