package com.yannabadie.spatialspeccopilot.copilot

import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec
import com.yannabadie.spatialspeccopilot.model.GeometryDiagnosisEngineConstants
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.Vec3
import java.util.Locale

/**
 * Offline rule-based diagnosis planner.
 *
 * - Diagnosis requests are computed from [GeometryCaseSpec] boxes/rules by [GeometryDiagnosisEngine]
 *   (provider id `offline-rule-diagnosis-v1`, badge `OFFLINE · COMPUTED`).
 * - Historical demo prompts are delegated unchanged to [OfflineDeterministicCopilotClient]
 *   (`OFFLINE · PRESET`).
 * - Nothing here touches the network or requires an API key.
 */
class OfflineGeometryCopilotClient(
    private val fallback: OfflineDeterministicCopilotClient = OfflineDeterministicCopilotClient()
) : SpatialCopilotClient {
    override val providerId: String = GeometryDiagnosisEngineConstants.PROVIDER_ID
    override val isOfflineCapable: Boolean = true
    override val presetScenarios = fallback.presetScenarios

    override fun evaluate(request: SpatialCopilotRequest): SpatialCopilotResponse {
        if (request.scenarioHint != null) {
            return fallback.evaluate(request)
        }
        val prompt = request.prompt.trim()
        if (!isDiagnosisPrompt(prompt) || OfflineDeterministicCopilotClient.isNegatedPrompt(prompt)) {
            return fallback.evaluate(request)
        }
        return evaluateDiagnosis(
            prompt = prompt,
            stateOverrides = request.state?.caseOverrides.orEmpty(),
            roomState = request.state
        )
    }

    fun evaluateDiagnosis(
        prompt: String,
        stateOverrides: Map<String, Float> = emptyMap(),
        roomState: com.yannabadie.spatialspeccopilot.model.SpatialSpecState? = null
    ): SpatialCopilotResponse {
        val normalized = prompt.lowercase(Locale.US)
        val parsedPrompt = OfflineGeometryCases.parseOverrideTokensDetailed(prompt)
        val rejected = parsedPrompt.rejected.toMutableList()
        val acceptedStateOverrides = LinkedHashMap<String, Float>()
        stateOverrides.forEach { (key, value) ->
            val reason = OfflineGeometryCases.validateOverrideValue(key, value)
            if (reason != null) {
                rejected += "$key=$value ($reason)"
            } else {
                acceptedStateOverrides[key] = value
            }
        }
        if (rejected.isNotEmpty()) {
            return diagnosisErrorResponse(
                prompt = prompt,
                intentId = "INT-VALUES-OUT-OF-BOUNDS",
                headline = "Values out of bounds — no changes made",
                rationale = "Rejected: ${rejected.joinToString("; ")}. " +
                    "Allowed ranges: part centres ±500 mm, target margin ±500 mm, required thresholds 0..200 mm."
            )
        }
        val caseToken = Regex("""\bcase\s+([a-z][a-z0-9_]*)\b""")
            .find(normalized)?.groupValues?.getOrNull(1)
        val wordCase = Regex("""\b(alpha|beta|custom|infeasible)\b""")
            .find(normalized)?.groupValues?.getOrNull(1)
        val knownCaseTokens = setOf("alpha", "beta", "custom", "infeasible")
        if (caseToken != null && caseToken !in knownCaseTokens) {
            return diagnosisErrorResponse(
                prompt = prompt,
                intentId = "INT-UNKNOWN-CASE",
                headline = "Unknown diagnosis case — no changes made",
                rationale = "Case '${caseToken.uppercase(Locale.US)}' is not one of ALPHA, BETA, CUSTOM or " +
                    "INFEASIBLE; no spatial action was proposed."
            )
        }
        if (caseToken == null && wordCase == null && parsedPrompt.values.isEmpty()) {
            return diagnosisErrorResponse(
                prompt = prompt,
                intentId = "INT-NO-CASE",
                headline = "No diagnosis case named — no changes made",
                rationale = "Name ALPHA, BETA, CUSTOM or INFEASIBLE (or supply geometry overrides); " +
                    "no spatial action was proposed."
            )
        }
        val overrides = LinkedHashMap<String, Float>()
        overrides.putAll(acceptedStateOverrides)
        overrides.putAll(parsedPrompt.values)
        val stepMatch = Regex("""\bstep\s+key=([a-zA-Z0-9_]+)\s+delta_mm=([-+]?\d+(?:\.\d+)?)""")
            .find(normalized)
        if (stepMatch != null) {
            val key = stepMatch.groupValues[1]
            if (key !in OfflineGeometryCases.OVERRIDE_BOUNDS) {
                return diagnosisErrorResponse(
                    prompt = prompt,
                    intentId = "INT-UNKNOWN-OVERRIDE",
                    headline = "Unknown override key — no changes made",
                    rationale = "Key '$key' is not a recognised geometry override."
                )
            }
            val delta = stepMatch.groupValues[2].toFloatOrNull()
            if (delta == null || !delta.isFinite()) {
                return diagnosisErrorResponse(
                    prompt = prompt,
                    intentId = "INT-VALUES-OUT-OF-BOUNDS",
                    headline = "Values out of bounds — no changes made",
                    rationale = "Step delta '${stepMatch.groupValues[2]}' is not a finite number."
                )
            }
            val baseValue = overrides[key] ?: when (key) {
                OfflineGeometryCases.KEY_AVN_CENTER_X_MM -> OfflineGeometryCases.ALPHA
                    .part(com.yannabadie.spatialspeccopilot.model.PartId.AVIONICS_BAY)
                    .centerMeters.x * 1000f
                OfflineGeometryCases.KEY_OPT_CENTER_Y_MM -> OfflineGeometryCases.ALPHA
                    .part(com.yannabadie.spatialspeccopilot.model.PartId.LIDAR_DOME)
                    .centerMeters.y * 1000f
                OfflineGeometryCases.KEY_REQUIRED_R1_MM -> com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog.AVN_CORE_REQUIRED_MM
                OfflineGeometryCases.KEY_REQUIRED_R2_MM -> com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog.OPT_AVN_REQUIRED_MM
                else -> 0f
            }
            val nextValue = baseValue + delta
            val rangeError = OfflineGeometryCases.validateOverrideValue(key, nextValue)
            if (rangeError != null) {
                return diagnosisErrorResponse(
                    prompt = prompt,
                    intentId = "INT-VALUES-OUT-OF-BOUNDS",
                    headline = "Values out of bounds — no changes made",
                    rationale = "Step $key -> $nextValue ($rangeError); no changes applied."
                )
            }
            overrides[key] = nextValue
        }
        val wantsTargetPlusFive = normalized.contains("infeasible") ||
            normalized.contains("target +5") ||
            normalized.contains("target 5") ||
            normalized.contains("+5 mm") ||
            normalized.contains("+5mm") ||
            normalized.contains("margin +5")
        val requestedCase = caseToken ?: wordCase
        val caseName = when (requestedCase) {
            "beta" -> OfflineGeometryCases.CASE_BETA
            "alpha" -> OfflineGeometryCases.CASE_ALPHA
            "infeasible" -> OfflineGeometryCases.CASE_INFEASIBLE
            "custom" -> OfflineGeometryCases.CASE_CUSTOM
            null -> OfflineGeometryCases.CASE_CUSTOM
            else -> OfflineGeometryCases.CASE_ALPHA
        }
        val baseCase = OfflineGeometryCases.forCaseName(caseName, overrides)
        val caseSpecWithTarget: GeometryCaseSpec = when {
            wantsTargetPlusFive -> baseCase.copy(
                targetMarginMm = 5.0f,
                title = "${baseCase.caseId} — target margin >= +5.0 mm"
            )
            else -> baseCase
        }
        // Manual AVN displacement from the live stage is a real input of the next computed case.
        val manualCase = roomState?.let { st ->
            if (st.manualAvionicsOffsetXMeters != 0f || st.manualAvionicsOffsetYMeters != 0f) {
                caseSpecWithTarget.copy(
                    parts = caseSpecWithTarget.parts.map { part ->
                        if (part.partId == com.yannabadie.spatialspeccopilot.model.PartId.AVIONICS_BAY) {
                            part.copy(
                                centerMeters = part.centerMeters + Vec3(
                                    st.manualAvionicsOffsetXMeters,
                                    st.manualAvionicsOffsetYMeters,
                                    0f
                                )
                            )
                        } else {
                            part
                        }
                    }
                )
            } else {
                caseSpecWithTarget
            }
        } ?: caseSpecWithTarget
        val caseSpec: GeometryCaseSpec = manualCase
        val rawProposal: DiagnosisProposal = GeometryDiagnosisEngine.propose(
            caseSpec = caseSpec,
            userPrompt = prompt,
            overrides = overrides
        )
        val requestedExplode = rawProposal.actions
            .filterIsInstance<SpatialAction.SetExplodeFactor>()
            .lastOrNull()?.factor ?: 0f
        val requestedScale = roomState?.assemblyScale ?: 1f
        val roomPlan = roomState?.let { st ->
            com.yannabadie.spatialspeccopilot.model.RoomDiagnosisPlanner.plan(
                caseSpec = caseSpec,
                state = st,
                requestedExplodeFraction = requestedExplode,
                requestedScale = requestedScale
            )
        }
        val proposal: DiagnosisProposal = when {
            roomPlan == null -> rawProposal
            roomPlan.available && roomPlan.refused -> rawProposal.copy(
                status = com.yannabadie.spatialspeccopilot.model.DiagnosisStatus.INFEASIBLE,
                actions = emptyList(),
                headline = "Computed offline diagnosis · ${caseSpec.caseId} ROOM OVERFLOW REFUSED",
                rationale = rawProposal.rationale + " " + roomPlan.summaryLine,
                infeasibleReason = roomPlan.summaryLine,
                roomPlan = roomPlan
            )
            else -> {
                val adjustedActions = rawProposal.actions.map { action ->
                    when (action) {
                        is SpatialAction.SetExplodeFactor -> if (roomPlan.changedExplode) {
                            action.copy(factor = roomPlan.plannedExplodeFraction)
                        } else action
                        is SpatialAction.SetAssemblyScale -> if (roomPlan.changedScale) {
                            action.copy(scale = roomPlan.plannedScale)
                        } else action
                        else -> action
                    }
                }.let { actions ->
                    if (roomPlan.changedScale && actions.none { it is SpatialAction.SetAssemblyScale }) {
                        actions + SpatialAction.SetAssemblyScale(roomPlan.plannedScale)
                    } else {
                        actions
                    }
                }
                rawProposal.copy(
                    actions = adjustedActions,
                    headline = if (roomPlan.changedExplode || roomPlan.changedScale) {
                        rawProposal.headline + " · room fit"
                    } else {
                        rawProposal.headline
                    },
                    rationale = rawProposal.rationale + " " + roomPlan.summaryLine,
                    roomPlan = roomPlan
                )
            }
        }
        return SpatialCopilotResponse(
            providerId = providerId,
            executionMode = CopilotExecutionMode.OFFLINE_COMPUTED,
            scenarioId = CopilotScenarioId.FULL_CLEARANCE_AUDIT,
            intentId = proposal.intentId,
            userPrompt = prompt,
            headline = proposal.headline,
            rationale = proposal.rationale,
            actions = proposal.actions,
            computedProposal = proposal,
            caseSpec = caseSpec,
            caseOverrides = overrides
        )
    }

    private fun diagnosisErrorResponse(
        prompt: String,
        intentId: String,
        headline: String,
        rationale: String
    ): SpatialCopilotResponse = SpatialCopilotResponse(
        providerId = providerId,
        executionMode = CopilotExecutionMode.OFFLINE_COMPUTED,
        scenarioId = CopilotScenarioId.FULL_CLEARANCE_AUDIT,
        intentId = intentId,
        userPrompt = prompt,
        headline = headline,
        rationale = rationale,
        actions = emptyList(),
        unrecognized = true
    )

    companion object {
        private val DIAGNOSIS_KEYWORDS = listOf(
            "diagnose",
            "diagnosis",
            "rule-based",
            "rule based",
            "case alpha",
            "case beta",
            "case infeasible",
            "case custom",
            "check clearance",
            "clearance check",
            "target +5",
            "target 5",
            "+5 mm",
            "+5mm",
            "margin +5",
            "computed diagnosis"
        )

        fun isDiagnosisPrompt(prompt: String): Boolean {
            if (prompt.isBlank()) return false
            val lower = prompt.lowercase(Locale.US)
            return DIAGNOSIS_KEYWORDS.any { lower.contains(it) }
        }
    }
}
