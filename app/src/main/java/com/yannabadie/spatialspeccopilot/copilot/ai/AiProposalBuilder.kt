package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.copilot.GeometryDiagnosisEngine
import com.yannabadie.spatialspeccopilot.model.AiExchange
import com.yannabadie.spatialspeccopilot.model.AiProvenance
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.ComputedFinding
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.ProposalContext
import com.yannabadie.spatialspeccopilot.model.RoomDiagnosisPlanner
import com.yannabadie.spatialspeccopilot.model.RoomPlanSummary
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs

/** Turns a verified ChangeRequest into the existing ProposeCopilotPlan action. */
object AiProposalBuilder {
    private const val MAX_RATIONALE_CODE_POINTS = 240
    private const val EXPLODE_VIEW_FACTOR = 0.75f
    private const val ROOM_OVERFLOW_REASON =
        "Refused: this does not fit on your table. The geometry itself was not refused."
    const val REV_B_REFUSAL_REASON =
        "Switch to Rev A to ask Gemini. Its proposals start from the original layout."

    fun build(
        state: SpatialSpecState,
        exchange: AiExchange,
        request: ChangeRequest,
        verification: AiVerification
    ): SpatialAction.ProposeCopilotPlan {
        val evaluatedCase = verification.moved ?: EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        val diagnosis = GeometryDiagnosisEngine.evaluate(evaluatedCase)
        val cleanedExplanation = cleanExplanation(request.explanation)
        val rationale = takeCodePoints(cleanedExplanation, MAX_RATIONALE_CODE_POINTS)

        val failedRule = verification.after
            .drop(verification.before.size)
            .firstOrNull { it.status != ConstraintStatus.PASS }
        val targetMarginMm = if (failedRule != null) 0f else null
        val bestAchievableMarginMm = failedRule?.let { failed ->
            val best = verification.best[failed.ruleId]
            val bestGapMm = when (exchange.level) {
                DesignLevel.BRACKET_ONLY -> best?.inL1Mm
                DesignLevel.ALLOW_REDESIGN -> best?.inL2Mm
            }
            bestGapMm?.let { it - failed.requiredMm }
        }
        val shortfallMm = bestAchievableMarginMm?.let { if (it >= 0f) 0f else -it }

        val inTheRoom = inTheRoom(state, request, verification, diagnosis.findings)
        val provenance = AiProvenance(
            source = exchange.source,
            requestId = exchange.envelope.requestId,
            promptId = exchange.envelope.promptId,
            modelRequested = exchange.envelope.modelRequested,
            modelVersion = exchange.envelope.modelVersion,
            latencyMs = exchange.envelope.latencyMs,
            capturedAtUtc = exchange.capturedAtUtc,
            designLevel = exchange.level.wire,
            verdict = inTheRoom.verdict,
            refusals = inTheRoom.refusals,
            moves = request.moves,
            rules = request.rules,
            view = request.view,
            viewClampedByRoom = inTheRoom.viewClampedByRoom,
            assumptions = request.assumptions,
            feasibleClaim = request.feasibleClaim,
            explanation = cleanedExplanation
        )
        val caseId = "AI-${exchange.source.caseToken}-L${exchange.level.wire}-" +
            sha256(exchange.envelope.modelOutput).take(8)
        val providerId = exchange.source.providerId
        val proposal = DiagnosisProposal(
            status = statusOf(inTheRoom.verdict),
            actions = inTheRoom.actions,
            headline = headlineOf(inTheRoom.verdict),
            rationale = rationale,
            findings = diagnosis.findings,
            infeasibleReason = inTheRoom.infeasibleReason,
            bestAchievableMarginMm = bestAchievableMarginMm,
            targetMarginMm = targetMarginMm,
            shortfallMm = shortfallMm,
            limitingRule = failedRule?.ruleId,
            caseId = caseId,
            caseSpec = if (state.designVariant != DesignVariant.REV_A_BASELINE) null else verification.moved,
            inputHash = diagnosis.inputHash,
            intentId = "AI_CHANGE_REQUEST",
            providerId = providerId,
            userPrompt = exchange.sentence,
            diagnosis = diagnosis,
            overrides = emptyMap(),
            roomPlan = inTheRoom.plan,
            context = ProposalContext.from(state),
            ai = provenance
        )
        return SpatialAction.ProposeCopilotPlan(
            proposal = proposal,
            caseSpec = evaluatedCase,
            overrides = emptyMap()
        )
    }

    /**
     * The same answer once the module has slid on its table, as if it had arrived at this place. Its moves, its rules and their check stay: only
     * what the table says of it is measured again. Nothing is asked of anybody. Null when [proposal] is not an answer of the AI.
     */
    fun again(state: SpatialSpecState, proposal: DiagnosisProposal): DiagnosisProposal? {
        val ai = proposal.ai ?: return null
        val request = ChangeRequest(ai.moves, ai.rules, ai.view, ai.assumptions, ai.feasibleClaim, ai.explanation)
        val verification = ProposalVerifier.verify(proposal.userPrompt, DesignLevel.entries.first { it.wire == ai.designLevel }, request)
        val inTheRoom = inTheRoom(state, request, verification, proposal.findings)
        return proposal.copy(
            status = statusOf(inTheRoom.verdict),
            actions = inTheRoom.actions,
            headline = headlineOf(inTheRoom.verdict),
            infeasibleReason = inTheRoom.infeasibleReason,
            roomPlan = inTheRoom.plan,
            context = ProposalContext.from(state),
            ai = ai.copy(verdict = inTheRoom.verdict, refusals = inTheRoom.refusals, viewClampedByRoom = inTheRoom.viewClampedByRoom)
        )
    }

    /** What becomes of a checked answer in this room, where the module stands. */
    private data class InTheRoom(
        val verdict: AiVerdict,
        val refusals: List<AiRefusal>,
        val actions: List<SpatialAction> = emptyList(),
        val plan: RoomPlanSummary? = null,
        val viewClampedByRoom: Boolean = false,
        val infeasibleReason: String? = null
    )

    private fun statusOf(verdict: AiVerdict): DiagnosisStatus = when (verdict) {
        AiVerdict.VERIFIED -> DiagnosisStatus.FEASIBLE
        AiVerdict.PARTIAL -> DiagnosisStatus.CANDIDATE
        AiVerdict.REJECTED -> DiagnosisStatus.INFEASIBLE
    }

    private fun headlineOf(verdict: AiVerdict): String = "Gemini proposal · ${verdict.name}"

    private fun inTheRoom(
        state: SpatialSpecState,
        request: ChangeRequest,
        verification: AiVerification,
        findings: List<ComputedFinding>
    ): InTheRoom {
        if (state.designVariant != DesignVariant.REV_A_BASELINE) {
            return InTheRoom(AiVerdict.REJECTED, verification.refusals, infeasibleReason = REV_B_REFUSAL_REASON)
        }
        // Refused by the parts themselves: no table changes that.
        if (verification.verdict == AiVerdict.REJECTED) return InTheRoom(AiVerdict.REJECTED, verification.refusals)
        val moved = verification.moved ?: EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        val regarded = regardedFinding(request, verification, findings)
        val requestedExplode = when (request.view) {
            AiView.NONE -> state.explodeFactor
            AiView.EXPLODE -> EXPLODE_VIEW_FACTOR
            AiView.SECTION -> 0f
            AiView.ISOLATE -> 0f
        }.coerceIn(0f, 1f)
        val middle = state.copy(
            surfaceOffsetXMeters = 0f,
            surfaceOffsetZMeters = 0f,
            surfaceSnappedToCenter = true,
            surfaceAutoPlaced = false
        )
        fun planAt(place: SpatialSpecState, explode: Float = requestedExplode) = RoomDiagnosisPlanner.plan(
            caseSpec = moved,
            state = place,
            requestedExplodeFraction = explode,
            requestedScale = state.assemblyScale
        )
        val here = planAt(state)
        val inTheMiddle = if (here.asAsked) here else planAt(middle)
        // An answer never moves the model, nor shrinks it because it stands near an edge: what only the middle would hold is refused here.
        // Two parts alone are always drawn in the middle, wherever the whole model stands.
        val notHere = request.view != AiView.ISOLATE &&
            ((inTheMiddle.asAsked && !here.asAsked) || (inTheMiddle.keepsTheModel && !here.keepsTheModel))
        // Those two parts, or a table too small for the model wherever it stands: the planner shows what fits, in the middle.
        val toTheMiddle = !notHere && !here.keepsTheModel
        var plan = when {
            notHere -> refusedHere(if (inTheMiddle.asAsked) here else planAt(state, explode = 0f))
            toTheMiddle -> inTheMiddle
            else -> here
        }
        val recenterOffset = toTheMiddle && (
            abs(state.effectiveSurfaceOffsetXMeters) > 0.0001f || abs(state.effectiveSurfaceOffsetZMeters) > 0.0001f
        )
        if (request.view == AiView.ISOLATE &&
            plan.available &&
            !plan.refused &&
            plan.viewMode == RoomPlanViewMode.NORMAL
        ) {
            plan = explicitIsolationPlan(moved, state, plan, regarded)
        }
        if (plan.available && plan.refused) {
            return InTheRoom(
                verdict = AiVerdict.REJECTED,
                refusals = verification.refusals + if (notHere) AiRefusal.NOT_HERE else AiRefusal.ROOM_OVERFLOW,
                plan = plan,
                infeasibleReason = if (notHere) {
                    "Refused at this place: ${plan.summaryLine}."
                } else {
                    "$ROOM_OVERFLOW_REASON ${plan.summaryLine}"
                }
            )
        }
        return InTheRoom(
            verdict = verification.verdict,
            refusals = verification.refusals,
            actions = buildActions(
                state = state,
                view = request.view,
                plan = plan,
                regarded = regarded,
                recenterOffset = recenterOffset
            ),
            plan = plan,
            viewClampedByRoom = plan.available && isClampedByRoom(request.view, requestedExplode, state, plan)
        )
    }

    private fun regardedFinding(
        request: ChangeRequest,
        verification: AiVerification,
        findings: List<ComputedFinding>
    ): ComputedFinding {
        if (request.rules.isNotEmpty()) {
            findings.firstOrNull { it.ruleId == "G1" }?.let { return it }
        } else {
            val r1Before = verification.before.firstOrNull { it.ruleId == "R1" }
            val r2Before = verification.before.firstOrNull { it.ruleId == "R2" }
            val r1After = findings.firstOrNull { it.ruleId == "R1" }
            val r2After = findings.firstOrNull { it.ruleId == "R2" }
            if (r1Before != null && r2Before != null && r1After != null && r2After != null) {
                val increaseR1 = r1After.measuredGapMm - r1Before.measuredGapMm
                val increaseR2 = r2After.measuredGapMm - r2Before.measuredGapMm
                return if (increaseR2 > increaseR1) r2After else r1After
            }
        }
        return findings.firstOrNull { it.ruleId == "R1" }
            ?: findings.firstOrNull()
            ?: verification.before.first()
    }

    /** The plan as it was asked, refused with what passes the margin of the table at this place. */
    private fun refusedHere(plan: RoomPlanSummary): RoomPlanSummary = plan.copy(
        plannedScale = plan.requestedScale,
        plannedExplodeFraction = plan.requestedExplodeFraction,
        fits = false,
        refused = true,
        changedScale = false,
        changedExplode = false,
        summaryLine = TableFitPlanner.pastTheUsableEdge(plan.overrunMeters, exactTenths = true),
        viewMode = RoomPlanViewMode.NORMAL,
        isolatedPartIds = emptyList(),
        explodedOverrunMeters = 0f,
        sectionAxis = null,
        sectionDepth = null
    )

    private fun explicitIsolationPlan(
        caseSpec: com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec,
        state: SpatialSpecState,
        plan: RoomPlanSummary,
        regarded: ComputedFinding
    ): RoomPlanSummary {
        val pair = listOf(regarded.partA, regarded.partB).distinct()
        fun fitsIsolated(scale: Float): Boolean {
            val footprint = TableFitPlanner.projectedFootprint(
                caseSpec = caseSpec,
                designVariant = state.designVariant,
                yawDeg = state.turntableYawDeg,
                pitchDeg = state.turntablePitchDeg,
                explodeFraction = 0f,
                scale = scale,
                isolatedPartIds = pair
            )
            if (footprint.width <= 0f || footprint.depth <= 0f) return false
            return TableFitPlanner.projectedOffsetOverflow(
                surface = state.detectedSurface,
                footprint = footprint,
                offsetX = 0f,
                offsetZ = 0f
            ) <= 0.00005f
        }
        val candidates = listOf(state.assemblyScale, 1.0f, SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE)
        val chosenScale = candidates.firstOrNull { fitsIsolated(it) }
            ?: SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE
        val summary = "What this room changed · requested isolation: " +
            pair.joinToString(" + ") { it.plainName } +
            String.format(Locale.US, " at %.2fx.", chosenScale)
        return plan.copy(
            requestedScale = state.assemblyScale,
            plannedScale = chosenScale,
            requestedExplodeFraction = 0f,
            plannedExplodeFraction = 0f,
            maxFittingScale = chosenScale,
            maxFittingExplodeFraction = 0f,
            overrunMeters = 0f,
            fits = true,
            refused = false,
            changedScale = abs(chosenScale - state.assemblyScale) > 0.001f,
            changedExplode = false,
            summaryLine = summary,
            viewMode = RoomPlanViewMode.ISOLATE,
            isolatedPartIds = pair,
            explodedOverrunMeters = 0f,
            sectionAxis = null,
            sectionDepth = null
        )
    }

    private fun isClampedByRoom(
        requestedView: AiView,
        requestedExplode: Float,
        state: SpatialSpecState,
        plan: RoomPlanSummary
    ): Boolean {
        if (abs(plan.plannedScale - state.assemblyScale) > 0.001f) return true
        if (abs(plan.plannedExplodeFraction - requestedExplode) > 0.0005f) return true
        return when (requestedView) {
            AiView.NONE -> plan.viewMode != RoomPlanViewMode.NORMAL
            AiView.EXPLODE -> plan.viewMode != RoomPlanViewMode.NORMAL
            AiView.SECTION -> plan.viewMode == RoomPlanViewMode.ISOLATE
            AiView.ISOLATE -> plan.viewMode != RoomPlanViewMode.ISOLATE
        }
    }

    private fun buildActions(
        state: SpatialSpecState,
        view: AiView,
        plan: RoomPlanSummary,
        regarded: ComputedFinding,
        recenterOffset: Boolean
    ): List<SpatialAction> {
        val actions = mutableListOf<SpatialAction>()
        actions += SpatialAction.SelectPart(regarded.partA)
        when (view) {
            AiView.NONE -> Unit
            AiView.EXPLODE -> {
                actions += SpatialAction.SetExplodeFactor(plan.plannedExplodeFraction)
                actions += SpatialAction.SetSectionCut(false)
            }
            AiView.SECTION -> {
                actions += SpatialAction.SetExplodeFactor(0f)
                actions += SpatialAction.SetSectionCut(true, regarded.axis, regarded.sectionDepth)
            }
            AiView.ISOLATE -> {
                actions += SpatialAction.SetIsolation(listOf(regarded.partA, regarded.partB).distinct())
                actions += SpatialAction.SetExplodeFactor(0f)
                actions += SpatialAction.SetSectionCut(false)
            }
        }
        if (recenterOffset) {
            actions += SpatialAction.SetSurfaceOffset(0f, 0f)
        }
        return actions
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun cleanExplanation(explanation: String): String {
        val kept = StringBuilder(explanation.length)
        var index = 0
        while (index < explanation.length) {
            val codePoint = explanation.codePointAt(index)
            val type = Character.getType(codePoint).toByte()
            val dropped = type == Character.CONTROL || type == Character.FORMAT ||
                type == Character.SURROGATE || type == Character.PRIVATE_USE
            if (!dropped) kept.appendCodePoint(codePoint)
            index += Character.charCount(codePoint)
        }
        return kept.toString()
    }

    private fun takeCodePoints(text: String, maxCodePoints: Int): String {
        if (text.codePointCount(0, text.length) <= maxCodePoints) return text
        val end = text.offsetByCodePoints(0, maxCodePoints)
        return text.substring(0, end)
    }
}
