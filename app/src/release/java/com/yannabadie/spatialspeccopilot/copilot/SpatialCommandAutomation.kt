package com.yannabadie.spatialspeccopilot.copilot

import android.content.Context

/**
 * RELEASE build: no broadcast automation receiver is registered and no command-Action surface
 * is compiled into the release APK. The judge path uses the on-screen UI / official simulated input.
 */
fun attachSpatialCommandAutomation(
    @Suppress("UNUSED_PARAMETER") context: Context,
    @Suppress("UNUSED_PARAMETER") callbacks: SpatialCommandCallbacks
): () -> Unit = {}
