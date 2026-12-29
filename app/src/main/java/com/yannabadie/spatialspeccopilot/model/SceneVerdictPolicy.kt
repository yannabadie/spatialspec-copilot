package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.copilot.GeometryDiagnosisEngine
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import java.util.Locale

enum class SceneVerdictTone { GREEN, AMBER, RED, NEUTRAL }

/** One live clearance under the sign title, with its own colour: one gap can pass while the other is short. */
data class SceneGapLine(val text: String, val ok: Boolean)

data class SceneVerdict(
    val visible: Boolean = false,
    val primary: String = "",
    val secondary: String? = null,
    val tone: SceneVerdictTone = SceneVerdictTone.GREEN,
    val gaps: List<SceneGapLine> = emptyList()
)

/**
 * Pure content for the large in-scene verdict anchored above the seated assembly.
 * It reflects the room plan actually applied to the current geometry.
 */
object SceneVerdictPolicy {
    fun evaluate(state: SpatialSpecState): SceneVerdict {
        if (!state.isSurfaceLocked || !state.isNativeSurfaceDetected) {
            return SceneVerdict(visible = false)
        }
        if (state.showSignOffCard && state.lastSignOffBrief != null) {
            return SceneVerdict(visible = false)
        }
        if (state.sectionCutEnabled && state.renderedVisiblePartIds.isEmpty()) {
            return SceneVerdict(
                visible = true,
                primary = "Section hides every part",
                secondary = "Move the cutting plane or change the axis to reveal the assembly.",
                tone = SceneVerdictTone.AMBER
            )
        }
        val pendingProposal = state.pendingProposal
        if (pendingProposal?.ai != null) {
            return geminiVerdict(pendingProposal)
        }
        val pendingPlan = state.proposedRoomPlan
        if (pendingPlan != null && pendingPlan.available) {
            when (pendingPlan.viewMode) {
                RoomPlanViewMode.SECTION -> return SceneVerdict(
                    visible = true,
                    primary = "Proposed · section cut",
                    secondary = pendingPlan.summaryLine,
                    tone = SceneVerdictTone.AMBER
                )
                RoomPlanViewMode.ISOLATE -> return SceneVerdict(
                    visible = true,
                    primary = "Proposed · ${isolationLabel(pendingPlan.isolatedPartIds)}",
                    secondary = pendingPlan.summaryLine,
                    tone = SceneVerdictTone.AMBER
                )
                RoomPlanViewMode.NORMAL -> if (pendingPlan.refused) {
                    return SceneVerdict(
                        visible = true,
                        primary = "TOO SMALL · cannot fit on this table",
                        secondary = pendingPlan.summaryLine,
                        tone = SceneVerdictTone.RED
                    )
                }
            }
        }
        val plan = state.activeRoomPlan
        if (plan != null && plan.available) {
            when (plan.viewMode) {
                RoomPlanViewMode.SECTION -> return SceneVerdict(
                    visible = true,
                    primary = plan.summaryLine,
                    secondary = null,
                    tone = SceneVerdictTone.AMBER
                )
                RoomPlanViewMode.ISOLATE -> return SceneVerdict(
                    visible = true,
                    primary = if (plan.isolationForcedByRoom) {
                        tooSmallTitle(state)
                    } else {
                        "Showing ${isolationLabel(leftAlone(state))}"
                    },
                    secondary = plan.summaryLine,
                    tone = if (plan.isolationForcedByRoom) SceneVerdictTone.RED else SceneVerdictTone.AMBER
                )
                RoomPlanViewMode.NORMAL -> if (plan.refused) {
                    return SceneVerdict(
                        visible = true,
                        primary = "TOO SMALL · cannot fit on this table",
                        secondary = plan.summaryLine,
                        tone = SceneVerdictTone.RED
                    )
                }
            }
        }
        if (state.isolatedPartIds.isNotEmpty()) {
            val forced = state.lastAppliedRoomPlan?.isolationForcedByRoom
                ?: state.lastAppliedIsolationForced
                ?: isIsolationForcedByRoom(state)
            return SceneVerdict(
                visible = true,
                primary = if (forced) {
                    tooSmallTitle(state)
                } else {
                    "Showing ${isolationLabel(leftAlone(state))}"
                },
                secondary = null,
                tone = if (forced) SceneVerdictTone.RED else SceneVerdictTone.AMBER
            )
        }
        val fit = state.tableFit
        if (fit != null && !fit.fits) {
            return SceneVerdict(
                visible = true,
                primary = "TOO SMALL · assembly overflows",
                secondary = null,
                tone = SceneVerdictTone.RED
            )
        }
        val short = shortGaps(state).size
        val trueSize = kotlin.math.abs(state.assemblyScale - 1f) < 0.005f
        // "true size" is kept for a layout that passes; another scale is always written.
        val details = listOfNotNull(
            String.format(Locale.US, "%.2fx", state.assemblyScale).takeUnless { trueSize },
            if (short == 0) "true size".takeIf { trueSize } else gapCount(short)
        )
        val exploded = state.explodePercent > 0
        // The last change was refused: the line around the table is red, and the view shown is the one before it, which fits.
        val stopped = state.tableFitRefusalMessage != null
        return SceneVerdict(
            visible = true,
            primary = (listOf("FITS THE TABLE") + details).joinToString(" · "),
            secondary = when {
                stopped -> "Stopped at the edge of the table"
                exploded -> "exploded view ${state.explodePercent}% fits inside the measured table edge"
                else -> null
            },
            // Fitting the table is half of the answer: green is kept for a layout whose gaps also pass.
            tone = if (short == 0 && !stopped) SceneVerdictTone.GREEN else SceneVerdictTone.AMBER,
            gaps = if (exploded) emptyList() else gapLines(state)
        )
    }

    private fun gapLines(state: SpatialSpecState): List<SceneGapLine> {
        val live = state.liveClearances
        return listOf(live.avnCore, live.optAvn).map { gapLine(it.ruleId, it.measuredGapMm, it.requiredMm, it.status) }
    }

    /** The two gaps with the moves of an answer. What the person asked for between other parts is on the card. */
    private fun gapLines(proposal: DiagnosisProposal): List<SceneGapLine> =
        proposal.findings.filter { !it.ruleId.startsWith("G") }.map { gapLine(it.ruleId, it.measuredGapMm, it.requiredMm, it.status) }

    private fun gapLine(ruleId: String, gapMm: Float, requiredMm: Float, status: ConstraintStatus): SceneGapLine {
        val name = if (ruleId == GeometryBaseCatalog.RULE_AVN_CORE_ID) GapNames.CABLE else GapNames.LIDAR
        val ok = status == ConstraintStatus.PASS
        val outcome = if (ok) "OK" else "needs ${requirementText(requiredMm)}"
        return SceneGapLine(text = "$name ${String.format(Locale.US, "%.1f", gapMm)} mm · $outcome", ok = ok)
    }

    /** Whole millimetres without a decimal, anything else with one. */
    internal fun requirementText(requiredMm: Float): String {
        val rounded = kotlin.math.round(requiredMm)
        return if (kotlin.math.abs(requiredMm - rounded) < 1e-3f) {
            rounded.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", requiredMm)
        }
    }

    private fun isIsolationForcedByRoom(state: SpatialSpecState): Boolean {
        val surface = state.detectedSurface
        if (!surface.isDetected || !state.isSurfaceLocked) return false
        val fullFootprint = TableFitPlanner.projectedFootprint(
            caseSpec = EffectiveGeometry.caseForState(state),
            designVariant = state.designVariant,
            yawDeg = state.turntableYawDeg,
            pitchDeg = state.turntablePitchDeg,
            explodeFraction = 0f,
            scale = SceneSurfaceCatalog.clampScale(state.assemblyScale),
            isolatedPartIds = emptyList()
        )
        return TableFitPlanner.projectedOffsetOverflow(
            surface = surface,
            footprint = fullFootprint,
            offsetX = 0f,
            offsetZ = 0f
        ) > 0.0005f
    }

    /** The clearances of the layout on screen that are short, the worst one first. */
    private fun shortGaps(state: SpatialSpecState): List<LiveClearanceReading> {
        val live = state.liveClearances
        return listOf(live.avnCore, live.optAvn).filter { it.status != ConstraintStatus.PASS }.sortedBy { it.marginMm }
    }

    private fun gapCount(short: Int): String = when (short) {
        0 -> "all gaps pass"
        1 -> "1 gap too small"
        else -> "$short gaps too small"
    }

    /** The isolated parts that are on screen: a section can hide some of them. */
    private fun leftAlone(state: SpatialSpecState): List<PartId> = state.renderedVisiblePartIds.let { drawn -> state.isolatedPartIds.filter { it in drawn } }

    private fun areInWorstConflict(state: SpatialSpecState, shown: List<PartId>): Boolean {
        val worst = shortGaps(state).firstOrNull()?.takeIf { shown.isNotEmpty() } ?: return false
        val rule = GeometryBaseCatalog.baseRules.first { it.id == worst.ruleId }
        return shown.all { it == rule.partA || it == rule.partB }
    }

    /**
     * The parts left alone on screen. The room planner keeps the pair of the worst clearance, or one part of it. An approved plan or a hand
     * can settle that clearance afterwards, and the parts stay: they are then only counted.
     */
    fun shownParts(state: SpatialSpecState): String {
        val shown = leftAlone(state)
        return when {
            !areInWorstConflict(state, shown) -> "${shown.size} of ${state.activeParts.size} parts"
            shown.size == 1 -> "the part in worst conflict"
            else -> "the ${shown.size} parts in worst conflict"
        }
    }

    private fun tooSmallTitle(state: SpatialSpecState): String = listOfNotNull(
        "TOO SMALL",
        "showing ${shownParts(state)}",
        gapCount(shortGaps(state).size).takeUnless { areInWorstConflict(state, leftAlone(state)) }
    ).joinToString(" · ")

    private fun isolationLabel(partIds: List<PartId>): String {
        val labels = partIds.joinToString(" + ") { it.plainName }
        return when {
            labels.isEmpty() -> "part in conflict"
            partIds.size == 1 -> "$labels only"
            else -> labels
        }
    }

    private fun geminiVerdict(proposal: DiagnosisProposal): SceneVerdict {
        val ai = proposal.ai ?: error("geminiVerdict requires provenance")
        if (AiRefusal.NOT_HERE in ai.refusals) {
            return SceneVerdict(
                visible = true,
                primary = "NOT HERE · nothing was changed",
                secondary = proposal.roomPlan?.summaryLine,
                tone = SceneVerdictTone.RED
            )
        }
        val (primary, tone) = when (ai.verdict) {
            AiVerdict.VERIFIED -> "VERIFIED · all clearances pass" to SceneVerdictTone.GREEN
            AiVerdict.PARTIAL -> {
                val label = if (ai.moves.any { !it.isZero }) {
                    "PARTIAL · existing rule still short"
                } else {
                    "PARTIAL · already met, nothing to move"
                }
                label to SceneVerdictTone.AMBER
            }
            AiVerdict.REJECTED -> "REJECTED · nothing was changed" to SceneVerdictTone.RED
        }
        // One number under « all clearances pass » left a doubt on the other one. A refusal has one reason: it is written instead.
        val refused = ai.verdict == AiVerdict.REJECTED
        return SceneVerdict(
            visible = true,
            primary = primary,
            secondary = ai.source.badge + if (refused) " — ${whyRefused(ai, proposal)}" else "",
            tone = tone,
            gaps = if (refused) emptyList() else gapLines(proposal)
        )
    }

    /** What stops a refused answer: the gap that fails, never one that passes, or what is not a gap. The card gives the details. */
    private fun whyRefused(ai: AiProvenance, proposal: DiagnosisProposal): String {
        val (asked, existing) = proposal.findings.filter { it.status != ConstraintStatus.PASS }.partition { it.ruleId.startsWith("G") }
        val failed = asked.firstOrNull() ?: when {
            AiRefusal.DEGRADED_RULE in ai.refusals -> existing.firstOrNull { gained(it) < -0.001f }
            AiRefusal.TARGET_NOT_MET in ai.refusals || AiRefusal.MODEL_DECLINED in ai.refusals -> existing.maxByOrNull { gained(it) }
            else -> null
        }
        return when {
            AiRefusal.OUT_OF_RANGE in ai.refusals -> "a part would go beyond the ${if (ai.designLevel == 1) "bracket" else "design"} limits"
            failed != null -> gapSentence(failed)
            AiRefusal.UNCOVERED_REQUIREMENT in ai.refusals -> "a length of your sentence is not in the answer"
            AiRefusal.ROOM_OVERFLOW in ai.refusals -> "this does not fit on your table"
            else -> proposal.infeasibleReason.orEmpty()
        }
    }

    /** What the moves add to a gap of the plan. */
    private fun gained(finding: ComputedFinding): Float {
        val nominal = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        return finding.measuredGapMm - GeometryDiagnosisEngine.measureRule(nominal, nominal.rules.first { it.id == finding.ruleId }).measuredGapMm
    }

    private fun gapSentence(finding: ComputedFinding): String =
        "${finding.partA.plainName} ↔ ${finding.partB.plainName} " +
            "${String.format(Locale.US, "%.1f", finding.measuredGapMm)} mm (needs ${requirementText(finding.requiredMm)})"
}
