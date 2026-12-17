package com.yannabadie.spatialspeccopilot.copilot

import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.SpatialAction

/** Main-source contract passed to the source-set-specific automation receiver provider. */
data class SpatialCommandCallbacks(
    val onPrompt: (String, CopilotScenarioId?) -> Unit,
    val onScenario: (CopilotScenarioId) -> Unit,
    val onAction: (SpatialAction) -> Unit
)
