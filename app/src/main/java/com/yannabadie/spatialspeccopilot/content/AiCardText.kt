package com.yannabadie.spatialspeccopilot.content

import com.yannabadie.spatialspeccopilot.copilot.GeometryDiagnosisEngine
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotResponse
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.ComparedQuestion
import com.yannabadie.spatialspeccopilot.copilot.ai.HttpsAiRelayTransport
import com.yannabadie.spatialspeccopilot.copilot.ai.OfflineComparison
import com.yannabadie.spatialspeccopilot.copilot.ai.ProposalVerifier
import com.yannabadie.spatialspeccopilot.copilot.ai.RecordedProposal
import com.yannabadie.spatialspeccopilot.copilot.ai.SentenceLengths
import com.yannabadie.spatialspeccopilot.copilot.ai.AiDesignEnvelope
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRequestSerializer
import com.yannabadie.spatialspeccopilot.copilot.ai.LengthParse
import com.yannabadie.spatialspeccopilot.copilot.ai.message
import com.yannabadie.spatialspeccopilot.copilot.ai.takesSentences
import com.yannabadie.spatialspeccopilot.model.AiExchange
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiProvenance
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.ClearanceRuleSpec
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.GapNames
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.ProposalContext
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToInt

enum class AiCardTone { DEFAULT, AMBER, RED, GREEN }

data class AiCardLine(val text: String, val tone: AiCardTone = AiCardTone.DEFAULT)

data class AiCardState(
    val session: AiSession = AiSession(),
    val liveAvailable: Boolean = false,
    val fakeRelay: Boolean = false,
    val recorded: List<RecordedProposal> = emptyList(),
    val isPlanning: Boolean = false,
    val sentRequestJson: String? = null
)

sealed interface AiCardEvent {
    data object TurnOnPressed : AiCardEvent
    data object ConsentGiven : AiCardEvent
    data object ConsentDeclined : AiCardEvent
    data object TurnedOff : AiCardEvent
    data class LevelChosen(val level: DesignLevel) : AiCardEvent
    data class JudgeCodeSaved(val code: String?) : AiCardEvent
    data class AskPressed(val requestJson: String, val nowMs: Long) : AiCardEvent
    data object Cancel : AiCardEvent
    data class SameSentenceOffline(val sentence: String) : AiCardEvent
    data class RecordedChosen(val id: String) : AiCardEvent
    data object ApplyProposal : AiCardEvent
    data object DismissProposal : AiCardEvent
    data object CloseProposal : AiCardEvent
}

/** The one place where Gemini is turned on and off: who answers, and under it the button that changes it in one press. */
data class GeminiSwitch(val label: String, val button: String?, val press: AiCardEvent?)

data class AskReadiness(
    val counter: String,
    val cleaned: String,
    val stopReason: Boolean,
    val enabled: Boolean,
    val requestJson: String?,
    val revBNotice: String? = null
)

/**
 * The field of the Copilot panel: its own button, what the key of the keyboard does, how many characters show beside the button, and an
 * [example] that does something when it is typed as it is written, shown in the empty field inside [hint].
 */
data class PromptField(
    val button: String,
    val asksGemini: Boolean,
    val keyboardSends: Boolean,
    val visibleCharacters: Int,
    val example: String,
    val hint: String
)

data class ReadyCardText(
    val failureMessage: String?,
    val counter: String,
    val stopReason: String?,
    val revBNotice: String?,
    val requestJson: String?
)

/** Pure text and layout content of the Gemini card, testable on the JVM without Compose. */
object AiCardText {
    const val OFFLINE_LABEL: String = "OFFLINE · computed on device"
    const val FAKE_RELAY_BADGE: String = "FAKE RELAY · debug build"
    const val WAITING_BADGE: String = "LIVE · gemini-4-neon"
    const val TURNED_ON_BADGE: String = "GEMINI ON"
    const val WAITING_HINT: String = "Usually about 20 s. Stops at ${HttpsAiRelayTransport.TOTAL_TIMEOUT_MS / 1_000L} s."
    const val EVERYTHING_OFFLINE: String = "Everything else still works offline."
    const val STOP_REASON: String =
        "Write each clearance as one minimum, in digits: “at least 45 mm”. Nothing was sent."
    const val ALREADY_MET: String =
        "Already met before any move. Check that this is the gap you meant."
    const val NO_DISTANCE: String =
        "No distance requested. Gemini worked on the existing clearances."
    const val RECORDED_DISCLAIMER: String =
        "Not a live answer. The geometry check runs now, on this device."
    const val STARTS_FROM: String = "Starts from the original Rev A layout."
    const val MANUAL_MOVE: String = "Apply replaces your manual move."
    const val TO_THE_MIDDLE: String = "Moves the module to the middle of the table."
    const val CUT_TURNED_OFF: String = "Apply turns the section cut off: it would hide every part."
    const val REV_B_NOTICE: String = AiProposalBuilder.REV_B_REFUSAL_REASON
    const val REV_B_RECORDED_NOTICE: String =
        "Switch to Rev A to replay it. Recorded answers start from the original layout."
    const val DISAGREEMENT: String = "Gemini expected this to work. The geometry check disagrees."
    const val CLAMPED_BY_ROOM: String = "CLAMPED BY ROOM"
    const val WHAT_UNDERSTOOD: String = "What Gemini understood"
    const val PROPOSED_MOVES: String = "Proposed moves"
    const val GEOMETRY_CHECK: String = "Geometry check"
    const val GEMINI_ASSUMED: String = "Gemini assumed"
    const val GEMINI_SAYS: String = "Gemini says:"
    const val WHAT_RECEIVED: String = "What Gemini received"
    const val WHAT_RETURNED: String = "What Gemini returned"
    const val WHAT_WILL_BE_SENT: String = "What will be sent"
    const val OFFLINE_HEADER: String = "Offline parser"
    const val GEMINI_HEADER: String = "Gemini, checked on device"
    const val APPLY: String = "Apply"
    const val DISMISS: String = "Dismiss"
    const val CLOSE: String = "Close"
    const val ASK_GEMINI: String = "Ask the AI"
    private const val VIEW_EXAMPLE: String = "Slice Y 60% on LiDAR"
    private const val GAP_EXAMPLE: String = "at least 30 mm between bay and core"
    const val SAME_SENTENCE_OFFLINE: String = "Same sentence offline"
    const val REPLAY_RECORDED: String = "Replay a recorded proposal"
    const val TURN_ON_GEMINI: String = "Turn on the AI"
    const val TURN_ON: String = "Turn on"
    const val KEEP_OFFLINE: String = "Keep offline"
    const val TURN_OFF_GEMINI: String = "Turn off the AI"
    const val CANCEL: String = "Cancel"
    const val MORE: String = "More"
    const val SAVE: String = "Save"
    const val CLEAR: String = "Clear"
    const val BRACKET_ONLY_LABEL: String = "Bracket only"
    const val ALLOW_REDESIGN_LABEL: String = "Allow redesign"

    val CONSENT_BUTTONS: List<String> = listOf(TURN_ON, KEEP_OFFLINE)

    /** The page is `PRIVACY.md`, at the root of this repository and linked from the top of its README. */
    const val PRIVACY_ADDRESS: String = "github.com/yannabadie/spatialspec-copilot (PRIVACY.md)"

    /** What leaves the headset, when, and to whom: the first thing read before turning Gemini on. */
    const val CONSENT_SUMMARY: String =
        "Each sentence you send goes to our server, then to Google's Gemini, with the sizes of the parts and your table. " +
            "No picture of your room."

    /** On the short card, under [CONSENT_SUMMARY]. The details say it again, and why. */
    const val CONSENT_KEEPS: String = "Google may keep this for up to 30 days. For ages 18 and over."

    val CONSENT_DETAILS: List<String> = listOf(
        "Also sent: the positions of the parts, the two clearance rules, the change level you chose, the app version, " +
            "and your judge code if you saved one. No image, no sound, no device identifier. " +
            "$TURN_ON sends one check that the service is available, without content. " +
            "After that, only a press on a sentence or on $ASK_GEMINI sends something.",
        "Our server is a relay on Google Cloud, in the United States. It does not keep your sentence. " +
            "To limit abuse, it keeps a scrambled form of your IP address in memory, never the address itself.",
        "Google's gemini-4-neon model answers. Google may store the request and the answer for up to 30 days " +
            "to check for abuse. If its filters flag them, people at Google may read them.",
        "Do not type personal or confidential information. For users aged 18 and over.",
        "Turn the AI off at any time: one press, right here.",
        "Privacy policy: $PRIVACY_ADDRESS"
    )

    fun levelLabel(level: DesignLevel): String = when (level) {
        DesignLevel.BRACKET_ONLY -> BRACKET_ONLY_LABEL
        DesignLevel.ALLOW_REDESIGN -> ALLOW_REDESIGN_LABEL
    }

    fun levelHint(level: DesignLevel): String = when (level) {
        DesignLevel.BRACKET_ONLY -> "Uses the travel the bracket already has."
        DesignLevel.ALLOW_REDESIGN -> "Lets Gemini propose a new bracket design."
    }

    /** Turned on, but it could not answer: the badges say what the red line under them says, never `GEMINI ON`. */
    fun unavailableBadge(session: AiSession): String? = when {
        session.phase != AiPhase.READY -> null
        session.failure == AiFailure.NoNetwork -> "NO NETWORK"
        session.failure?.message?.startsWith("Gemini unavailable") == true -> "GEMINI UNAVAILABLE"
        else -> null
    }

    /** Null while the consent text is on screen: it has its own two buttons. */
    fun geminiSwitch(session: AiSession, liveAvailable: Boolean): GeminiSwitch? = when (session.phase) {
        AiPhase.OFF -> if (liveAvailable) GeminiSwitch(OFFLINE_LABEL, TURN_ON_GEMINI, AiCardEvent.TurnOnPressed) else GeminiSwitch(OFFLINE_LABEL, null, null)
        AiPhase.ASKING_CONSENT -> null
        AiPhase.READY -> GeminiSwitch(unavailableBadge(session) ?: TURNED_ON_BADGE, TURN_OFF_GEMINI, AiCardEvent.TurnedOff)
        AiPhase.WAITING -> GeminiSwitch(WAITING_BADGE, TURN_OFF_GEMINI, AiCardEvent.TurnedOff)
    }

    /** An open proposal takes the place of the questions, never of the way to turn Gemini off. */
    fun showsCard(phase: AiPhase, proposalOpen: Boolean): Boolean = !proposalOpen || phase == AiPhase.READY || phase == AiPhase.WAITING

    fun offButtons(liveAvailable: Boolean): List<String> = buildList {
        if (liveAvailable) add(TURN_ON_GEMINI)
        add(REPLAY_RECORDED)
    }

    /**
     * The button beside the field and the key of the keyboard both run the offline planner. Once Gemini is on, a sentence is meant for
     * Gemini: the button asks it, and the key only closes the keyboard.
     */
    fun promptField(phase: AiPhase): PromptField = when (phase) {
        AiPhase.OFF, AiPhase.ASKING_CONSENT -> PromptField(
            button = "Ask", asksGemini = false, keyboardSends = true, visibleCharacters = 34,
            example = VIEW_EXAMPLE, hint = "Ask Copilot (e.g. $VIEW_EXAMPLE)..."
        )
        AiPhase.READY, AiPhase.WAITING -> PromptField(
            button = ASK_GEMINI, asksGemini = true, keyboardSends = false, visibleCharacters = 26,
            example = GAP_EXAMPLE, hint = "e.g. $GAP_EXAMPLE"
        )
    }

    /** The button beside the field is grey when it can do nothing. */
    fun fieldButtonIsActive(session: AiSession, draft: String, isPlanning: Boolean, readiness: AskReadiness): Boolean =
        if (promptField(session.phase).asksGemini) readiness.enabled else draft.isNotBlank() && session.takesSentences(isPlanning)

    /** `Ask Gemini` is beside the field. Once Gemini is on, the recorded answers wait under [MORE]: they are not live. */
    fun readyButtons(): List<String> = listOf(SAME_SENTENCE_OFFLINE)

    /** Why the recorded answers cannot be replayed now, null when they can. */
    fun recordedNotice(state: SpatialSpecState): String? =
        if (state.designVariant == DesignVariant.REV_A_BASELINE) null else REV_B_RECORDED_NOTICE

    fun failureButtons(): List<String> = readyButtons()

    fun waitingButtons(): List<String> = listOf(CANCEL)

    /** The exact request and answer are one press away, not a wall of code under `Apply`. */
    fun exchangeButton(open: Boolean): String = if (open) "Hide request and answer" else "Show request and answer"

    fun waitingLine(elapsedSeconds: Long): String =
        "Gemini is thinking… ${elapsedSeconds.coerceAtLeast(0L)} s"

    fun cleanedSentence(raw: String): String = AiRequestSerializer.cleanSentence(raw)

    fun askReadiness(
        state: SpatialSpecState,
        session: AiSession,
        draft: String,
        isPlanning: Boolean,
        liveAvailable: Boolean
    ): AskReadiness {
        val cleaned = cleanedSentence(draft)
        val count = if (cleaned.isEmpty()) 0 else cleaned.codePointCount(0, cleaned.length)
        val stop = cleaned.isNotEmpty() && SentenceLengths.parse(cleaned) is LengthParse.Stopped
        val revA = state.designVariant == DesignVariant.REV_A_BASELINE
        val validLength = count in 1..AiRequestSerializer.MAX_SENTENCE_CODE_POINTS
        // An open answer hides what the next press would send, and the next answer would take the place of any open plan: it is closed first.
        val enabled = liveAvailable && session.phase == AiPhase.READY && !isPlanning &&
            revA && validLength && !stop && state.pendingProposal == null
        val requestJson = if (validLength && !stop) {
            val table = if (state.isSurfaceLocked && state.detectedSurface.isDetected) {
                state.detectedSurface.widthMeters to state.detectedSurface.depthMeters
            } else {
                null to null
            }
            AiRequestSerializer.serialize(cleaned, session.level, table.first, table.second)
        } else {
            null
        }
        return AskReadiness(
            counter = "$count/${AiRequestSerializer.MAX_SENTENCE_CODE_POINTS}",
            cleaned = cleaned,
            stopReason = stop,
            enabled = enabled,
            requestJson = requestJson,
            revBNotice = if (revA) null else REV_B_NOTICE
        )
    }

    fun readyCardText(readiness: AskReadiness, failure: AiFailure?): ReadyCardText = ReadyCardText(
        failureMessage = failure?.message,
        counter = readiness.counter,
        stopReason = if (readiness.stopReason) STOP_REASON else null,
        revBNotice = readiness.revBNotice,
        requestJson = readiness.requestJson
    )

    fun partLabelTitle(partId: PartId): String = when (partId) {
        PartId.AVIONICS_BAY -> "Avionics bay"
        PartId.CORE_MANIFOLD -> "Core manifold"
        PartId.LIDAR_DOME -> "LiDAR turret"
        PartId.THERMAL_RADIATOR -> "Thermal radiator"
        PartId.BASE_RING -> "Berthing collar"
    }

    fun axisWords(axis: SectionAxis): String = when (axis) {
        SectionAxis.X_LATERAL -> "side to side"
        SectionAxis.Y_AXIAL -> "up and down"
        SectionAxis.Z_FORE_AFT -> "front to back"
    }

    fun understoodLines(proposal: DiagnosisProposal): List<AiCardLine> {
        val ai = proposal.ai ?: return emptyList()
        if (ai.rules.isEmpty()) return listOf(AiCardLine(NO_DISTANCE))
        val nominal = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        val lines = mutableListOf<AiCardLine>()
        var alreadyMet = false
        ai.rules.forEachIndexed { index, rule ->
            lines += AiCardLine(
                "${partLabelTitle(rule.partA)} ↔ ${rule.partB.plainName}, " +
                    "${axisWords(rule.axis)}: at least ${formatNeeds(rule.minGapMm)} mm"
            )
            val spec = ClearanceRuleSpec(
                id = "Q${index + 1}",
                label = "Requested",
                partA = rule.partA,
                partB = rule.partB,
                axis = rule.axis,
                requiredMm = rule.minGapMm.toFloat()
            )
            if (GeometryDiagnosisEngine.measureRule(nominal, spec).status == ConstraintStatus.PASS) {
                alreadyMet = true
            }
        }
        if (alreadyMet) lines += AiCardLine(ALREADY_MET, AiCardTone.AMBER)
        return lines
    }

    private fun movePhrases(move: AiMove): List<String> {
        val parts = mutableListOf<String>()
        if (abs(move.dxMm) > 1e-6) {
            val amount = formatMoveMm(move.dxMm)
            parts += when (move.partId) {
                PartId.AVIONICS_BAY ->
                    if (move.dxMm < 0) "$amount mm away from the core" else "$amount mm toward the core"
                PartId.CORE_MANIFOLD, PartId.LIDAR_DOME, PartId.THERMAL_RADIATOR, PartId.BASE_RING ->
                    if (move.dxMm < 0) "$amount mm left" else "$amount mm right"
            }
        }
        if (abs(move.dyMm) > 1e-6) {
            val amount = formatMoveMm(move.dyMm)
            parts += if (move.dyMm < 0) "$amount mm down" else "$amount mm up"
        }
        if (abs(move.dzMm) > 1e-6) {
            val amount = formatMoveMm(move.dzMm)
            parts += if (move.dzMm < 0) "$amount mm back" else "$amount mm forward"
        }
        return parts
    }

    private fun moveKind(move: AiMove): String =
        if (AiDesignEnvelope.contains(DesignLevel.BRACKET_ONLY, move)) {
            "bracket travel"
        } else {
            "design change"
        }

    fun moveSentence(move: AiMove): String =
        "${partLabelTitle(move.partId)} ${movePhrases(move).joinToString(", ")}"

    fun moveLine(move: AiMove): String =
        "${partLabelTitle(move.partId)}: ${movePhrases(move).joinToString(", ")} · ${moveKind(move)}"

    fun proposedMoveLines(proposal: DiagnosisProposal): List<AiCardLine> {
        val ai = proposal.ai ?: return emptyList()
        return ai.moves.filter { !it.isZero }.map { AiCardLine(moveLine(it)) }
    }

    /** One line per gap, those asked for first: before and after, the distance asked for, the rule of the plan, and whether both are met. */
    fun geometryCheckLines(proposal: DiagnosisProposal): List<AiCardLine> {
        val ai = proposal.ai ?: return emptyList()
        val nominal = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        val asked = ai.rules.mapIndexed { index, rule ->
            ClearanceRuleSpec("G${index + 1}", "Requested", rule.partA, rule.partB, rule.axis, rule.minGapMm.toFloat())
        }
        return (asked + nominal.rules).groupBy { setOf(it.partA, it.partB) to it.axis }.values.map { limits ->
            val findings = limits.mapNotNull { limit -> proposal.findings.firstOrNull { it.ruleId == limit.id } }
            val met = findings.size == limits.size && findings.all { it.status == ConstraintStatus.PASS }
            val before = formatFixed1(GeometryDiagnosisEngine.measureRule(nominal, limits.first()).measuredGapMm.toDouble())
            val after = findings.firstOrNull()?.let { "${formatFixed1(it.measuredGapMm.toDouble())} mm" } ?: "—"
            val needs = limits.filter { it in asked }.maxOfOrNull { it.requiredMm }?.let { "asked ${formatNeeds(it.toDouble())} · " }.orEmpty() +
                nominal.rules.firstOrNull { it in limits }?.let { "rule ${formatNeeds(it.requiredMm.toDouble())} · " }.orEmpty()
            AiCardLine(
                "${gapName(limits.last())} $before → $after · $needs" + if (met) "PASS" else "NOT MET",
                if (met) AiCardTone.GREEN else AiCardTone.AMBER
            )
        }
    }

    private fun gapName(limit: ClearanceRuleSpec): String = when (limit.id) {
        GeometryBaseCatalog.RULE_AVN_CORE_ID -> GapNames.title(GapNames.CABLE)
        GeometryBaseCatalog.RULE_OPT_AVN_ID -> GapNames.title(GapNames.LIDAR)
        else -> "${partLabelTitle(limit.partA)} ↔ ${limit.partB.plainName}"
    }

    private fun reconstructedRequest(ai: AiProvenance): ChangeRequest = ChangeRequest(
        moves = ai.moves,
        rules = ai.rules.map { AiRule(it.partA, it.partB, it.axis, it.minGapMm, it.description) },
        view = ai.view,
        assumptions = ai.assumptions,
        feasibleClaim = ai.feasibleClaim,
        explanation = ai.explanation
    )

    private fun failingRequestedIndex(proposal: DiagnosisProposal, ai: AiProvenance): Int? {
        if (ai.rules.isEmpty()) return null
        val found = ai.rules.indices.firstOrNull { index ->
            val finding = proposal.findings.firstOrNull { it.ruleId == "G${index + 1}" }
            finding != null && finding.status != ConstraintStatus.PASS
        }
        return found ?: ai.rules.indices.last()
    }

    private fun bestL2Gap(
        proposal: DiagnosisProposal,
        ai: AiProvenance,
        ruleIndex: Int
    ): Double? {
        val verification = ProposalVerifier.verify(
            proposal.userPrompt,
            DesignLevel.ALLOW_REDESIGN,
            reconstructedRequest(ai)
        )
        return verification.best["G${ruleIndex + 1}"]?.inL2Mm?.toDouble()
    }

    fun refusalLines(proposal: DiagnosisProposal): List<AiCardLine> {
        val ai = proposal.ai ?: return emptyList()
        val nominal = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        val lines = mutableListOf<AiCardLine>()
        // With Rev B on the table every answer is refused, whatever its gaps are.
        if (proposal.infeasibleReason == REV_B_NOTICE) lines += AiCardLine(REV_B_NOTICE, AiCardTone.RED)
        for (refusal in AiRefusal.entries) {
            if (refusal !in ai.refusals) continue
            when (refusal) {
                AiRefusal.OUT_OF_RANGE -> {
                    val limits = if (ai.designLevel == 1) "bracket limits" else "design limits"
                    lines += AiCardLine(
                        "Refused: the proposal moves a part beyond the $limits.",
                        AiCardTone.RED
                    )
                }
                AiRefusal.MODEL_DECLINED -> lines += AiCardLine(
                    "No geometry change proposed. Ask for a gap, or use the controls below for a cut or another view.",
                    AiCardTone.RED
                )
                AiRefusal.DEGRADED_RULE -> {
                    val degraded = nominal.rules.firstNotNullOfOrNull { rule ->
                        val before = GeometryDiagnosisEngine.measureRule(nominal, rule)
                        val after = proposal.findings.firstOrNull { it.ruleId == rule.id }
                        if (after != null && after.status == ConstraintStatus.WARNING &&
                            after.measuredGapMm < before.measuredGapMm - 0.001f
                        ) {
                            Triple(rule, before.measuredGapMm, after.measuredGapMm)
                        } else {
                            null
                        }
                    }
                    if (degraded != null) {
                        val (rule, before, after) = degraded
                        lines += AiCardLine(
                            "Refused: this makes an existing clearance worse: " +
                                "${rule.partA.plainName} ↔ ${rule.partB.plainName}, " +
                                "${formatFixed1(before.toDouble())} → ${formatFixed1(after.toDouble())} mm.",
                            AiCardTone.RED
                        )
                    }
                }
                AiRefusal.TARGET_NOT_MET -> {
                    val index = failingRequestedIndex(proposal, ai)
                    if (index == null) {
                        lines += AiCardLine(
                            "Refused: these moves do not fix any failing clearance.",
                            AiCardTone.RED
                        )
                    } else {
                        val rule = ai.rules[index]
                        val asked = rule.minGapMm
                        val margin = proposal.bestAchievableMarginMm?.toDouble()
                        val currentBest = if (margin != null) asked + margin else asked
                        val afterGap = proposal.findings
                            .firstOrNull { it.ruleId == "G${index + 1}" }
                            ?.measuredGapMm?.toDouble()
                        val currentLevel = DesignLevel.entries.firstOrNull { it.wire == ai.designLevel }
                            ?: DesignLevel.BRACKET_ONLY
                        if (margin != null && margin >= -0.05) {
                            val movesGap = afterGap ?: currentBest
                            lines += AiCardLine(
                                "Refused: these moves give ${formatFixed1(movesGap)} mm, " +
                                    "you asked for ${formatFixed1(asked)} mm. " +
                                    "This gap alone could reach ${formatFixed1(floorTenths(currentBest))} mm. Ask again.",
                                AiCardTone.RED
                            )
                        } else {
                            val displayedBest = floorTenths(currentBest)
                            val shortfall = asked - displayedBest
                            lines += AiCardLine(
                                "Refused: best possible ${formatFixed1(displayedBest)} mm, " +
                                    "you asked for ${formatFixed1(asked)} mm " +
                                    "(${formatFixed1(shortfall)} mm short).",
                                AiCardTone.RED
                            )
                        }
                        if (currentLevel == DesignLevel.BRACKET_ONLY) {
                            val bestL2 = bestL2Gap(proposal, ai, index)
                            if (bestL2 != null && bestL2 >= asked - 0.05) {
                                lines += AiCardLine(
                                    "$ALLOW_REDESIGN_LABEL could reach ${formatFixed1(floorTenths(bestL2))} mm.",
                                    AiCardTone.AMBER
                                )
                            }
                        }
                    }
                }
                AiRefusal.UNCOVERED_REQUIREMENT -> {
                    val uncovered = SentenceLengths.uncovered(
                        proposal.userPrompt,
                        reconstructedRequest(ai)
                    )
                    if (uncovered.isEmpty()) {
                        lines += AiCardLine(
                            "Refused: a length is in your sentence but not in the answer. " +
                                "Rephrase with clearances only.",
                            AiCardTone.RED
                        )
                    } else {
                        for (length in uncovered) {
                            lines += AiCardLine(
                                "Refused: “${length.text}” is in your sentence but not in the answer. " +
                                    "Rephrase with clearances only.",
                                AiCardTone.RED
                            )
                        }
                    }
                }
                AiRefusal.ROOM_OVERFLOW -> lines += AiCardLine(
                    "Refused: this does not fit on your table. The geometry itself was not refused.",
                    AiCardTone.RED
                )
                AiRefusal.NOT_HERE -> {
                    val plan = proposal.roomPlan
                    val what = if (ai.view == AiView.EXPLODE && (plan?.requestedExplodeFraction ?: 0f) > 0f) "the exploded view" else "the change"
                    val overrun = TableFitPlanner.pastTheUsableEdge(plan?.overrunMeters ?: 0f, exactTenths = true)
                    val gaps = if (proposal.findings.all { it.status == ConstraintStatus.PASS }) {
                        "The gaps themselves pass."
                    } else {
                        "The geometry itself was not refused."
                    }
                    lines += AiCardLine(
                        "Refused at this place: $what goes $overrun. $gaps " +
                            "Slide the module away from the edge: this answer is checked again on the way.",
                        AiCardTone.RED
                    )
                }
            }
        }
        return lines
    }

    fun assumptions(ai: AiProvenance): List<String> = ai.assumptions

    fun saysLine(ai: AiProvenance): String = "$GEMINI_SAYS “${ai.explanation}”"

    /** Not when the table, the place or the revision refuses: they say nothing against Gemini's geometry. */
    fun disagreementLine(proposal: DiagnosisProposal): String? {
        val ai = proposal.ai ?: return null
        val geometryAgrees = AiRefusal.ROOM_OVERFLOW in ai.refusals || AiRefusal.NOT_HERE in ai.refusals ||
            proposal.infeasibleReason == REV_B_NOTICE
        return if (ai.feasibleClaim && ai.verdict == AiVerdict.REJECTED && !geometryAgrees) DISAGREEMENT else null
    }

    fun viewClampedLine(proposal: DiagnosisProposal): String? =
        if (proposal.ai?.viewClampedByRoom == true) CLAMPED_BY_ROOM else null

    fun startsFromLine(): String = STARTS_FROM

    /** `Apply` never moves the model on the table without this line. */
    fun placeLine(proposal: DiagnosisProposal, state: SpatialSpecState): String? {
        val toTheMiddle = proposal.status != DiagnosisStatus.INFEASIBLE && (
            proposal.roomPlan?.viewMode == RoomPlanViewMode.ISOLATE || proposal.actions.any { it is SpatialAction.SetSurfaceOffset }
        )
        val stands = state.surfaceOffsetXMeters != 0f || state.surfaceOffsetZMeters != 0f
        return TO_THE_MIDDLE.takeIf { toTheMiddle && stands }
    }

    /** What `Apply` changes beside the parts, on the card before it is pressed. */
    fun beforeApply(proposal: DiagnosisProposal, state: SpatialSpecState): List<String> =
        listOfNotNull(proposal.ai?.let { manualMoveLine(it, state) }, placeLine(proposal, state), cutLine(proposal, state))

    /** Read from what `Apply` does with it: the plan can ask for a cut of its own, and the table for two parts alone. */
    private fun cutLine(proposal: DiagnosisProposal, state: SpatialSpecState): String? {
        val wanted = proposal.actions.filterIsInstance<SpatialAction.SetSectionCut>().lastOrNull()?.enabled ?: state.sectionCutEnabled
        return CUT_TURNED_OFF.takeIf { wanted && !SpatialSpecReducer.reduce(state, SpatialAction.ConfirmCopilotProposal).sectionCutEnabled }
    }

    /** Above `Apply`, so only when the card has that button. */
    private fun manualMoveLine(ai: AiProvenance, state: SpatialSpecState): String? =
        if (hasApply(ai) &&
            (abs(state.manualAvionicsOffsetXMeters) > 1e-6f || abs(state.manualAvionicsOffsetYMeters) > 1e-6f)
        ) {
            MANUAL_MOVE
        } else {
            null
        }

    fun sourceBadge(ai: AiProvenance): String = ai.source.badge

    /** Gemini's badge, when the open proposal, or else the layout on the table, comes from it. */
    fun sourceBadge(state: SpatialSpecState): String? = if (state.pendingProposal != null) {
        state.pendingProposal.ai?.source?.badge
    } else {
        state.intentLog.firstOrNull { it.decision == "APPLIED" && it.caseId == state.activeGeometryCaseId && it.ai != null }?.ai?.source?.badge
    }

    /**
     * Badge of the copilot panel: who made the open proposal, or else what is on the table. With Gemini on, nothing is said of a layout as
     * drawn, unless a scenario or typed words made its view.
     */
    fun modeBadge(session: AiSession, sourceBadge: String?, isPlanning: Boolean, state: SpatialSpecState): String = when {
        session.phase == AiPhase.WAITING -> WAITING_BADGE
        state.pendingProposal == null && unavailableBadge(session) != null -> unavailableBadge(session)!!
        sourceBadge != null -> sourceBadge
        isPlanning -> "PLANNING…"
        state.pendingProposal != null -> CopilotExecutionMode.OFFLINE_COMPUTED.badgeLabel
        session.phase == AiPhase.READY && state.lastExecutionMode == CopilotExecutionMode.OFFLINE_DETERMINISTIC &&
            !state.presetViewApplied -> TURNED_ON_BADGE
        else -> state.lastExecutionMode.badgeLabel
    }

    fun capturedDate(isoUtc: String): String = try {
        DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
            .withZone(ZoneOffset.UTC)
            .format(Instant.parse(isoUtc))
    } catch (_: Exception) {
        isoUtc.take(10)
    }

    fun recordedCaptureLine(ai: AiProvenance): String? =
        if (ai.source == AiSource.RECORDED) {
            "${ai.source.badge} · captured ${capturedDate(ai.capturedAtUtc)}"
        } else {
            null
        }

    /** The setting chosen when the answer was recorded: the buttons of the panel show today's choice, not that one. */
    fun recordedLevelLine(ai: AiProvenance): String? =
        if (ai.source == AiSource.RECORDED) {
            "Recorded with: ${levelLabel(DesignLevel.entries.first { it.wire == ai.designLevel })}"
        } else {
            null
        }

    fun recordedDisclaimer(ai: AiProvenance): String? =
        if (ai.source == AiSource.RECORDED) RECORDED_DISCLAIMER else null

    fun hasApply(ai: AiProvenance): Boolean = ai.verdict != AiVerdict.REJECTED

    fun actionLabels(ai: AiProvenance): List<String> =
        if (hasApply(ai)) listOf(APPLY, DISMISS) else listOf(CLOSE)

    fun actionLabels(proposal: DiagnosisProposal): List<String> =
        proposal.ai?.let { actionLabels(it) } ?: emptyList()

    fun proposalCardButtons(proposal: DiagnosisProposal): List<String> = actionLabels(proposal)

    fun metaLine(ai: AiProvenance): String {
        val seconds = String.format(Locale.US, "%.1f", ai.latencyMs / 1000.0)
        return "model ${ai.modelRequested} · version ${ai.modelVersion} · $seconds s · " +
            "prompt_id ${ai.promptId} · request_id ${ai.requestId.take(8)}"
    }

    fun receivedLines(exchange: AiExchange?): List<String> {
        val value = exchange ?: return emptyList()
        return listOf(value.requestJson, value.envelope.modelInput)
    }

    fun returnedLines(exchange: AiExchange?): List<String> =
        exchange?.let { listOf(it.envelope.modelOutput) } ?: emptyList()

    fun comparisonOfflineLines(
        state: SpatialSpecState,
        response: SpatialCopilotResponse
    ): List<String> {
        if (response.computedProposal != null) {
            return response.actions.mapNotNull { translateOfflineAction(it) } + geometryChanged(changesGeometry(state, response.computedProposal))
        }
        // This one runs at once: what it would do on this table is known by doing it.
        val after = SpatialSpecReducer.reduce(state, response.toExecutableAction())
        if (after.intentLog.firstOrNull()?.decision == "REFUSED") return listOf("Refused: cannot fit on this table", geometryChanged(false))
        val steps = response.actions.map { if (it is SpatialAction.SetExplodeFactor) it.copy(factor = after.explodeFactor) else it }
        val moves = PartId.entries.any { !sameCenter(closedCenter(state, it), closedCenter(after, it)) }
        return steps.mapNotNull { translateOfflineAction(it, after) } + geometryChanged(moves)
    }

    private fun geometryChanged(changed: Boolean): String = "Geometry changed: ${if (changed) "yes" else "no"}"

    private fun translateOfflineAction(action: SpatialAction, after: SpatialSpecState? = null): String? {
        if (action is SpatialAction.SetClearanceZones) {
            return if (action.visible) "Clearance envelopes on" else "Clearance envelopes off"
        }
        if (action == SpatialAction.ToggleClearanceZones) return "Toggles clearance envelopes"
        if (action is SpatialAction.SelectPart) return "Selects the ${action.partId.plainName}"
        if (action is SpatialAction.SetSectionCut) {
            return if (action.enabled) "Section cut on" else "Section cut off"
        }
        if (action is SpatialAction.SetMeasurementPins) {
            return if (action.visible) "Measurement pins on" else "Measurement pins off"
        }
        if (action == SpatialAction.ToggleMeasurementPins) return "Toggles measurement pins"
        if (action is SpatialAction.SetExplodeFactor) {
            return "Exploded view ${(action.factor.coerceIn(0f, 1f) * 100f).roundToInt()}%"
        }
        if (action is SpatialAction.SetDesignVariant) {
            return when (action.variant) {
                DesignVariant.REV_B_MITIGATED -> "Simulates Rev B geometry"
                DesignVariant.REV_A_BASELINE -> "Returns to Rev A geometry"
            }
        }
        if (action is SpatialAction.ManuallyMoveAvionics) return "Moves the avionics bay by hand"
        if (action is SpatialAction.SetAssemblyScale) return "Scales the assembly"
        if (action is SpatialAction.SetIsolation) {
            return if (action.partIds.isEmpty()) "Shows every part" else "Shows only the ${action.partIds.joinToString(" and the ") { it.plainName }}"
        }
        if (action is SpatialAction.SetSurfaceOffset) {
            return if (action.offsetXMeters == 0f && action.offsetZMeters == 0f) TO_THE_MIDDLE.removeSuffix(".") else "Moves the module on the table"
        }
        if (action is SpatialAction.SetTurntableYaw || action is SpatialAction.RotateTurntable) return "Turns the module"
        if (action is SpatialAction.SnapToSurface) {
            return when {
                after != null && !after.isSurfaceLocked -> "Keeps the module floating — table too far"
                after?.surfacePlacementMode == SurfacePlacementMode.REFERENCE_FALLBACK ->
                    "Puts the module on a reference tabletop"
                else -> "Puts the module on the table"
            }
        }
        if (action == SpatialAction.FloatInStage) return "Takes the module off the table"
        if (action == SpatialAction.ResetWorkspace) return "Resets the stage"
        return null
    }

    /** Where a part is without the exploded view, which moves nothing. */
    private fun closedCenter(state: SpatialSpecState, id: PartId): Vec3 =
        EffectiveGeometry.boxFor(state.copy(explodeFactor = 0f), id).centerMeters

    private fun sameCenter(a: Vec3, b: Vec3): Boolean = abs(a.x - b.x) <= 1e-4f && abs(a.y - b.y) <= 1e-4f && abs(a.z - b.z) <= 1e-4f

    /** Whether the parts would stand elsewhere with this [proposal]. A refused one moves nothing. */
    private fun changesGeometry(state: SpatialSpecState, proposal: DiagnosisProposal?): Boolean {
        val proposedCase = proposal?.takeUnless { it.isInfeasible }?.caseSpec ?: return false
        val currentCase = EffectiveGeometry.caseForState(state)
        return PartId.entries.any { id ->
            val proposed = EffectiveGeometry.boxFor(
                proposedCase,
                id,
                explodeFactor = 0f,
                designVariant = state.designVariant
            ).centerMeters
            val current = EffectiveGeometry.boxFor(
                currentCase,
                id,
                explodeFactor = 0f,
                designVariant = state.designVariant
            ).centerMeters
            !sameCenter(proposed, current)
        }
    }

    fun comparisonGeminiLines(
        state: SpatialSpecState,
        proposal: DiagnosisProposal?
    ): List<String> {
        val ai = proposal?.ai ?: return emptyList()
        val lines = ai.moves.filter { !it.isZero }.map { moveSentence(it) }.toMutableList()
        lines += "${geometryChanged(changesGeometry(state, proposal))} · ${ai.verdict.name}"
        return lines
    }

    fun comparison(
        state: SpatialSpecState,
        offlineResponse: SpatialCopilotResponse,
        proposal: DiagnosisProposal?,
        sentence: String = proposal?.userPrompt.orEmpty()
    ): OfflineComparison = OfflineComparison(
        offlineLines = comparisonOfflineLines(state, offlineResponse),
        geminiLines = comparisonGeminiLines(state, proposal),
        about = comparedQuestion(state, sentence, proposal?.ai?.requestId)
    )

    /**
     * The comparison, as long as the card is about what was compared: the question of the open proposal, or the one in the text field, on the
     * same plan, at the same place and in the same view. A proposal can leave without its buttons: another revision, a hand on the bay, another
     * table.
     */
    fun comparisonOnScreen(session: AiSession, state: SpatialSpecState, draft: String = ""): OfflineComparison? {
        val comparison = session.comparison ?: return null
        val open = state.pendingProposal?.takeIf { it.ai != null }
        val question = comparedQuestion(
            state = state,
            sentence = open?.userPrompt ?: AiRequestSerializer.cleanSentence(draft),
            requestId = open?.ai?.requestId
        )
        return comparison.takeIf { it.about == question }
    }

    private fun comparedQuestion(
        state: SpatialSpecState,
        sentence: String,
        requestId: String?
    ): ComparedQuestion = ComparedQuestion(
        sentence = sentence,
        requestId = requestId,
        plan = EffectiveGeometry.caseForState(state),
        context = ProposalContext.from(state),
        snapOutcome = state.snapPlacementOutcome
    )

    private fun formatFixed1(value: Double): String =
        String.format(Locale.US, "%.1f", value)

    private fun floorTenths(value: Double): Double = floor((value + 0.001) * 10.0) / 10.0

    private fun formatNeeds(value: Double): String = trimNumber(value, 2)

    private fun formatMoveMm(value: Double): String = trimNumber(abs(value), 2)

    private fun trimNumber(value: Double, decimals: Int): String {
        val factor = Math.pow(10.0, decimals.toDouble())
        val rounded = round(value * factor) / factor
        if (rounded == 0.0) return "0"
        val text = String.format(Locale.US, "%.${decimals}f", rounded)
        return text.trimEnd('0').trimEnd('.')
    }
}
