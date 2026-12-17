package com.yannabadie.spatialspeccopilot.content

import androidx.compose.runtime.Composable

/**
 * Release source-set stub: no debug Gemini consent controls or relay strings exist in the
 * offline release build.
 */
@Composable
fun DebugGeminiCard(
    debugGeminiConsent: Boolean,
    debugRelayTokenPresent: Boolean,
    onToggleDebugGeminiConsent: (Boolean) -> Unit
) = Unit
