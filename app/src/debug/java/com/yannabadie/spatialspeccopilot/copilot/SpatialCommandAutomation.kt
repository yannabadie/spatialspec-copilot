package com.yannabadie.spatialspeccopilot.copilot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.scene.SurfaceProbeConfig

const val ACTION_SPATIAL_COMMAND = "com.yannabadie.spatialspeccopilot.ACTION_SPATIAL_COMMAND"

/**
 * DEBUG-only ADB automation receiver. Release builds have no receiver and no exported
 * command surface; the judge path uses the on-screen UI and the official simulated input.
 */
fun attachSpatialCommandAutomation(
    context: Context,
    callbacks: SpatialCommandCallbacks
): () -> Unit {
    val appContext = context.applicationContext
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != ACTION_SPATIAL_COMMAND) return
            val cmd = intent.getStringExtra("cmd")?.trim()

            val directPrompt = intent.getStringExtra("prompt")?.trim()
            if (!directPrompt.isNullOrEmpty() && (cmd.isNullOrEmpty() || cmd.equals("PROMPT", ignoreCase = true))) {
                callbacks.onPrompt(directPrompt, null)
                return
            }
            if (cmd != null && cmd.startsWith("prompt=", ignoreCase = true)) {
                val promptText = cmd.substringAfter("=").trim()
                if (promptText.isNotEmpty()) {
                    callbacks.onPrompt(promptText, null)
                }
                return
            }
            if (cmd.equals("PROMPT", ignoreCase = true)) {
                callbacks.onPrompt(directPrompt.orEmpty(), null)
                return
            }
            if (cmd.equals("SCENARIO", ignoreCase = true) ||
                cmd.equals("RUN_SCENARIO", ignoreCase = true)
            ) {
                val rawScenario = intent.getStringExtra("scenario")?.trim()
                val matched = CopilotScenarioId.entries.firstOrNull {
                    it.name.equals(rawScenario, ignoreCase = true)
                }
                if (matched != null) {
                    callbacks.onScenario(matched)
                }
                return
            }
            if (cmd.equals("SURFACE_PROBE", ignoreCase = true)) {
                val probe = intent.getStringExtra("probe")?.trim()
                val config = SurfaceProbeConfig.parse(probe) ?: SurfaceProbeConfig.BOTH
                callbacks.onAction(SpatialAction.SetSurfaceProbeConfig(config, rescan = true))
                return
            }
            if (cmd.equals("SURFACE_SCAN", ignoreCase = true)) {
                callbacks.onAction(SpatialAction.RequestSurfaceScan)
                return
            }
            if (cmd.equals("VIEWER_POSE", ignoreCase = true)) {
                val x = intent.getStringExtra("x")?.trim()?.toFloatOrNull() ?: 0f
                val z = intent.getStringExtra("z")?.trim()?.toFloatOrNull() ?: 0f
                callbacks.onAction(SpatialAction.UpdateViewerPose(x, z, poseAvailable = true))
                return
            }
            if (cmd.equals("SET_VARIANT", ignoreCase = true)) {
                val raw = intent.getStringExtra("value")?.trim().orEmpty()
                val variant = if (raw.contains("B", ignoreCase = true)) {
                    DesignVariant.REV_B_MITIGATED
                } else {
                    DesignVariant.REV_A_BASELINE
                }
                callbacks.onAction(SpatialAction.SetDesignVariant(variant))
                return
            }
            if (cmd.equals("SET_EXPLODE", ignoreCase = true)) {
                val value = intent.getStringExtra("value")?.trim()?.toFloatOrNull() ?: 0f
                callbacks.onAction(SpatialAction.SetExplodeFactor(value))
                return
            }
            if (cmd.equals("SET_SCALE", ignoreCase = true)) {
                val value = intent.getStringExtra("value")?.trim()?.toFloatOrNull() ?: 1f
                callbacks.onAction(SpatialAction.SetAssemblyScale(value))
                return
            }
            if (cmd.equals("MOVE_AVN", ignoreCase = true)) {
                val dxMm = intent.getStringExtra("dx_mm")?.trim()?.toFloatOrNull() ?: 0f
                val dyMm = intent.getStringExtra("dy_mm")?.trim()?.toFloatOrNull() ?: 0f
                callbacks.onAction(
                    SpatialAction.ManuallyMoveAvionics(
                        deltaXMeters = dxMm / 1000f,
                        deltaYMeters = dyMm / 1000f,
                        modality = com.yannabadie.spatialspeccopilot.scene.SpatialInputModality.HAND_RAY_PINCH
                    )
                )
                return
            }
            if (cmd.equals("CASE_DIAGNOSE", ignoreCase = true)) {
                val caseName = intent.getStringExtra("case")?.trim().orEmpty().ifBlank { "ALPHA" }
                val extraOverrides = listOf(
                    "avn_dx_mm" to intent.getStringExtra("avn_dx_mm"),
                    "opt_y_mm" to intent.getStringExtra("opt_y_mm"),
                    "target_margin_mm" to intent.getStringExtra("target_margin_mm"),
                    "required_r1_mm" to intent.getStringExtra("required_r1_mm"),
                    "required_r2_mm" to intent.getStringExtra("required_r2_mm")
                ).mapNotNull { (key, value) ->
                    if (value.isNullOrBlank()) null else "$key=${value.trim()}"
                }
                val prompt = buildString {
                    append("diagnose case ").append(caseName)
                    if (extraOverrides.isNotEmpty()) {
                        append(' ')
                        append(extraOverrides.joinToString(" "))
                    }
                }
                callbacks.onPrompt(prompt, null)
                return
            }
            if (cmd.equals("CASE_STEP", ignoreCase = true)) {
                val key = intent.getStringExtra("key")?.trim()
                val delta = intent.getStringExtra("delta_mm")?.trim()?.toFloatOrNull()
                    ?: if (intent.hasExtra("delta_mm")) intent.getFloatExtra("delta_mm", 0f) else null
                if (key != null && delta != null) {
                    callbacks.onPrompt("diagnose case CUSTOM step key=$key delta_mm=$delta", null)
                }
                return
            }
            if (cmd.equals("CASE_OVERRIDE", ignoreCase = true)) {
                val overrides = LinkedHashMap<String, Float>()
                listOf(
                    "avn_dx_mm",
                    "opt_y_mm",
                    "target_margin_mm",
                    "required_r1_mm",
                    "required_r2_mm"
                ).forEach { key ->
                    val raw = intent.getStringExtra(key)?.trim()
                    raw?.toFloatOrNull()?.let { overrides[key] = it }
                }
                if (overrides.isNotEmpty()) {
                    callbacks.onAction(SpatialAction.SetGeometryCaseOverrides(overrides))
                }
                return
            }
            if (cmd.equals("DIAGNOSIS_CONFIRM", ignoreCase = true)) {
                callbacks.onAction(SpatialAction.ConfirmCopilotProposal)
                return
            }
            if (cmd.equals("DIAGNOSIS_DISMISS", ignoreCase = true)) {
                callbacks.onAction(SpatialAction.DismissCopilotProposal)
                return
            }
            val part = intent.getStringExtra("part")
            val axis = intent.getStringExtra("axis")
            val variant = intent.getStringExtra("variant")
            val onboarding = intent.getStringExtra("onboarding")
            val surface = intent.getStringExtra("surface")
            val hover = intent.getStringExtra("hover")
            val modality = intent.getStringExtra("modality")
            val audio = intent.getStringExtra("audio")
            val ambient = intent.getStringExtra("ambient")
            val sfxTest = intent.getStringExtra("sfx_test")
            val signoff = intent.getStringExtra("signoff")
            val value = if (intent.hasExtra("value")) intent.getFloatExtra("value", 0f) else null
            val offsetX = if (intent.hasExtra("offset_x")) intent.getFloatExtra("offset_x", 0f) else null
            val offsetZ = if (intent.hasExtra("offset_z")) intent.getFloatExtra("offset_z", 0f) else null
            val pitch = if (intent.hasExtra("pitch")) intent.getFloatExtra("pitch", 0f) else null
            val scale = if (intent.hasExtra("scale")) intent.getFloatExtra("scale", 1f) else null

            SpatialSpecReducer.parseExternalCommand(
                command = cmd,
                partName = part,
                value = value,
                axisName = axis,
                variantName = variant,
                onboardingMode = onboarding,
                surfaceMode = surface,
                offsetX = offsetX,
                offsetZ = offsetZ,
                pitchValue = pitch,
                scaleValue = scale,
                hoverPartName = hover,
                modalityName = modality,
                audioMode = audio,
                ambientMode = ambient,
                sfxTestName = sfxTest,
                signoffMode = signoff
            )?.let { action ->
                callbacks.onAction(action)
            }
        }
    }
    ContextCompat.registerReceiver(
        appContext,
        receiver,
        IntentFilter(ACTION_SPATIAL_COMMAND),
        null,
        null,
        ContextCompat.RECEIVER_EXPORTED
    )
    return { runCatching { appContext.unregisterReceiver(receiver) } }
}
