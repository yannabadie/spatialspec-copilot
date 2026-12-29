package com.yannabadie.spatialspeccopilot.copilot

import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec
import com.yannabadie.spatialspeccopilot.model.GeometryDiagnosisEngineConstants
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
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
        val caseToken = Regex("""\bcase\s+([a-z][a-z0-9_]*)\b""")
            .find(normalized)?.groupValues?.getOrNull(1)
        val wordCase = Regex("""\b(alpha|beta|custom|infeasible|layout)\b""")
            .find(normalized)?.groupValues?.getOrNull(1)
        val requestedCase = caseToken ?: wordCase
        // An example gives its own numbers, whatever was typed, approved or moved before. CUSTOM and the steps go on from there.
        val isExample = requestedCase in setOf("alpha", "beta", "infeasible")
        val parsedPrompt = OfflineGeometryCases.parseOverrideTokensDetailed(prompt)
        val rejected = parsedPrompt.rejected.toMutableList()
        val acceptedStateOverrides = LinkedHashMap<String, Float>()
        if (!isExample) stateOverrides.forEach { (key, value) ->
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
        val knownCaseTokens = setOf("alpha", "beta", "custom", "infeasible", "layout")
        if (caseToken != null && caseToken !in knownCaseTokens) {
            return diagnosisErrorResponse(
                prompt = prompt,
                intentId = "INT-UNKNOWN-CASE",
                headline = "Unknown diagnosis case — no changes made",
                rationale = "Case '${caseToken.uppercase(Locale.US)}' is not one of LAYOUT, ALPHA, BETA, CUSTOM or " +
                    "INFEASIBLE; no spatial action was proposed."
            )
        }
        if (caseToken == null && wordCase == null && parsedPrompt.values.isEmpty()) {
            return diagnosisErrorResponse(
                prompt = prompt,
                intentId = "INT-NO-CASE",
                headline = "No diagnosis case named — no changes made",
                rationale = "Name LAYOUT (the plan on the table), ALPHA, BETA, CUSTOM or INFEASIBLE (or supply geometry overrides); " +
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
            val example = if (requestedCase == "beta") OfflineGeometryCases.BETA else OfflineGeometryCases.ALPHA
            val baseValue = overrides[key] ?: OfflineGeometryCases.overridesOf(example)[key] ?: 0f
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
        val caseName = when (requestedCase) {
            "beta" -> OfflineGeometryCases.CASE_BETA
            "alpha" -> OfflineGeometryCases.CASE_ALPHA
            "infeasible" -> OfflineGeometryCases.CASE_INFEASIBLE
            "custom" -> OfflineGeometryCases.CASE_CUSTOM
            // With values beside the word, the person asks for another plan than the one on the table.
            "layout" -> if (parsedPrompt.values.isEmpty()) GeometryDiagnosisEngineConstants.LAYOUT_CASE_ID else OfflineGeometryCases.CASE_CUSTOM
            null -> OfflineGeometryCases.CASE_CUSTOM
            else -> OfflineGeometryCases.CASE_ALPHA
        }
        val isLayout = caseName == GeometryDiagnosisEngineConstants.LAYOUT_CASE_ID
        val baseCase = if (isLayout) {
            // With the move made by hand: it is part of the plan on the table.
            EffectiveGeometry.caseForState(roomState ?: SpatialSpecState()).copy(caseId = caseName, targetMarginMm = null)
        } else {
            OfflineGeometryCases.forCaseName(caseName, overrides)
        }
        val caseSpecWithTarget: GeometryCaseSpec = when {
            wantsTargetPlusFive -> baseCase.copy(
                targetMarginMm = 5.0f,
                title = "${baseCase.caseId} — target margin >= +5.0 mm"
            )
            else -> baseCase
        }
        // Manual AVN displacement from the live stage is a real input of the next CUSTOM case.
        val manualCase = roomState?.let { st ->
            if (!isLayout && !isExample && (st.manualAvionicsOffsetXMeters != 0f || st.manualAvionicsOffsetYMeters != 0f)) {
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
        val answer: DiagnosisProposal = GeometryDiagnosisEngine.propose(
            caseSpec = caseSpec,
            userPrompt = prompt,
            overrides = overrides
        )
        // What « Apply plan » will put on the table, not what the search started from: the table is checked with it.
        val measured = answer.caseSpec ?: caseSpec
        // Parts that move to reach a target make another plan than the one on the table.
        val plannedCase = if (isLayout && measured.parts != caseSpec.parts) {
            measured.copy(caseId = OfflineGeometryCases.CASE_CUSTOM, isCustom = true)
        } else {
            measured
        }
        val rawProposal = answer.copy(
            caseId = plannedCase.caseId,
            caseSpec = plannedCase,
            overrides = if (plannedCase.isCustom) OfflineGeometryCases.overridesOf(plannedCase) else overrides
        )
        val requestedExplode = rawProposal.actions
            .filterIsInstance<SpatialAction.SetExplodeFactor>()
            .lastOrNull()?.factor ?: 0f
        val requestedScale = roomState?.assemblyScale ?: 1f
        val requestedYaw = rawProposal.actions
            .filterIsInstance<SpatialAction.SetTurntableYaw>()
            .lastOrNull()?.yawDeg
        var recenterOffset = false
        var roomPlan: com.yannabadie.spatialspeccopilot.model.RoomPlanSummary? = null
        if (roomState != null) {
            fun planFor(stateForPlan: com.yannabadie.spatialspeccopilot.model.SpatialSpecState) =
                com.yannabadie.spatialspeccopilot.model.RoomDiagnosisPlanner.plan(
                    caseSpec = plannedCase,
                    state = stateForPlan,
                    requestedExplodeFraction = requestedExplode,
                    requestedScale = requestedScale,
                    requestedYawDeg = requestedYaw ?: stateForPlan.turntableYawDeg
                )
            fun normalPlanFitsAt(
                stateForCheck: com.yannabadie.spatialspeccopilot.model.SpatialSpecState,
                plan: com.yannabadie.spatialspeccopilot.model.RoomPlanSummary
            ): Boolean {
                if (plan.viewMode != RoomPlanViewMode.NORMAL || plan.refused) return false
                val footprint = com.yannabadie.spatialspeccopilot.model.TableFitPlanner.projectedFootprint(
                    caseSpec = plannedCase,
                    designVariant = stateForCheck.designVariant,
                    yawDeg = requestedYaw ?: stateForCheck.turntableYawDeg,
                    explodeFraction = plan.plannedExplodeFraction,
                    scale = plan.plannedScale
                )
                return com.yannabadie.spatialspeccopilot.model.TableFitPlanner.projectedOffsetOverflow(
                    surface = stateForCheck.detectedSurface,
                    footprint = footprint,
                    offsetX = stateForCheck.surfaceOffsetXMeters,
                    offsetZ = stateForCheck.surfaceOffsetZMeters
                ) <= 0.0005f
            }
            val currentPlan = planFor(roomState)
            val hasOffset = kotlin.math.abs(roomState.surfaceOffsetXMeters) > 0.0001f ||
                kotlin.math.abs(roomState.surfaceOffsetZMeters) > 0.0001f
            val currentReduced = currentPlan.available &&
                currentPlan.viewMode == com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode.NORMAL &&
                (currentPlan.plannedExplodeFraction < requestedExplode.coerceIn(0f, 1f) - 0.0005f ||
                    currentPlan.plannedScale < requestedScale - 0.0005f)
            if (hasOffset && (!normalPlanFitsAt(roomState, currentPlan) || currentReduced)) {
                val centeredState = roomState.copy(
                    surfaceOffsetXMeters = 0f,
                    surfaceOffsetZMeters = 0f,
                    surfaceSnappedToCenter = true,
                    surfaceAutoPlaced = false
                )
                val centeredPlan = planFor(centeredState)
                val centeredBetter = normalPlanFitsAt(centeredState, centeredPlan) && (
                    !normalPlanFitsAt(roomState, currentPlan) ||
                        centeredPlan.plannedExplodeFraction > currentPlan.plannedExplodeFraction + 0.0005f ||
                        centeredPlan.plannedScale > currentPlan.plannedScale + 0.0005f
                    )
                if (centeredBetter) {
                    roomPlan = centeredPlan
                    recenterOffset = true
                } else {
                    roomPlan = currentPlan
                }
            } else {
                roomPlan = currentPlan
            }
        }
        val proposalWithContext = when {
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
                val adjustedActions = if (rawProposal.actions.isEmpty()) {
                    emptyList()
                } else {
                    val mappedBase = rawProposal.actions.map { action ->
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
                    val mapped = if (recenterOffset) {
                        mappedBase.filterNot { it is SpatialAction.SetSurfaceOffset } +
                            SpatialAction.SetSurfaceOffset(0f, 0f)
                    } else {
                        mappedBase
                    }
                    when (roomPlan.viewMode) {
                        RoomPlanViewMode.SECTION -> {
                            val withoutSection = mapped.filterNot {
                                it is SpatialAction.SetSectionCut || it is SpatialAction.SetSectionAxis ||
                                    it is SpatialAction.SetSectionDepth
                            }
                            val sectionStep = listOf(
                                SpatialAction.SetSectionCut(
                                    enabled = true,
                                    axis = roomPlan.sectionAxis,
                                    depth = roomPlan.sectionDepth
                                )
                            )
                            withoutSection + sectionStep
                        }
                        RoomPlanViewMode.ISOLATE -> {
                            val kept = mapped.filterNot {
                                it is SpatialAction.SetAssemblyScale ||
                                    it is SpatialAction.SetExplodeFactor ||
                                    it is SpatialAction.SetSectionCut ||
                                    it is SpatialAction.SetSectionAxis ||
                                    it is SpatialAction.SetSectionDepth ||
                                    it is SpatialAction.ToggleSectionCut ||
                                    it is SpatialAction.SetIsolation
                            }
                            listOf(
                                SpatialAction.SetIsolation(roomPlan.isolatedPartIds),
                                SpatialAction.SetAssemblyScale(roomPlan.plannedScale),
                                SpatialAction.SetExplodeFactor(0f),
                                SpatialAction.SetSectionCut(false)
                            ) + kept
                        }
                        RoomPlanViewMode.NORMAL -> mapped
                    }
                }
                // An impossible target gives no view: what the room would make of it is not told.
                val givesAView = !rawProposal.isInfeasible
                rawProposal.copy(
                    actions = adjustedActions,
                    headline = if (givesAView && (roomPlan.changedExplode || roomPlan.changedScale)) {
                        rawProposal.headline + " · room fit"
                    } else {
                        rawProposal.headline
                    },
                    rationale = if (givesAView) rawProposal.rationale + " " + roomPlan.summaryLine else rawProposal.rationale,
                    roomPlan = roomPlan
                )
            }
        }
        val proposal = proposalWithContext.copy(
            context = roomState?.let { com.yannabadie.spatialspeccopilot.model.ProposalContext.from(it) }
        )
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
            caseSpec = plannedCase,
            caseOverrides = proposal.overrides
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
