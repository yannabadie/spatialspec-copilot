package com.yannabadie.spatialspeccopilot.copilot

import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState

data class CopilotScenarioPrompt(
    val id: CopilotScenarioId,
    val index: Int,
    val shortTitle: String,
    val naturalLanguagePrompt: String,
    val expectedOutcomeSummary: String,
    /** What the row shows. The planner and the exported file keep [naturalLanguagePrompt], word for word. */
    val shownSentence: String = naturalLanguagePrompt
)

data class CopilotStateSnapshot(
    val assemblyId: String,
    val activeVariant: DesignVariant,
    val selectedPartCode: String,
    val explodePercent: Int,
    val warningParts: Int,
    val passingParts: Int,
    val clearanceZonesVisible: Boolean,
    val measurementPinsVisible: Boolean,
    val sectionCutEnabled: Boolean,
    val sectionAxis: SectionAxis,
    val sectionPercent: Int
) {
    companion object {
        fun fromState(state: SpatialSpecState): CopilotStateSnapshot {
            val summary = state.auditSummary
            return CopilotStateSnapshot(
                assemblyId = SpatialSpecCatalog.ASSEMBLY_ID,
                activeVariant = state.designVariant,
                selectedPartCode = state.selectedPart.code,
                explodePercent = state.explodePercent,
                warningParts = summary.warningParts,
                passingParts = summary.passingParts,
                clearanceZonesVisible = state.showClearanceZones,
                measurementPinsVisible = state.showMeasurementPins,
                sectionCutEnabled = state.sectionCutEnabled,
                sectionAxis = state.sectionAxis,
                sectionPercent = state.sectionPercent
            )
        }
    }
}

data class SpatialCopilotRequest(
    val prompt: String,
    val scenarioHint: CopilotScenarioId? = null,
    val snapshot: CopilotStateSnapshot,
    val state: SpatialSpecState? = null
) {
    companion object {
        fun fromState(
            state: SpatialSpecState,
            prompt: String,
            scenarioHint: CopilotScenarioId? = null
        ): SpatialCopilotRequest = SpatialCopilotRequest(
            prompt = prompt,
            scenarioHint = scenarioHint,
            snapshot = CopilotStateSnapshot.fromState(state),
            state = state
        )
    }
}

data class SpatialCopilotResponse(
    val providerId: String,
    val executionMode: CopilotExecutionMode = CopilotExecutionMode.OFFLINE_DETERMINISTIC,
    val scenarioId: CopilotScenarioId,
    val intentId: String,
    val userPrompt: String,
    val headline: String,
    val rationale: String,
    val actions: List<SpatialAction>,
    val computedProposal: DiagnosisProposal? = null,
    val caseSpec: GeometryCaseSpec? = null,
    val caseOverrides: Map<String, Float> = emptyMap(),
    val unrecognized: Boolean = false,
    /** Nobody typed how wide the module opens: the table may say less. */
    val opensToFit: Boolean = intentId == scenarioId.intentId
) {
    val dslStatements: List<String>
        get() = actions.map { it.toDslString() }

    fun toExecutableAction(): SpatialAction.ExecuteCopilotPlan =
        SpatialAction.ExecuteCopilotPlan(
            intentId = intentId,
            scenarioId = scenarioHintOrId(scenarioId),
            providerId = providerId,
            executionMode = executionMode,
            userPrompt = userPrompt,
            headline = headline,
            rationale = rationale,
            steps = actions,
            opensToFit = opensToFit
        )

    fun toProposalAction(): SpatialAction.ProposeCopilotPlan? {
        val proposal = computedProposal ?: return null
        val spec = caseSpec ?: proposal.caseSpec ?: return null
        return SpatialAction.ProposeCopilotPlan(
            proposal = proposal,
            caseSpec = spec,
            overrides = caseOverrides
        )
    }

    private fun scenarioHintOrId(id: CopilotScenarioId): CopilotScenarioId = id
}

/**
 * Clean contract for the SpatialSpec AI Copilot planner.
 *
 * - [OfflineDeterministicCopilotClient] executes all 5 natural-language engineering workflows and
 *   free-form spatial prompts completely offline inside the APK with zero API key required.
 * - [OfflineGeometryCopilotClient] computes rule-based clearance diagnoses on the active geometry,
 *   completely offline with no network path.
 *
 * The separate Gemini component lives in `copilot/ai` and does not go through this interface.
 */
interface SpatialCopilotClient {
    val providerId: String
    val isOfflineCapable: Boolean
    val presetScenarios: List<CopilotScenarioPrompt>

    fun evaluate(request: SpatialCopilotRequest): SpatialCopilotResponse

    suspend fun generatePlan(request: SpatialCopilotRequest): SpatialCopilotResponse =
        evaluate(request)
}
