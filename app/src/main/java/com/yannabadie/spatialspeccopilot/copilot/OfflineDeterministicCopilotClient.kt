package com.yannabadie.spatialspeccopilot.copilot

import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.GapNames
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import java.util.Locale
import kotlin.math.roundToInt

class OfflineDeterministicCopilotClient : SpatialCopilotClient {

    override val providerId: String = PROVIDER_ID
    override val isOfflineCapable: Boolean = true

    override val presetScenarios: List<CopilotScenarioPrompt> = listOf(
        CopilotScenarioPrompt(
            id = CopilotScenarioId.FULL_CLEARANCE_AUDIT,
            index = 1,
            shortTitle = "1. Full Clearance Audit",
            naturalLanguagePrompt = "Run a full clearance audit across all 5 modules and anchor 3D pins on every violation.",
            expectedOutcomeSummary = "Rev A · up to 45% explode · Envelopes & 2 3D pins ON"
        ),
        CopilotScenarioPrompt(
            id = CopilotScenarioId.ISOLATE_CRITICAL_GAPS,
            index = 2,
            shortTitle = "2. Isolate Critical Gaps",
            naturalLanguagePrompt = "Isolate the critical -10.5 mm avionics harness bend and -20.0 mm LiDAR baffle advisories.",
            expectedOutcomeSummary = "Rev A · up to 75% explode · -28° yaw · Focus M4-AVN-210",
            shownSentence = "Isolate the two gaps that are too small: ${GapNames.CABLE} and ${GapNames.LIDAR}."
        ),
        CopilotScenarioPrompt(
            id = CopilotScenarioId.AVIONICS_THERMAL_SECTION,
            index = 3,
            shortTitle = "3. Thermal/Avionics Cut",
            naturalLanguagePrompt = "Slice a lateral X cross-section through the core manifold to inspect avionics and thermal clearance.",
            expectedOutcomeSummary = "X-Section @ 0.00 m · Radiator masked · Pins ON"
        ),
        CopilotScenarioPrompt(
            id = CopilotScenarioId.SIMULATE_REV_B_MITIGATION,
            index = 4,
            shortTitle = "4. Simulate Rev B Fix",
            naturalLanguagePrompt = "Simulate Rev B mitigated geometry to verify zero clearance advisories across the assembly.",
            expectedOutcomeSummary = "Rev B · 0 Advisory · All 5 emerald shells PASS"
        ),
        CopilotScenarioPrompt(
            id = CopilotScenarioId.NOMINAL_STAGE_RESET,
            index = 5,
            shortTitle = "5. Reset Nominal Stage",
            naturalLanguagePrompt = "Reset the workbench to nominal docked flight configuration.",
            expectedOutcomeSummary = "Rev A · 0% docked · Overlays & section OFF"
        )
    )

    override fun evaluate(request: SpatialCopilotRequest): SpatialCopilotResponse {
        val trimmed = request.prompt.trim()
        if (request.scenarioHint != null) {
            val effectivePrompt = trimmed.ifBlank { presetFor(request.scenarioHint).naturalLanguagePrompt }
            return buildScenarioResponse(request.scenarioHint, effectivePrompt)
        }
        if (trimmed.isEmpty() || isNegatedPrompt(trimmed)) {
            return unrecognizedResponse(trimmed)
        }
        tryBuildCustomFreePromptResponse(trimmed, request.state)?.let { return it }
        val resolvedScenario = classifyPromptOrNull(trimmed)
            ?: return unrecognizedResponse(trimmed)
        return typedScenario(resolvedScenario, trimmed)
    }

    /**
     * Typed, the words of a scenario ask for its view of the plan that is there: only the button starts again from Rev A. A sentence that
     * names a revision, or the reset of the stage, gets it.
     */
    private fun typedScenario(scenarioId: CopilotScenarioId, words: String): SpatialCopilotResponse {
        val scenario = buildScenarioResponse(scenarioId, words)
        if (scenarioId == CopilotScenarioId.SIMULATE_REV_B_MITIGATION || scenarioId == CopilotScenarioId.NOMINAL_STAGE_RESET) return scenario
        val steps = listOfNotNull(namedRevision(words)) + scenario.actions.filterNot { it is SpatialAction.SetDesignVariant }
        return freeResponse(scenarioId, words, "${steps.size} steps", steps, opensToFit = true)
    }

    fun unrecognizedResponse(rawPrompt: String): SpatialCopilotResponse =
        SpatialCopilotResponse(
            providerId = PROVIDER_ID,
            executionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
            scenarioId = CopilotScenarioId.FULL_CLEARANCE_AUDIT,
            intentId = "INT-UNRECOGNIZED",
            userPrompt = rawPrompt,
            headline = "Unrecognized prompt — no changes applied",
            rationale = "The offline planner did not recognize this request; no spatial action was executed.",
            actions = emptyList(),
            unrecognized = true
        )

    fun classifyPromptOrNull(rawPrompt: String): CopilotScenarioId? {
        val normalized = rawPrompt.trim().lowercase(Locale.US)
        if (normalized.isEmpty() || isNegatedPrompt(rawPrompt)) return null
        return when {
            // Only a bare reset or an explicit global target resets the whole stage and discards approved plans.
            containsAny(normalized, "reset", "reinitial", "réinitial", "restore", "default stage", "nominal stage") ->
                CopilotScenarioId.NOMINAL_STAGE_RESET.takeIf { isStageReset(normalized) }

            containsAny(
                normalized,
                "clearance audit",
                "complete spatial clearance",
                "full clearance audit",
                "audit across all",
                "audit on all 5"
            ) -> CopilotScenarioId.FULL_CLEARANCE_AUDIT

            containsAny(normalized, "rev b", "rev_b", "rev-b", "variant b", "variante b", "mitigat") &&
                containsAny(normalized, "simulate", "verify", "mitigat", "corrig", "fix", "variant", "variante") ->
                CopilotScenarioId.SIMULATE_REV_B_MITIGATION

            containsAny(normalized, "section", "slice", "cut", "coupe", "tranch", "thermal", "thermique", "manifold interior") ->
                CopilotScenarioId.AVIONICS_THERMAL_SECTION

            containsAny(normalized, "isolate", "isoler", "isolation", "critical", "critique", "tightest", "harness", "baffle") ->
                CopilotScenarioId.ISOLATE_CRITICAL_GAPS

            else -> null
        }
    }

    fun presetFor(scenarioId: CopilotScenarioId): CopilotScenarioPrompt =
        presetScenarios.first { it.id == scenarioId }

    fun classifyPrompt(rawPrompt: String): CopilotScenarioId {
        return classifyPromptOrNull(rawPrompt) ?: CopilotScenarioId.FULL_CLEARANCE_AUDIT
    }

    private fun tryBuildCustomFreePromptResponse(rawPrompt: String, state: SpatialSpecState?): SpatialCopilotResponse? {
        val normalized = rawPrompt.lowercase(Locale.US)

        if (extractPercentAfter(normalized, "explode", "éclat", "separat") == null && extractExplicitAxis(normalized) == null) {
            if (isExplodeReset(normalized)) {
                val steps = listOfNotNull(
                    namedRevision(rawPrompt),
                    SpatialAction.SetExplodeFactor(0f)
                )
                val summary = if (steps.size == 1) "Explode 0%" else "${steps.size} steps"
                return freeResponse(CopilotScenarioId.FULL_CLEARANCE_AUDIT, rawPrompt, summary, steps)
            }
            if (resetOfAView(normalized) in listOf("view", "vue", "camera")) {
                val steps = listOfNotNull(
                    namedRevision(rawPrompt),
                    SpatialAction.SetExplodeFactor(0f),
                    SpatialAction.SetSectionCut(enabled = false),
                    SpatialAction.SetClearanceZones(false),
                    SpatialAction.SetMeasurementPins(false),
                    SpatialAction.SetTurntableYaw(SpatialSpecState().turntableYawDeg)
                )
                return freeResponse(CopilotScenarioId.NOMINAL_STAGE_RESET, rawPrompt, "${steps.size} steps", steps)
            }
            // Leave remaining reset/restore phrases to classifyPromptOrNull so targeted resets never trigger unrelated steps.
            if (containsAny(normalized, "reset", "reinitial", "réinitial", "restore", "default stage", "nominal stage")) return null
        }

        val explicitPart = extractPartId(normalized)
        val explicitAxis = extractExplicitAxis(normalized)
        val wantsSection = containsAny(normalized, "section", "slice", "cut", "coupe", "tranch")
        val wantsSectionOff = containsAny(normalized, "section off", "cut off", "no section", "sans coupe")
        val sectionPercent = extractPercentAfter(normalized, "section", "slice", "cut", "coupe", "tranch", "axis", "axe", "x", "y", "z")
            ?: if (explicitAxis != null) extractAnyPercent(normalized) else null
        val explodePercent = extractPercentAfter(normalized, "explode", "éclat", "separat", "stroke")
            ?: if (!wantsSection && explicitAxis == null && !containsAny(normalized, "yaw", "rotate", "tourne")) {
                extractAnyPercent(normalized)
            } else {
                null
            }
            ?: 0f.takeIf { Regex("""\bdocked\b""").containsMatchIn(normalized) }
        val yawDeltaOrAbsolute = extractYawAngle(normalized)
        val revision = namedRevision(rawPrompt)
        val wantsRevB = revision?.variant == DesignVariant.REV_B_MITIGATED
        val wantsPins = containsAny(normalized, "pin", "épingle", "epingle", "caliper", "jauge")
        val wantsHidePins = containsAny(normalized, "hide pin", "pins off", "no pin", "sans épingle")
        val wantsEnvelopes = containsAny(normalized, "envelope", "enveloppe", "clearance", "keep-out", "zone")
        val wantsHideEnvelopes = containsAny(normalized, "hide envelope", "envelopes off", "no envelope")
        val wantsExplodeWord = containsAny(normalized, "explode", "éclat", "eclat", "separate")
        val wantsFocusGap = containsAny(
            normalized,
            "tightest",
            "critical gap",
            "-10.5 mm",
            "-10.5mm",
            "-10 mm",
            "-20.0 mm",
            "-20.0mm"
        )
        val wantsSnapSurface = containsAny(
            normalized,
            "snap to surface",
            "snap surface",
            "tabletop",
            "anchor on table",
            "place on table",
            "place on surface",
            "horizontal surface",
            "poser sur"
        )
        val wantsFloatStage = containsAny(
            normalized,
            "float in stage",
            "float stage",
            "detach from surface",
            "detach surface"
        )
        val explicitScale = extractScaleMultiplier(normalized)
        val wantsTightest = normalized.contains("tightest") && !containsAny(normalized, "isolate", "isoler", "isolation")

        val hasCustomSignal = explicitPart != null ||
            wantsTightest ||
            wantsSection ||
            explicitAxis != null ||
            sectionPercent != null ||
            explodePercent != null ||
            yawDeltaOrAbsolute != null ||
            wantsSectionOff ||
            wantsHidePins ||
            wantsHideEnvelopes ||
            wantsSnapSurface ||
            wantsFloatStage ||
            explicitScale != null ||
            (wantsRevB && wantsPins)

        if (!hasCustomSignal) return null

        val steps = mutableListOf<SpatialAction>()
        val summaryTokens = mutableListOf<String>()

        when {
            wantsSnapSurface -> {
                steps += SpatialAction.SnapToSurface()
                summaryTokens += "Surface Locked"
            }
            wantsFloatStage -> {
                steps += SpatialAction.FloatInStage
                summaryTokens += "Float Stage"
            }
        }

        if (explicitScale != null) {
            val clampedScale = SceneSurfaceCatalog.clampScale(explicitScale)
            steps += SpatialAction.SetAssemblyScale(clampedScale)
            summaryTokens += String.format(Locale.US, "Scale %.2fx", clampedScale)
        }

        if (revision != null) {
            steps += revision
            summaryTokens += if (wantsRevB) "Rev B" else "Rev A"
        }

        if (wantsSectionOff) {
            steps += SpatialAction.SetSectionCut(enabled = false)
            summaryTokens += "Section OFF"
        } else if (wantsSection || explicitAxis != null) {
            val resolvedAxis = explicitAxis ?: SectionAxis.X_LATERAL
            val resolvedDepth = ((sectionPercent ?: 50f) / 100f).coerceIn(0f, 1f)
            steps += SpatialAction.SetSectionCut(
                enabled = true,
                axis = resolvedAxis,
                depth = resolvedDepth
            )
            summaryTokens += "${resolvedAxis.shortLabel.take(1)}-Cut ${(resolvedDepth * 100f).roundToInt()}%"
        } else if (wantsRevB) {
            steps += SpatialAction.SetSectionCut(enabled = false)
        }

        if (explodePercent != null) {
            val factor = (explodePercent / 100f).coerceIn(0f, 1f)
            steps += SpatialAction.SetExplodeFactor(factor)
            summaryTokens += "Explode ${explodePercent.roundToInt()}%"
        } else if (wantsExplodeWord) {
            steps += SpatialAction.SetExplodeFactor(0.75f)
            summaryTokens += "Explode 75%"
        }

        if (wantsHideEnvelopes) {
            steps += SpatialAction.SetClearanceZones(false)
        } else if (wantsEnvelopes || wantsRevB || wantsSection || wantsFocusGap) {
            steps += SpatialAction.SetClearanceZones(true)
            summaryTokens += "Envelopes ON"
        }

        if (wantsHidePins) {
            steps += SpatialAction.SetMeasurementPins(false)
        } else if (wantsPins || wantsRevB || wantsSection || wantsFocusGap) {
            steps += SpatialAction.SetMeasurementPins(true)
            summaryTokens += "3D Pins ON"
        }

        val targetPart = explicitPart ?: when {
            wantsTightest && state != null -> state.auditSummary.tightestPartId
            wantsFocusGap -> PartId.AVIONICS_BAY
            else -> null
        }
        if (targetPart != null) {
            steps += SpatialAction.SelectPart(targetPart)
            summaryTokens += "${targetPart.plainName} selected"
        }

        if (yawDeltaOrAbsolute != null) {
            val (isAbsolute, deg) = yawDeltaOrAbsolute
            if (isAbsolute) {
                steps += SpatialAction.SetTurntableYaw(deg)
            } else {
                steps += SpatialAction.RotateTurntable(deg)
            }
            summaryTokens += "Yaw ${deg.roundToInt()}°"
        }

        if (steps.isEmpty()) return null

        val scenarioCategory = when {
            wantsRevB -> CopilotScenarioId.SIMULATE_REV_B_MITIGATION
            wantsSection || explicitAxis != null -> CopilotScenarioId.AVIONICS_THERMAL_SECTION
            wantsFocusGap -> CopilotScenarioId.ISOLATE_CRITICAL_GAPS
            else -> CopilotScenarioId.FULL_CLEARANCE_AUDIT
        }

        val summary = summaryTokens.joinToString(" · ").ifEmpty { "${steps.size} steps" }
        return freeResponse(scenarioCategory, rawPrompt, summary, steps, opensToFit = explodePercent == null && wantsExplodeWord)
    }

    private fun freeResponse(
        category: CopilotScenarioId,
        words: String,
        summary: String,
        steps: List<SpatialAction>,
        opensToFit: Boolean = false
    ) = SpatialCopilotResponse(
        providerId = PROVIDER_ID,
        executionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
        scenarioId = category,
        intentId = FREE_PROMPT_INTENT_ID,
        userPrompt = words,
        headline = "Done · $summary",
        rationale = "Done offline, without Gemini, from your sentence: \"$words\".",
        actions = steps,
        opensToFit = opensToFit
    )

    private fun namedRevision(words: String): SpatialAction.SetDesignVariant? {
        val normalized = words.lowercase(Locale.US)
        return when {
            containsAny(normalized, "rev b", "rev_b", "rev-b", "variant b", "variante b") -> SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED)
            containsAny(normalized, "rev a", "rev_a", "rev-a", "variant a", "variante a") -> SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE)
            else -> null
        }
    }

    private fun isStageReset(normalized: String): Boolean =
        STANDALONE_RESET.matches(normalized) || STAGE_RESET_TARGET.containsMatchIn(normalized)

    private fun isExplodeReset(normalized: String): Boolean = RESET_OF_EXPLODE.containsMatchIn(normalized)

    /** Matches a view or camera reset that keeps the approved geometry intact. */
    private fun resetOfAView(normalized: String): String? = RESET_OF_A_VIEW.find(normalized)?.groupValues?.get(1)

    private fun extractPartId(normalized: String): PartId? = when {
        containsAny(normalized, "m4-str-010", "str-010", "collar", "berthing ring", "base ring", "collier") ->
            PartId.BASE_RING
        containsAny(normalized, "m4-fld-104", "fld-104", "cryo", "manifold", "fluid core", "datum core") ->
            PartId.CORE_MANIFOLD
        containsAny(normalized, "m4-avn-210", "avn-210", "avionics", "avionic", "bus box") ->
            PartId.AVIONICS_BAY
        containsAny(normalized, "m4-thm-305", "thm-305", "radiator", "radiateur", "heat-pipe", "heat pipe") ->
            PartId.THERMAL_RADIATOR
        containsAny(normalized, "m4-opt-402", "opt-402", "lidar", "turret", "tourelle", "optical") ->
            PartId.LIDAR_DOME
        else -> null
    }

    private fun extractExplicitAxis(normalized: String): SectionAxis? = when {
        Regex("""\b(?:x[-\s]?axis|axis\s+x|axe\s+x|along\s+x|slice\s+x|cut\s+x|coupe\s+x|section\s+x|x\s*(?:at|@|=)\s*\d+)\b""")
            .containsMatchIn(normalized) -> SectionAxis.X_LATERAL
        Regex("""\b(?:y[-\s]?axis|axis\s+y|axe\s+y|along\s+y|slice\s+y|cut\s+y|coupe\s+y|section\s+y|y\s*(?:at|@|=)?\s*\d+\s*%)\b""")
            .containsMatchIn(normalized) ||
            Regex("""\b(?:slice|cut|coupe|section)\s+y\b""").containsMatchIn(normalized) -> SectionAxis.Y_AXIAL
        Regex("""\b(?:z[-\s]?axis|axis\s+z|axe\s+z|along\s+z|slice\s+z|cut\s+z|coupe\s+z|section\s+z|z\s*(?:at|@|=)?\s*\d+\s*%)\b""")
            .containsMatchIn(normalized) ||
            Regex("""\b(?:slice|cut|coupe|section)\s+z\b""").containsMatchIn(normalized) -> SectionAxis.Z_FORE_AFT
        else -> null
    }

    private fun extractPercentAfter(normalized: String, vararg anchors: String): Float? {
        val anchorPattern = anchors.joinToString("|") { Regex.escape(it) }
        val regex = Regex("""\b(?:$anchorPattern)\b[^%\n]{0,28}?(\d{1,3}(?:\.\d+)?)\s*(?:%|percent|pct)""")
        val match = regex.find(normalized) ?: return null
        return match.groupValues[1].toFloatOrNull()?.coerceIn(0f, 100f)
    }

    private fun extractAnyPercent(normalized: String): Float? {
        val regex = Regex("""(\d{1,3}(?:\.\d+)?)\s*(?:%|percent|pct)""")
        return regex.find(normalized)?.groupValues?.get(1)?.toFloatOrNull()?.coerceIn(0f, 100f)
    }

    private fun extractYawAngle(normalized: String): Pair<Boolean, Float>? {
        val absoluteMatch = Regex("""\byaw\s*(?:to|at|=)?\s*([+-]?\d{1,3})\b""").find(normalized)
        if (absoluteMatch != null) {
            val deg = absoluteMatch.groupValues[1].toFloatOrNull() ?: return null
            return true to deg.coerceIn(-180f, 180f)
        }
        val rotateMatch = Regex("""\b(?:rotate|tourne)\s*(?:by)?\s*([+-]?\d{1,3})\b""").find(normalized)
        if (rotateMatch != null) {
            val deg = rotateMatch.groupValues[1].toFloatOrNull() ?: return null
            return false to deg.coerceIn(-360f, 360f)
        }
        return null
    }

    private fun extractScaleMultiplier(normalized: String): Float? {
        val scaleMatch = Regex("""(\d(?:\.\d{1,2})?)\s*x\b""").find(normalized)
        if (scaleMatch != null) {
            return scaleMatch.groupValues[1].toFloatOrNull()
        }
        val wordMatch = Regex("""\bscale\s*(?:to|=)?\s*(\d(?:\.\d{1,2})?)\b""").find(normalized)
        return wordMatch?.groupValues?.get(1)?.toFloatOrNull()
    }

    private fun buildScenarioResponse(
        scenarioId: CopilotScenarioId,
        prompt: String
    ): SpatialCopilotResponse = when (scenarioId) {
        CopilotScenarioId.FULL_CLEARANCE_AUDIT -> SpatialCopilotResponse(
            providerId = PROVIDER_ID,
            executionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
            scenarioId = scenarioId,
            intentId = scenarioId.intentId,
            userPrompt = prompt,
            headline = "Audit Complete · 2 Keep-Out Advisories & 3 Nominal (Rev A)",
            rationale = "Flagged the ${GapNames.CABLE} (10.5 mm short) and the ${GapNames.LIDAR} (20.0 mm short). 3D pins and shells active.",
            actions = listOf(
                SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE),
                SpatialAction.SetSectionCut(enabled = false),
                SpatialAction.SetExplodeFactor(0.45f),
                SpatialAction.SetClearanceZones(true),
                SpatialAction.SetMeasurementPins(true),
                SpatialAction.SelectPart(PartId.AVIONICS_BAY),
                SpatialAction.SetTurntableYaw(-18.0f)
            )
        )

        CopilotScenarioId.ISOLATE_CRITICAL_GAPS -> SpatialCopilotResponse(
            providerId = PROVIDER_ID,
            executionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
            scenarioId = scenarioId,
            intentId = scenarioId.intentId,
            userPrompt = prompt,
            headline = "Critical Gaps Isolated · M4-AVN-210 (-10.5 mm) & M4-OPT-402 (-20.0 mm)",
            rationale = "Opened the module and rotated -28 deg to show the ${GapNames.CABLE} and the ${GapNames.LIDAR}.",
            actions = listOf(
                SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE),
                SpatialAction.SetSectionCut(enabled = false),
                SpatialAction.SetExplodeFactor(0.75f),
                SpatialAction.SetClearanceZones(true),
                SpatialAction.SetMeasurementPins(true),
                SpatialAction.SelectPart(PartId.AVIONICS_BAY),
                SpatialAction.SetTurntableYaw(-28.0f)
            )
        )

        CopilotScenarioId.AVIONICS_THERMAL_SECTION -> SpatialCopilotResponse(
            providerId = PROVIDER_ID,
            executionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
            scenarioId = scenarioId,
            intentId = scenarioId.intentId,
            userPrompt = prompt,
            headline = "X-Axis Cross-Section Active (0.00 m) · Core Sliced & Radiator Masked",
            rationale = "Starboard radiator M4-THM-305 masked; M4-FLD-104 & M4-STR-010 sectioned along X = 0.00 m with 3D pins anchored.",
            actions = listOf(
                SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE),
                SpatialAction.SetExplodeFactor(0.22f),
                SpatialAction.SetSectionCut(
                    enabled = true,
                    axis = SectionAxis.X_LATERAL,
                    depth = 0.50f
                ),
                SpatialAction.SetClearanceZones(true),
                SpatialAction.SetMeasurementPins(true),
                SpatialAction.SelectPart(PartId.AVIONICS_BAY),
                SpatialAction.SetTurntableYaw(-20.0f)
            )
        )

        CopilotScenarioId.SIMULATE_REV_B_MITIGATION -> SpatialCopilotResponse(
            providerId = PROVIDER_ID,
            executionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
            scenarioId = scenarioId,
            intentId = scenarioId.intentId,
            userPrompt = prompt,
            headline = "Rev B Verified · 0 Advisory (5/5 Modules Nominal Emerald)",
            rationale = "Applied -42 mm outboard bracket on M4-AVN-210 (+31.5 mm margin) & +32 mm riser on M4-OPT-402 (+30.0 mm margin).",
            actions = listOf(
                SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED),
                SpatialAction.SetSectionCut(enabled = false),
                SpatialAction.SetExplodeFactor(0.35f),
                SpatialAction.SetClearanceZones(true),
                SpatialAction.SetMeasurementPins(true),
                SpatialAction.SelectPart(PartId.AVIONICS_BAY),
                SpatialAction.SetTurntableYaw(-18.0f)
            )
        )

        CopilotScenarioId.NOMINAL_STAGE_RESET -> SpatialCopilotResponse(
            providerId = PROVIDER_ID,
            executionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
            scenarioId = scenarioId,
            intentId = scenarioId.intentId,
            userPrompt = prompt,
            headline = "Nominal Flight Datum Restored · ORBITAL-DOCK-M4 (0% Docked)",
            rationale = "Returned to Rev A docked datum (-18 deg yaw) with section plane, clearance shells, and 3D pins stowed.",
            actions = listOf(
                SpatialAction.ResetWorkspace
            )
        )
    }

    private fun containsAny(haystack: String, vararg needles: String): Boolean =
        needles.any { haystack.contains(it) }

    companion object {
        const val PROVIDER_ID: String = "offline-deterministic-v2"
        const val FREE_PROMPT_INTENT_ID: String = "INT-FREE-NL"
        private val STANDALONE_RESET =
            Regex("""^(?:reset|restore|reinitiali\w*|réinitiali\w*)[.!?]*$""")
        private val STAGE_RESET_TARGET =
            Regex("""\b(?:stage|workbench|banc|nominal|defaults?|all|everything|plan|workspace)\b""")
        private val RESET_OF_EXPLODE =
            Regex("""\b(?:reset|restore|reinitiali\w*|réinitiali\w*)\s+(?:the\s+|la\s+|l'|les\s+|3d\s+)*(?:exploded?\s+(?:view|vue)|(?:view|vue)\s+(?:éclat\w*|eclat\w*)|explode|éclat\w*|eclat\w*|separat\w*(?:\s+stroke)?)\b""")
        private val RESET_OF_A_VIEW =
            Regex("""\b(?:reset|restore|reinitiali\w*|réinitiali\w*)\s+(?:the\s+|la\s+|les\s+|3d\s+)*(view|vue|camera)\b""")

        fun isNegatedPrompt(rawPrompt: String): Boolean =
            Regex(
                """\b(?:do\s+not|don't|dont|never|must\s+not|cannot|can't|won't|avoid|without|skip|cancel|undo|not|no|except|ne\s+pas|n'applique|ne\s+jamais|sauf)\b|n't\b"""
            ).containsMatchIn(rawPrompt.lowercase(Locale.US))
    }
}
