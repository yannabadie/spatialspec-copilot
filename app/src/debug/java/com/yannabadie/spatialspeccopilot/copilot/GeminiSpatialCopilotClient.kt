package com.yannabadie.spatialspeccopilot.copilot

import com.yannabadie.spatialspeccopilot.BuildConfig
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GeminiCopilotConfig(
    val apiKey: String = BuildConfig.GEMINI_API_KEY,
    val endpoint: String = BuildConfig.GEMINI_ENDPOINT,
    val timeoutMs: Int = DEFAULT_TIMEOUT_MS,
    val demoRelayToken: String = ""
) {
    fun effectiveEndpoint(): String =
        if (demoRelayToken.isNotBlank()) DEMO_RELAY_ENDPOINT else endpoint.trim().ifEmpty { DEFAULT_ENDPOINT }

    companion object {
        const val DEFAULT_TIMEOUT_MS: Int = 6_000
        const val DEFAULT_MODEL: String = "gemini-4-neon"
        const val DEFAULT_ENDPOINT: String =
            "https://generativelanguage.googleapis.com/v1beta/models/$DEFAULT_MODEL:generateContent"
        const val DEMO_RELAY_ENDPOINT: String = "http://127.0.0.1:18765/generate"
        const val DEMO_RELAY_TIMEOUT_MS: Int = 20_000
    }
}

data class CopilotHttpResponse(
    val statusCode: Int,
    val body: String
)

fun interface CopilotHttpTransport {
    suspend fun postJson(
        url: String,
        headers: Map<String, String>,
        body: String,
        timeoutMs: Int
    ): CopilotHttpResponse
}

class UrlConnectionCopilotTransport : CopilotHttpTransport {
    override suspend fun postJson(
        url: String,
        headers: Map<String, String>,
        body: String,
        timeoutMs: Int
    ): CopilotHttpResponse = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            headers.forEach { (key, value) ->
                connection.setRequestProperty(key, value)
            }
            connection.outputStream.use { out ->
                out.write(body.toByteArray(StandardCharsets.UTF_8))
                out.flush()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = if (stream != null) {
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            CopilotHttpResponse(statusCode = code, body = responseText)
        } finally {
            connection.disconnect()
        }
    }
}

class GeminiSpatialCopilotClient(
    private val config: GeminiCopilotConfig = GeminiCopilotConfig(),
    private val transport: CopilotHttpTransport = UrlConnectionCopilotTransport(),
    private val fallbackClient: SpatialCopilotClient = OfflineGeometryCopilotClient()
) : SpatialCopilotClient {

    override val providerId: String = PROVIDER_ID
    override val isOfflineCapable: Boolean = true
    override val presetScenarios: List<CopilotScenarioPrompt>
        get() = fallbackClient.presetScenarios

    override fun evaluate(request: SpatialCopilotRequest): SpatialCopilotResponse =
        fallbackClient.evaluate(request)

    override suspend fun generatePlan(request: SpatialCopilotRequest): SpatialCopilotResponse {
        val headers = when {
            config.demoRelayToken.isNotBlank() -> mapOf("Authorization" to "Bearer ${config.demoRelayToken}")
            config.apiKey.isNotBlank() -> mapOf("x-goog-api-key" to config.apiKey.trim())
            else -> return offlineFallbackResponse(request, "no API key or debug relay consent")
        }

        return try {
            val payload = buildGeminiRequestBody(request)
            val response = transport.postJson(
                url = config.effectiveEndpoint(),
                headers = headers,
                body = payload,
                timeoutMs = config.timeoutMs
            )
            if (response.statusCode != HTTP_OK || response.body.isBlank()) {
                return offlineFallbackResponse(request, "Gemini unavailable")
            }
            parseGeminiResponse(
                rawBody = response.body,
                userPrompt = request.prompt,
                scenarioHint = request.scenarioHint
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            offlineFallbackResponse(request, "Gemini unavailable")
        }
    }

    private fun offlineFallbackResponse(
        request: SpatialCopilotRequest,
        reason: String
    ): SpatialCopilotResponse {
        val base = fallbackClient.evaluate(request)
        return if (base.computedProposal != null) {
            val note = "OFFLINE · COMPUTED (fallback: $reason) — "
            base.copy(
                rationale = note + base.rationale,
                computedProposal = base.computedProposal.copy(
                    rationale = note + base.computedProposal.rationale
                )
            )
        } else {
            base
        }
    }

    fun serializeCompactState(state: SpatialSpecState): String {
        val partsJson = state.activeParts.joinToString(separator = ",") { part ->
            val primary = part.primaryClearance
            buildString {
                append("{\"id\":")
                append(PureKotlinJson.quote(part.id.name))
                append(",\"code\":")
                append(PureKotlinJson.quote(part.code))
                append(",\"marginMm\":")
                append(formatFloat(primary.marginMm, 1))
                append(",\"status\":")
                append(PureKotlinJson.quote(part.worstStatus.name))
                append("}")
            }
        }
        return buildString {
            append("{\"assemblyId\":")
            append(PureKotlinJson.quote(SpatialSpecCatalog.ASSEMBLY_ID))
            append(",\"revision\":")
            append(PureKotlinJson.quote(state.designVariant.name))
            append(",\"selectedPart\":{\"id\":")
            append(PureKotlinJson.quote(state.selectedPartId.name))
            append(",\"code\":")
            append(PureKotlinJson.quote(state.selectedPart.code))
            append("},\"explodeFraction\":")
            append(formatFloat(state.explodeFactor.coerceIn(0f, 1f), 3))
            append(",\"clearanceZones\":")
            append(state.showClearanceZones)
            append(",\"measurementPins\":")
            append(state.showMeasurementPins)
            append(",\"turntableYawDeg\":")
            append(formatFloat(state.turntableYawDeg, 1))
            append(",\"turntablePitchDeg\":")
            append(formatFloat(state.turntablePitchDeg, 1))
            append(",\"assemblyScale\":")
            append(formatFloat(state.assemblyScale, 2))
            append(",\"surfaceMode\":")
            append(PureKotlinJson.quote(state.surfacePlacementMode.name))
            append(",\"section\":{\"enabled\":")
            append(state.sectionCutEnabled)
            append(",\"axis\":")
            append(PureKotlinJson.quote(state.sectionAxis.name))
            append(",\"offset\":")
            append(formatFloat(state.sectionDepth.coerceIn(0f, 1f), 3))
            append(",\"planeMeters\":")
            append(formatFloat(state.sectionPlaneMeters, 3))
            append("},\"parts\":[")
            append(partsJson)
            append("]}")
        }
    }

    fun buildGeminiRequestBody(request: SpatialCopilotRequest): String {
        val compactStateJson = request.state?.let { serializeCompactState(it) }
            ?: serializeCompactSnapshot(request.snapshot)
        val expectedOutcome = presetScenarios.find { it.id == request.scenarioHint }?.expectedOutcomeSummary
        val instruction = buildString {
            append("You are SpatialSpec Copilot for PICO OS 6 engineering CAD inspection. ")
            append("Return ONLY valid JSON matching {\"headline\":string,\"rationale\":string,\"actions\":[...]}. ")
            append("Each action is an object with a type and the named parameters below. ")
            append("Prefer absolute SET actions. Use the actual CAD state and never invent measurements. ")
            append("Allowed action types: SELECT_PART(partId), SET_EXPLODE(factor 0..1), TOGGLE_EXPLODE, ")
            append("SET_CLEARANCE_ZONES(visible), TOGGLE_CLEARANCE_ZONES, SET_MEASUREMENT_PINS(visible), ")
            append("TOGGLE_MEASUREMENT_PINS, SET_SECTION_CUT(enabled,axis,depth 0..1), TOGGLE_SECTION_CUT, ")
            append("SET_SECTION_AXIS(axis), SET_SECTION_DEPTH(depth 0..1), SET_VARIANT(variant), TOGGLE_VARIANT, ")
            append("FOCUS_CRITICAL_GAP, ROTATE_YAW(deltaYawDeg), SET_YAW(yawDeg), RESET_STAGE. ")
            append("Known partIds: BASE_RING, CORE_MANIFOLD, AVIONICS_BAY, THERMAL_RADIATOR, LIDAR_DOME. ")
            append("Use axis X, Y, or Z and variant REV_A or REV_B. ")
            append("State=").append(compactStateJson).append(" ")
            if (expectedOutcome != null) append("Preset target=").append(expectedOutcome).append(". ")
            append("Prompt=").append(PureKotlinJson.quote(request.prompt))
        }
        return buildString {
            append("{\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":")
            append(PureKotlinJson.quote(instruction))
            append("}]}],\"generationConfig\":{\"responseMimeType\":\"application/json\",\"temperature\":0.1}}")
        }
    }

    fun parseGeminiResponse(
        rawBody: String,
        userPrompt: String,
        scenarioHint: CopilotScenarioId? = null
    ): SpatialCopilotResponse {
        val rootObj = PureKotlinJson.parse(rawBody).asObjectOrThrow("Gemini root payload must be a JSON object")
        val planObj = if (rootObj.containsKey("candidates")) {
            val candidates = rootObj.requireArray("candidates")
            require(candidates.isNotEmpty()) { "Gemini candidates array is empty" }
            val firstCandidate = candidates.first().asObjectOrThrow("Candidate must be a JSON object")
            val finishReason = firstCandidate.optionalNonBlankString("finishReason")
            require(finishReason == null || finishReason == "STOP") { "Gemini did not complete the plan" }
            val content = firstCandidate.requireObject("content")
            val parts = content.requireArray("parts")
            val text = parts.mapNotNull { rawPart ->
                val part = rawPart.asObjectOrThrow("Part must be a JSON object")
                if (part.optionalBoolean("thought") == true || !part.containsKey("text")) null
                else part.requireString("text")
            }.joinToString("")
            val unwrappedJson = unwrapMarkdownCodeFence(text)
            PureKotlinJson.parse(unwrappedJson).asObjectOrThrow("Gemini candidate text must be a JSON object")
        } else {
            rootObj
        }

        val actionsArray = planObj.requireArray("actions")
        require(actionsArray.size in 1..16) { "Gemini plan must contain 1 to 16 actions" }
        val parsedActions = actionsArray.mapIndexed { idx, elem ->
            parseSpatialAction(elem.asObjectOrThrow("Action[$idx] must be a JSON object"))
        }

        val headline = planObj.optionalNonBlankString("headline")
            ?: "Gemini Spatial Plan Executed · ${parsedActions.size} DSL Ops"
        val rationale = planObj.optionalNonBlankString("rationale")
            ?: planObj.optionalNonBlankString("summary")
            ?: "Validated ${parsedActions.size} live Gemini spatial actions for \"$userPrompt\"."
        val scenarioId = scenarioHint ?: inferScenarioCategory(parsedActions, userPrompt)
        val intentId = planObj.optionalNonBlankString("intentId") ?: LIVE_INTENT_ID

        return SpatialCopilotResponse(
            providerId = PROVIDER_ID,
            executionMode = CopilotExecutionMode.LIVE_GEMINI,
            scenarioId = scenarioId,
            intentId = intentId,
            userPrompt = userPrompt,
            headline = headline,
            rationale = rationale,
            actions = parsedActions
        )
    }

    private fun serializeCompactSnapshot(snapshot: CopilotStateSnapshot): String =
        buildString {
            append("{\"assemblyId\":")
            append(PureKotlinJson.quote(snapshot.assemblyId))
            append(",\"revision\":")
            append(PureKotlinJson.quote(snapshot.activeVariant.name))
            append(",\"selectedPart\":{\"code\":")
            append(PureKotlinJson.quote(snapshot.selectedPartCode))
            append("},\"explodeFraction\":")
            append(formatFloat((snapshot.explodePercent / 100f).coerceIn(0f, 1f), 3))
            append(",\"clearanceZones\":")
            append(snapshot.clearanceZonesVisible)
            append(",\"measurementPins\":")
            append(snapshot.measurementPinsVisible)
            append(",\"section\":{\"enabled\":")
            append(snapshot.sectionCutEnabled)
            append(",\"axis\":")
            append(PureKotlinJson.quote(snapshot.sectionAxis.name))
            append(",\"offset\":")
            append(formatFloat((snapshot.sectionPercent / 100f).coerceIn(0f, 1f), 3))
            append("}}")
        }

    private fun parseSpatialAction(obj: PureKotlinJson.JsonObject): SpatialAction {
        val rawType = (obj.optionalNonBlankString("type") ?: obj.optionalNonBlankString("action"))
            ?: throw IllegalArgumentException("Action missing type")
        val normalizedType = rawType.trim().uppercase(Locale.US).replace('-', '_')

        return when (normalizedType) {
            "SELECT_PART", "SELECT" -> {
                val rawPart = obj.optionalNonBlankString("partId")
                    ?: obj.optionalNonBlankString("part")
                    ?: obj.optionalNonBlankString("target")
                    ?: throw IllegalArgumentException("SELECT_PART missing partId")
                SpatialAction.SelectPart(parseKnownPartId(rawPart))
            }

            "TOGGLE_EXPLODE", "TOGGLE_EXPLODED_VIEW", "EXPLODE" ->
                SpatialAction.ToggleExplodedView

            "SET_EXPLODE", "SET_EXPLODE_FACTOR", "EXPLODE_FACTOR" -> {
                val factor = obj.requireFiniteFloat("factor", "value", "explodeFraction")
                require(factor in 0.0f..1.0f) { "SET_EXPLODE factor out of bounds [0..1]: $factor" }
                SpatialAction.SetExplodeFactor(factor)
            }

            "TOGGLE_CLEARANCE_ZONES", "TOGGLE_CLEARANCE" ->
                SpatialAction.ToggleClearanceZones

            "SET_CLEARANCE_ZONES", "SET_CLEARANCE" -> {
                val visible = obj.requireBoolean("visible", "enabled", "value")
                SpatialAction.SetClearanceZones(visible)
            }

            "TOGGLE_MEASUREMENT_PINS", "TOGGLE_PINS" ->
                SpatialAction.ToggleMeasurementPins

            "SET_MEASUREMENT_PINS", "SET_PINS" -> {
                val visible = obj.requireBoolean("visible", "enabled", "value")
                SpatialAction.SetMeasurementPins(visible)
            }

            "TOGGLE_SECTION_CUT", "TOGGLE_SECTION" ->
                SpatialAction.ToggleSectionCut

            "SET_SECTION_CUT", "SET_SECTION" -> {
                val enabled = obj.optionalBoolean("enabled", "visible") ?: true
                val axis = obj.optionalNonBlankString("axis")?.let { parseSectionAxis(it) }
                val depth = obj.optionalFiniteFloat("depth", "offset", "value")?.also {
                    require(it in 0.0f..1.0f) { "SET_SECTION_CUT depth out of bounds [0..1]: $it" }
                }
                SpatialAction.SetSectionCut(enabled = enabled, axis = axis, depth = depth)
            }

            "SET_SECTION_AXIS" -> {
                val rawAxis = obj.optionalNonBlankString("axis")
                    ?: obj.optionalNonBlankString("value")
                    ?: throw IllegalArgumentException("SET_SECTION_AXIS missing axis")
                SpatialAction.SetSectionAxis(parseSectionAxis(rawAxis))
            }

            "SET_SECTION_DEPTH", "SET_SECTION_OFFSET" -> {
                val depth = obj.requireFiniteFloat("depth", "offset", "value")
                require(depth in 0.0f..1.0f) { "SET_SECTION_DEPTH out of bounds [0..1]: $depth" }
                SpatialAction.SetSectionDepth(depth)
            }

            "TOGGLE_VARIANT", "TOGGLE_DESIGN_VARIANT" ->
                SpatialAction.ToggleDesignVariant

            "SET_VARIANT", "SET_DESIGN_VARIANT", "SET_REVISION" -> {
                val rawVariant = obj.optionalNonBlankString("variant")
                    ?: obj.optionalNonBlankString("revision")
                    ?: obj.optionalNonBlankString("value")
                    ?: throw IllegalArgumentException("SET_VARIANT missing variant")
                SpatialAction.SetDesignVariant(parseDesignVariant(rawVariant))
            }

            "FOCUS_CRITICAL_GAP", "FOCUS_TIGHTEST_CLEARANCE", "FOCUS_CRITICAL" ->
                SpatialAction.FocusTightestClearance

            "ROTATE_YAW", "ROTATE_TURNTABLE", "ROTATE" -> {
                val delta = obj.requireFiniteFloat("deltaYawDeg", "delta", "yawDeg", "value")
                require(delta in -360.0f..360.0f) { "ROTATE_YAW out of bounds [-360..360]: $delta" }
                SpatialAction.RotateTurntable(delta)
            }

            "SET_YAW", "SET_TURNTABLE_YAW" -> {
                val yaw = obj.requireFiniteFloat("yawDeg", "yaw", "value")
                require(yaw in -360.0f..360.0f) { "SET_YAW out of bounds [-360..360]: $yaw" }
                SpatialAction.SetTurntableYaw(yaw)
            }

            "SET_PITCH", "SET_TURNTABLE_PITCH" -> {
                val pitch = obj.requireFiniteFloat("pitchDeg", "pitch", "value")
                require(pitch in SceneSurfaceCatalog.MIN_TURNTABLE_PITCH_DEG..SceneSurfaceCatalog.MAX_TURNTABLE_PITCH_DEG) {
                    "SET_PITCH out of bounds [${SceneSurfaceCatalog.MIN_TURNTABLE_PITCH_DEG}..${SceneSurfaceCatalog.MAX_TURNTABLE_PITCH_DEG}]: $pitch"
                }
                SpatialAction.SetTurntablePitch(pitch)
            }

            "SET_SCALE", "SET_ASSEMBLY_SCALE" -> {
                val scale = obj.requireFiniteFloat("scale", "value")
                require(scale in SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE..SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE) {
                    "SET_SCALE out of bounds [${SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE}..${SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE}]: $scale"
                }
                SpatialAction.SetAssemblyScale(scale)
            }

            "SNAP_TO_SURFACE", "SNAP_SURFACE", "SURFACE_SNAP" ->
                SpatialAction.SnapToSurface()

            "FLOAT_IN_STAGE", "FLOAT_STAGE", "SURFACE_FLOAT" ->
                SpatialAction.FloatInStage

            "TOGGLE_SURFACE", "TOGGLE_SURFACE_PLACEMENT" ->
                SpatialAction.ToggleSurfacePlacement

            "SET_SURFACE_OFFSET" -> {
                val offX = obj.optionalFiniteFloat("offsetX", "x") ?: 0.0f
                val offZ = obj.optionalFiniteFloat("offsetZ", "z") ?: 0.0f
                SpatialAction.SetSurfaceOffset(offX, offZ)
            }

            "RESET_STAGE", "RESET_WORKSPACE", "RESET" ->
                SpatialAction.ResetWorkspace

            "DISMISS_ONBOARDING" ->
                SpatialAction.DismissOnboarding

            "SHOW_ONBOARDING" ->
                SpatialAction.ShowOnboarding

            else -> throw IllegalArgumentException("Unsupported SpatialAction type: $rawType")
        }
    }

    private fun parseKnownPartId(raw: String): PartId {
        val normalized = raw.trim().uppercase(Locale.US)
        return PartId.entries.firstOrNull { partId ->
            partId.name == normalized ||
                SpatialSpecCatalog.requirePart(partId).code.uppercase(Locale.US) == normalized
        } ?: throw IllegalArgumentException("Unknown PartId: $raw")
    }

    private fun parseSectionAxis(raw: String): SectionAxis =
        when (raw.trim().uppercase(Locale.US)) {
            "X", "X_LATERAL", "LATERAL" -> SectionAxis.X_LATERAL
            "Y", "Y_AXIAL", "AXIAL" -> SectionAxis.Y_AXIAL
            "Z", "Z_FORE_AFT", "FORE_AFT", "DEPTH" -> SectionAxis.Z_FORE_AFT
            else -> throw IllegalArgumentException("Unknown SectionAxis: $raw")
        }

    private fun parseDesignVariant(raw: String): DesignVariant =
        when (raw.trim().uppercase(Locale.US)) {
            "A", "REV A", "REV_A", "REV-A", "REV_A_BASELINE", "BASELINE" -> DesignVariant.REV_A_BASELINE
            "B", "REV B", "REV_B", "REV-B", "REV_B_MITIGATED", "MITIGATED" -> DesignVariant.REV_B_MITIGATED
            else -> throw IllegalArgumentException("Unknown DesignVariant: $raw")
        }

    private fun inferScenarioCategory(
        actions: List<SpatialAction>,
        prompt: String
    ): CopilotScenarioId = when {
        actions.any { it is SpatialAction.ResetWorkspace } ->
            CopilotScenarioId.NOMINAL_STAGE_RESET
        actions.any { it is SpatialAction.SetDesignVariant && it.variant == DesignVariant.REV_B_MITIGATED } ->
            CopilotScenarioId.SIMULATE_REV_B_MITIGATION
        actions.any { (it is SpatialAction.SetSectionCut && it.enabled) || it is SpatialAction.SetSectionAxis } ->
            CopilotScenarioId.AVIONICS_THERMAL_SECTION
        actions.any { it is SpatialAction.FocusTightestClearance } ->
            CopilotScenarioId.ISOLATE_CRITICAL_GAPS
        else -> (fallbackClient as? OfflineDeterministicCopilotClient)?.classifyPrompt(prompt)
            ?: CopilotScenarioId.FULL_CLEARANCE_AUDIT
    }

    private fun unwrapMarkdownCodeFence(rawText: String): String {
        val trimmed = rawText.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline < 0) return trimmed
        val withoutOpening = trimmed.substring(firstNewline + 1)
        val closingIndex = withoutOpening.lastIndexOf("```")
        return if (closingIndex >= 0) {
            withoutOpening.substring(0, closingIndex).trim()
        } else {
            withoutOpening.trim()
        }
    }

    private fun formatFloat(value: Float, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", value)

    companion object {
        const val PROVIDER_ID: String = "gemini-spatial-copilot-v1"
        const val LIVE_INTENT_ID: String = "INT-GEMINI-LIVE"
        private const val HTTP_OK: Int = 200
    }
}
