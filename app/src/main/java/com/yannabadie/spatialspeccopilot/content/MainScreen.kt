package com.yannabadie.spatialspeccopilot.content

import com.yannabadie.spatialspeccopilot.copilot.GeometryDiagnosisEngine
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRequestSerializer
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.AssumedLengths
import com.yannabadie.spatialspeccopilot.copilot.ai.LengthParse
import com.yannabadie.spatialspeccopilot.copilot.ai.ProposalVerifier
import com.yannabadie.spatialspeccopilot.copilot.ai.ReadyRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.SentenceLengths
import com.yannabadie.spatialspeccopilot.copilot.ai.geminiIsOn
import com.yannabadie.spatialspeccopilot.model.ActiveLayoutPolicy
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiProvenance
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.EdgeMarks
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.GapLabel
import com.yannabadie.spatialspeccopilot.model.GapMark
import com.yannabadie.spatialspeccopilot.model.GapMarks
import com.yannabadie.spatialspeccopilot.model.GapNames
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.MainPanel
import com.yannabadie.spatialspeccopilot.model.MainScene
import com.yannabadie.spatialspeccopilot.model.ModuleFrame
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.RoomDiagnosisPlanner
import com.yannabadie.spatialspeccopilot.model.RoomPlanSummary
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SceneGapLine
import com.yannabadie.spatialspeccopilot.model.SceneVerdict
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SceneVerdictTone
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/** What the one card of the screen is about: one thing at a time. */
enum class MainStep { PLACE, SEARCHING, ROOM_REFUSED, COME_CLOSER, NO_TABLE, TABLE_LOST, MODULE, CONSENT, REQUESTS, WRITING, THINKING, ANSWER, SAVED }

enum class MainPage { NONE, LIVE, RECORDED, WRITING }

/** What the person has opened on the card. The rest of the card follows the module and the AI. */
data class MainPath(
    val page: MainPage = MainPage.NONE,
    val draft: String = "",
    /** The app put the sentence there to be corrected. Nothing else shows that it can be changed. */
    val given: Boolean = false,
    val withoutTable: Boolean = false,
    val consentDetails: Boolean = false,
    /** Live answers are asked for again after one that failed: the list no longer replays the recorded ones. */
    val liveAgain: Boolean = false
)

sealed interface MainPress {
    data object Place : MainPress
    data object SearchAgain : MainPress
    data object StayWithoutTable : MainPress
    data object AskTheAi : MainPress
    data object Replay : MainPress
    data class Choose(val request: ReadyRequest) : MainPress
    data object ChooseTooMuch : MainPress
    data object Write : MainPress
    data class Correct(val sentence: String) : MainPress
    data object Send : MainPress
    data object TryLive : MainPress
    data object Back : MainPress
    data object TurnOn : MainPress
    data object NotNow : MainPress
    data object ConsentDetails : MainPress
    data object TurnOff : MainPress
    data object Cancel : MainPress
    data object Apply : MainPress
    data object Close : MainPress
    data object ShowWhole : MainPress
    data object ShowWhatFits : MainPress
    data object FirstDesign : MainPress
    data object StartAgain : MainPress
    data object Save : MainPress
    data object SavedSeen : MainPress
}

enum class MainButtonKind { MAIN, LIGHT, SENTENCE, QUIET }

data class MainButton(val text: String, val press: MainPress, val kind: MainButtonKind = MainButtonKind.LIGHT, val enabled: Boolean = true)

/** Sizes of the card, in dp and sp. The stage needs its height before it is drawn, to find it a place. */
object MainCardSizes {
    const val PADDING = 18f
    const val GAP = 8f
    const val TITLE = 20f
    const val TITLE_LINE = 25f
    const val TEXT = 16f
    const val TEXT_LINE = 21f
    const val SMALL = 13f
    const val SMALL_LINE = 18f

    /** Between two paragraphs of small text. */
    const val SMALL_GAP = 6f
    const val CHECK = 24f
    const val MAIN_BUTTON = 46f
    const val LIGHT_BUTTON = 40f
    const val QUIET_BUTTON = 32f
    const val SENTENCE_PADDING = 9f
    const val FIELD = 92f
    const val TOOLS = 40f

    /** Lines of a text of this size on the card, by the mean width of a [letter] of PICO's font. */
    fun rows(text: String, sp: Float, aside: Float = 0f, letter: Float = 0.53f): Int {
        val letters = ((MainPanel.CARD.widthDp - 2f * PADDING - aside) / (sp * letter)).toInt()
        return text.lines().sumOf { line ->
            var rows = 1
            var used = 0
            for (word in line.split(' ')) {
                if (used > 0 && used + 1 + word.length > letters) { rows++; used = word.length } else used += word.length + if (used > 0) 1 else 0
            }
            rows
        }
    }

    /** The height of the details of the consent, which are read whole. In the emulator their long lines hold 48 to 55 letters. */
    fun details(paragraphs: List<AiCardLine>): Float = paragraphs.map { SMALL_LINE * rows(it.text, SMALL, letter = 0.48f) }.sum() + SMALL_GAP * (paragraphs.size - 1)
}

/** Everything that is written on the card, and what can be pressed on it. */
data class MainCard(
    val step: MainStep,
    val title: String,
    /** Beside the title of an answer: where it comes from. */
    val note: String? = null,
    val lines: List<AiCardLine> = emptyList(),
    val checks: List<SceneGapLine> = emptyList(),
    val buttons: List<MainButton> = emptyList(),
    val back: Boolean = false,
    val writes: Boolean = false,
    /** The switch of the engineer's tools stands at the foot of the card. */
    val tools: Boolean = false
)

data class MainInputs(
    val state: SpatialSpecState,
    val session: AiSession = AiSession(),
    val path: MainPath = MainPath(),
    val searching: Boolean = false,
    val liveAvailable: Boolean = false
) {
    val onTable: Boolean get() = state.isSurfaceLocked && state.detectedSurface.isDetected
}

/**
 * The screen without the engineer's tools: the module with its marks, one sign and one card. Everything that is written on it comes from here,
 * without a word that only the engineers of the module would know.
 */
object MainScreen {
    const val TOOLS = "Engineer’s tools"
    const val PLACE = "Place it on my table"
    const val PRIVACY = "Uses the shape of your room.\nNo picture leaves your headset."
    const val ASK = "Ask the AI"
    const val REPLAY = "Replay a recorded answer"
    const val PULL = "Pull"
    const val SLIDE = "Slide the whole module this way"
    const val TOO_TIGHT = "Too tight? Say how much."
    const val WITHOUT_TABLE = "Stay without a table"

    /** The recorded answer to a request that no design of this module can meet. */
    const val TOO_MUCH_ID = "REC-3"

    /** In the empty field. */
    const val EXAMPLE = "A hand must fit between the box and the column."
    private const val START_AGAIN = "Start again"
    private const val NOTHING_CHANGED = "Nothing was changed."
    private const val TABLE_TOO_SMALL = "This table is too small"
    private const val NOT_MOVED_YET = "Not moved yet."
    private const val STILL_WORKS = "These answers work offline: press one."
    private const val CAN_BE_CHANGED = "Press the sentence to change it."

    fun step(on: MainInputs): MainStep {
        val state = on.state
        return when {
            state.showSignOffCard && state.lastSignOffBrief != null -> MainStep.SAVED
            state.pendingProposal?.ai != null -> MainStep.ANSWER
            on.session.phase == AiPhase.WAITING -> MainStep.THINKING
            on.session.phase == AiPhase.ASKING_CONSENT -> MainStep.CONSENT
            on.path.page == MainPage.WRITING -> MainStep.WRITING
            on.path.page != MainPage.NONE -> MainStep.REQUESTS
            on.onTable -> MainStep.MODULE
            on.searching -> MainStep.SEARCHING
            on.path.withoutTable -> MainStep.MODULE
            state.surfaceDiscoveryState == SurfaceDiscoveryState.TABLE_TOO_FAR && state.surfaceFarTable != null -> MainStep.COME_CLOSER
            state.surfacePermissionState == SurfacePermissionState.DENIED -> MainStep.ROOM_REFUSED
            state.surfaceDiscoveryState == SurfaceDiscoveryState.TABLE_LOST -> MainStep.TABLE_LOST
            state.isSurfaceLocked -> MainStep.NO_TABLE
            else -> MainStep.PLACE
        }
    }

    // ---- The sign -------------------------------------------------------------------------------------------------------------------------

    /** The sign over the module, once it stands on a real table. The details of the consent, the tallest card, take its place while they are read. */
    fun sign(on: MainInputs): SceneVerdict {
        val state = on.state
        if (!on.onTable || (on.path.consentDetails && step(on) == MainStep.CONSENT)) return SceneVerdict()
        val proposal = state.pendingProposal
        return when {
            proposal?.ai != null -> answerSign(proposal, proposal.ai, state)
            on.session.phase == AiPhase.WAITING -> SceneVerdict(true, "The AI is thinking…", "Usually about 20 seconds", SceneVerdictTone.NEUTRAL)
            tooBig(state) -> SceneVerdict(true, TABLE_TOO_SMALL, "The module goes ${overrun(state)}", SceneVerdictTone.RED)
            !state.isWhole -> SceneVerdictPolicy.evaluate(state).let { if (it.tone == SceneVerdictTone.RED) it.copy(primary = TABLE_TOO_SMALL, secondary = holds(state)) else it }
            else -> {
                val short = shortGaps(state).size
                SceneVerdict(
                    visible = true,
                    primary = if (short == 0) "Both gaps are right" else tooSmall(short),
                    secondary = if (state.tableFitRefusalMessage != null) "The module stops at the edge" else "The module fits your table",
                    tone = if (short == 0) SceneVerdictTone.GREEN else SceneVerdictTone.AMBER
                )
            }
        }
    }

    private fun answerSign(proposal: DiagnosisProposal, ai: AiProvenance, state: SpatialSpecState): SceneVerdict {
        fun sign(primary: String, secondary: String, tone: SceneVerdictTone) = SceneVerdict(true, primary, secondary, tone)
        return when {
            AiRefusal.NOT_HERE in ai.refusals -> sign("NOT HERE", "The answer is right. The place is not.", SceneVerdictTone.RED)
            AiRefusal.ROOM_OVERFLOW in ai.refusals -> sign(TABLE_TOO_SMALL, NOTHING_CHANGED, SceneVerdictTone.RED)
            ai.verdict == AiVerdict.VERIFIED -> sign("This answer works", onThisTable(proposal.roomPlan) ?: "Both gaps are right, and it fits your table", SceneVerdictTone.GREEN)
            ai.verdict == AiVerdict.PARTIAL -> sign(tooSmall(proposal.findings.count { !it.ruleId.startsWith("G") && it.status != ConstraintStatus.PASS }), "The rest of the answer works", SceneVerdictTone.AMBER)
            state.designVariant != DesignVariant.REV_A_BASELINE -> sign("Not on this design", NOTHING_CHANGED, SceneVerdictTone.RED)
            else -> sign("This cannot be done", NOTHING_CHANGED, SceneVerdictTone.RED)
        }
    }

    /** « It holds 2 of 5 parts, at 65% of true size » */
    private fun holds(state: SpatialSpecState): String = "It holds ${state.renderedVisiblePartIds.size} of ${PartId.entries.size} parts" +
        if (abs(state.assemblyScale - 1f) < 0.005f) "" else String.format(Locale.US, ", at %.0f%% of true size", state.assemblyScale * 100f)

    /** On a small table an answer is right, and still not shown whole or at its size. Null when it is. */
    private fun onThisTable(plan: RoomPlanSummary?): String? = when {
        plan == null || !plan.available -> null
        plan.viewMode == RoomPlanViewMode.ISOLATE -> if (plan.isolatedPartIds.size == 1) "This table only holds one part" else "This table only holds ${plan.isolatedPartIds.size} parts"
        plan.changedScale -> String.format(Locale.US, "It fits your table at %.0f%% of its size", plan.plannedScale * 100f)
        else -> null
    }

    // ---- The labels on the module and on the table ----------------------------------------------------------------------------------------

    /** The two labels of the gaps. While something has to be read or written on the card, the red of the module is enough. */
    fun labels(on: MainInputs): List<GapLabel> =
        if (step(on) in setOf(MainStep.CONSENT, MainStep.REQUESTS, MainStep.WRITING)) emptyList() else GapMarks.of(on.state).map { it.label }

    /**
     * « Pull », on the box, until it has been pulled. « Start again » brings it back. The first card has one button and nothing else to do; on a table too
     * small for the module the size comes first, and the card has the button for it.
     */
    fun invitesToPull(on: MainInputs): Boolean = step(on) in setOf(MainStep.MODULE, MainStep.THINKING) &&
        !on.state.boxWasPulled && on.state.isWhole && !tooBig(on.state) && shortGaps(on.state).isNotEmpty()

    /** All the words in front of the person, without the engineer's tools: the sign, the labels, the card. */
    fun words(on: MainInputs): List<String> {
        val card = card(on)
        val sign = sign(on)
        val edge = EdgeMarks.of(on.state)
        return listOfNotNull(sign.primary.takeIf { sign.visible }, sign.secondary) +
            labels(on).flatMap { listOf(it.number) + it.lines } +
            listOfNotNull(PULL.takeIf { invitesToPull(on) }, edge?.distance, edge?.let { TableFitPlanner.PAST_THE_USABLE_EDGE }, edge?.let { SLIDE }) +
            listOfNotNull(card.title, card.note, "Back".takeIf { card.back }, TOOLS.takeIf { card.tools }) +
            card.lines.map { it.text } + card.checks.map { it.text } + card.buttons.map { it.text } + listOfNotNull(on.path.draft.takeIf { card.writes })
    }

    // ---- The card -------------------------------------------------------------------------------------------------------------------------

    fun card(on: MainInputs): MainCard = when (val step = step(on)) {
        MainStep.PLACE -> MainCard(step, title = "", lines = listOf(AiCardLine(PRIVACY)), buttons = listOf(main(PLACE, MainPress.Place)))
        MainStep.SEARCHING -> MainCard(step, "Looking for your table…", lines = lines("Keep looking at it."))
        MainStep.ROOM_REFUSED -> MainCard(
            step, "The app cannot find your table.", lines = lines("Press again, then Allow. Only the shape of your room is read. No picture leaves your headset."),
            buttons = listOf(main(PLACE, MainPress.Place), light(WITHOUT_TABLE, MainPress.StayWithoutTable))
        )
        MainStep.COME_CLOSER -> MainCard(step, "Come closer to your table.", lines = listOfNotNull(wayToTheTable(on.state)?.let { AiCardLine(it) }), buttons = listOf(light(WITHOUT_TABLE, MainPress.StayWithoutTable)))
        MainStep.NO_TABLE -> MainCard(
            step, "No table found here.", lines = lines("Look at a clear table, then try again."),
            buttons = listOf(main("Try again", MainPress.SearchAgain), light(WITHOUT_TABLE, MainPress.StayWithoutTable))
        )
        MainStep.TABLE_LOST -> MainCard(
            step, "The headset no longer sees your table.",
            buttons = listOf(main(PLACE, MainPress.SearchAgain), light(WITHOUT_TABLE, MainPress.StayWithoutTable))
        )
        MainStep.MODULE -> module(on)
        MainStep.CONSENT -> MainCard(
            step, "Turn on the AI?",
            lines = if (on.path.consentDetails) AiCardText.CONSENT_DETAILS.map { AiCardLine(it) } else lines(AiCardText.CONSENT_SUMMARY, AiCardText.CONSENT_KEEPS),
            buttons = listOf(main(AiCardText.TURN_ON, MainPress.TurnOn), light("Not now", MainPress.NotNow), quiet(if (on.path.consentDetails) "Less" else "Details", MainPress.ConsentDetails))
        )
        MainStep.REQUESTS -> requests(on)
        MainStep.WRITING -> {
            val said = stopReason(on.path.draft)?.let { AiCardLine(it, AiCardTone.RED) } ?: AiCardLine(CAN_BE_CHANGED).takeIf { on.path.given }
            MainCard(
                step, "What must be possible?", lines = listOfNotNull(said),
                buttons = listOf(main(ASK, MainPress.Send).copy(enabled = canSend(on))), back = true, writes = true
            )
        }
        MainStep.THINKING -> MainCard(
            step, thinking(0L), lines = listOfNotNull(on.path.draft.takeIf { it.isNotBlank() }?.let { AiCardLine("“$it”") }, AiCardLine("You can keep moving the module.")),
            buttons = listOf(light(AiCardText.CANCEL, MainPress.Cancel))
        )
        MainStep.ANSWER -> answer(on, on.state.pendingProposal!!)
        MainStep.SAVED -> MainCard(
            step, "Report saved on this headset.", lines = lines("It says what was measured, on which table, and who proposed what."),
            buttons = listOf(main("OK", MainPress.SavedSeen)), tools = true
        )
    }

    /** About how high the card is. */
    fun cardHeightDp(card: MainCard, consentDetails: Boolean = false): Float = with(MainCardSizes) {
        val head = listOfNotNull(if (card.title.isEmpty()) null else TITLE_LINE * rows(card.title, TITLE, aside = if (card.note != null || card.back) 90f else 0f))
        val text = if (consentDetails && card.step == MainStep.CONSENT) listOf(details(card.lines)) else card.lines.map { TEXT_LINE * rows(it.text, TEXT) }
        val checks = card.checks.map { CHECK }
        val buttons = card.buttons.groupBy { it.kind }.flatMap { (kind, same) ->
            when (kind) {
                MainButtonKind.SENTENCE -> same.map { TEXT_LINE * rows(it.text, TEXT, aside = 2f * PADDING) + 2f * SENTENCE_PADDING }
                MainButtonKind.MAIN -> same.map { MAIN_BUTTON }
                // `Apply` and `Close` stand side by side.
                MainButtonKind.LIGHT -> if (card.step == MainStep.ANSWER && card.buttons.any { it.kind == MainButtonKind.MAIN }) emptyList() else same.map { LIGHT_BUTTON }
                MainButtonKind.QUIET -> same.map { QUIET_BUTTON }
            }
        }
        val blocks = head + text + checks + buttons + listOfNotNull(FIELD.takeIf { card.writes }, TOOLS.takeIf { card.tools })
        2f * PADDING + blocks.sum() + GAP * (blocks.size - 1)
    }

    fun thinking(seconds: Long): String = "The AI is thinking… ${seconds.coerceAtLeast(0L)} s"

    private fun module(on: MainInputs): MainCard {
        val state = on.state
        val ask = if (on.liveAvailable) listOf(main(ASK, MainPress.AskTheAi), light(REPLAY, MainPress.Replay)) else listOf(main(REPLAY, MainPress.Replay))
        val seat = listOfNotNull(light(PLACE, MainPress.Place).takeUnless { on.onTable })
        val again = light(START_AGAIN, MainPress.StartAgain)
        fun card(title: String, buttons: List<MainButton>, text: List<AiCardLine> = emptyList()) = MainCard(MainStep.MODULE, title, lines = text, buttons = buttons, tools = true)
        if (state.designVariant != DesignVariant.REV_A_BASELINE) {
            return card("This is the corrected design.", listOf(main("Back to the first design", MainPress.FirstDesign)) + seat)
        }
        if (!state.isWhole) {
            val shown = state.renderedVisiblePartIds.size
            val title = if (shown < PartId.entries.size) "Only $shown of ${PartId.entries.size} parts are shown." else if (state.sectionCutEnabled) "The module is cut open." else "The parts stand apart."
            return card(title, listOf(main("Show the whole module", MainPress.ShowWhole), light(ASK, MainPress.AskTheAi).takeIf { on.liveAvailable } ?: light(REPLAY, MainPress.Replay), again))
        }
        val short = shortGaps(state)
        if (tooBig(state)) {
            return card("The module is too big for this table.", listOfNotNull(whatFits(state)?.let { main(it.first, MainPress.ShowWhatFits) }) + ask.map { it.copy(kind = MainButtonKind.LIGHT) })
        }
        val moved = ActiveLayoutPolicy.describe(state).moved
        val or = if (on.liveAvailable) "or ask the AI." else "or replay an answer."
        return when {
            short.isEmpty() -> card(
                if (byTheAi(state)) "Done. The box has moved." else "Both gaps are wide enough.",
                listOf(main("Save a report", MainPress.Save)) + seat + listOf(ask.first().copy(kind = MainButtonKind.LIGHT), again)
            )
            short.size == 2 -> card("Pull the black box out,\n$or", ask + seat + listOfNotNull(again.takeIf { moved }))
            GeometryBaseCatalog.RULE_OPT_AVN_ID in short -> card("Now pull it down, $or", ask + seat + again)
            else -> card("Now pull it out, $or", ask + seat + again)
        }
    }

    private fun requests(on: MainInputs): MainCard {
        val live = asksLive(on)
        val failure = on.session.failure.takeIf { on.path.page == MainPage.LIVE }
        val text = listOfNotNull(failure?.let { AiCardLine(failureText(it), AiCardTone.RED) }, AiCardLine(STILL_WORKS).takeIf { failure != null && !live })
        val ready = ReadyRequest.entries.map { MainButton(it.sentence, MainPress.Choose(it), MainButtonKind.SENTENCE) }
        return if (live) {
            MainCard(MainStep.REQUESTS, ASK, lines = text, buttons = ready + light("Write your own", MainPress.Write) + quiet(AiCardText.TURN_OFF_GEMINI, MainPress.TurnOff), back = true)
        } else {
            val more = if (failure != null) quiet("Try live again", MainPress.TryLive) else light("Ask for too much: 110 mm", MainPress.ChooseTooMuch)
            MainCard(MainStep.REQUESTS, "Recorded answers", lines = text, buttons = ready + more, back = true)
        }
    }

    /** One press on a sentence sends it. After a failure that lasts, it replays the recorded answer, and the card says so. */
    fun asksLive(on: MainInputs): Boolean = on.path.page == MainPage.LIVE && on.session.geminiIsOn && on.liveAvailable &&
        (on.path.liveAgain || on.session.failure == null || on.session.failure in listOf(AiFailure.Cancelled, AiFailure.InvalidProposal))

    private fun failureText(failure: AiFailure): String = when (failure) {
        AiFailure.NoNetwork -> "No network. $NOTHING_CHANGED"
        AiFailure.ServiceUnreachable -> "Our server does not answer. $NOTHING_CHANGED"
        AiFailure.ServiceUnreachableDate -> "Our server cannot be checked. Is the date of this headset right?"
        AiFailure.QuotaDay -> "All live answers of today are used."
        AiFailure.QuotaTotal -> "All live answers of this demo are used."
        AiFailure.TimedOutServer, AiFailure.TimedOutClient -> "No answer in time. $NOTHING_CHANGED"
        AiFailure.InvalidProposal -> "The answer could not be read. $NOTHING_CHANGED"
        AiFailure.Cancelled -> "Cancelled. $NOTHING_CHANGED"
        is AiFailure.RateLimited -> "Too many requests. Try again in ${(failure.seconds.coerceAtLeast(1) + 59) / 60} min."
        AiFailure.BadJudgeCode -> "The judge code was not recognised."
    }

    private fun stopReason(draft: String): String? {
        val cleaned = AiRequestSerializer.cleanSentence(draft)
        return when {
            cleaned.isEmpty() -> null
            cleaned.codePointCount(0, cleaned.length) > AiRequestSerializer.MAX_SENTENCE_CODE_POINTS -> "Too long: ${AiRequestSerializer.MAX_SENTENCE_CODE_POINTS} characters at most."
            SentenceLengths.parse(cleaned) is LengthParse.Stopped -> "Write each length as one number, like “at least 45 mm”."
            else -> null
        }
    }

    /** The sentence as it would leave, with the table under the module. Null when it cannot be sent. The AI may always change the design. */
    fun request(on: MainInputs, sentence: String): String? {
        val cleaned = AiRequestSerializer.cleanSentence(sentence)
        if (cleaned.isEmpty() || stopReason(cleaned) != null || on.state.designVariant != DesignVariant.REV_A_BASELINE) return null
        val table = on.state.detectedSurface.takeIf { on.onTable }
        return AiRequestSerializer.serialize(cleaned, DesignLevel.ALLOW_REDESIGN, table?.widthMeters, table?.depthMeters)
    }

    private fun canSend(on: MainInputs): Boolean = on.liveAvailable && request(on, on.path.draft) != null

    // ---- The answer of the AI -------------------------------------------------------------------------------------------------------------

    private fun answer(on: MainInputs, proposal: DiagnosisProposal): MainCard {
        val ai = proposal.ai!!
        val assumed = AssumedLengths.line(proposal.userPrompt, ai)
        val corrected = AssumedLengths.corrected(proposal.userPrompt, ai).takeIf { on.liveAvailable }
        val refusedHere = AiRefusal.NOT_HERE in ai.refusals
        val passes = ai.verdict != AiVerdict.REJECTED
        val text = listOfNotNull(assumed?.let { AiCardLine(it) }) + if (passes || refusedHere) {
            listOf(AiCardLine(if (ai.verdict == AiVerdict.PARTIAL && ai.moves.all { it.isZero }) "This is already so: nothing has to move." else moves(ai.moves))) + listOfNotNull(beforeApply(ai, on.state).takeIf { passes })
        } else {
            refusal(proposal, ai, on.state, assumed != null).map { AiCardLine(it, AiCardTone.RED) }
        }
        val again = when {
            refusedHere -> null              // one thing to do: slide the module. The length can be changed right after.
            corrected != null -> quiet(TOO_TIGHT, MainPress.Correct(corrected))
            !passes && on.liveAvailable && on.state.designVariant == DesignVariant.REV_A_BASELINE -> quiet("Change the sentence", MainPress.Correct(proposal.userPrompt))
            else -> null
        }
        return MainCard(
            step = MainStep.ANSWER,
            title = "The AI’s answer",
            note = if (ai.source == AiSource.RECORDED) "recorded ${AiCardText.capturedDate(ai.capturedAtUtc)}" else "live",
            lines = text,
            checks = if (refusedHere) gapChecks(proposal) + SceneGapLine("This place", ok = false) else emptyList(),
            buttons = listOfNotNull(
                main(AiCardText.APPLY, MainPress.Apply).copy(enabled = passes).takeIf { passes || refusedHere },
                light(AiCardText.CLOSE, MainPress.Close),
                again
            ),
            tools = true
        )
    }

    private fun gapChecks(proposal: DiagnosisProposal): List<SceneGapLine> = listOf(GeometryBaseCatalog.RULE_AVN_CORE_ID to GapNames.CABLE, GeometryBaseCatalog.RULE_OPT_AVN_ID to GapNames.LIDAR)
        .map { (rule, name) -> SceneGapLine(GapNames.title(name), proposal.findings.first { it.ruleId == rule }.status == ConstraintStatus.PASS) }

    /** The green numbers are those of the answer: until `Apply`, the parts stand where they were, or where the person has pulled the box. */
    private fun beforeApply(ai: AiProvenance, state: SpatialSpecState): AiCardLine? {
        val pulled = state.manualAvionicsOffsetXMeters != 0f || state.manualAvionicsOffsetYMeters != 0f
        return if (pulled) AiCardLine("Apply replaces your own move.", AiCardTone.AMBER) else AiCardLine(NOT_MOVED_YET).takeIf { ai.moves.any { !it.isZero } }
    }

    /** « Black box: 80.5 mm out, 20 mm down. » The green frame shows where it goes, and is not what moves: the colour names the part. */
    private fun moves(moves: List<AiMove>): String = moves.filterNot { it.isZero }.joinToString(" ") { move ->
        val name = partTitle(move.partId)
        val ways = listOfNotNull(
            way(move.dxMm, "in", "out").takeIf { move.partId == PartId.AVIONICS_BAY } ?: way(move.dxMm, "to the right", "to the left"),
            way(move.dyMm, "up", "down"), way(move.dzMm, "forward", "back")
        )
        "$name: ${ways.joinToString(", ")}."
    }.ifEmpty { "Nothing has to move." }

    private fun way(mm: Double, more: String, less: String): String? =
        if (abs(mm) <= 1e-6) null else "${AssumedLengths.millimetres(abs(mm))} mm ${if (mm > 0) more else less}"

    private fun partTitle(part: PartId): String = when (part) {
        PartId.LIDAR_DOME -> "LiDAR"
        PartId.AVIONICS_BAY -> "Black box"
        else -> AssumedLengths.name(part).removePrefix("the ").replaceFirstChar { it.uppercase() }
    }

    private fun refusal(proposal: DiagnosisProposal, ai: AiProvenance, state: SpatialSpecState, assumed: Boolean): List<String> = when {
        state.designVariant != DesignVariant.REV_A_BASELINE -> listOf("This answer starts from the first design.")
        AiRefusal.OUT_OF_RANGE in ai.refusals -> listOf("The AI moved a part further than this design allows.")
        AiRefusal.MODEL_DECLINED in ai.refusals -> listOf("The AI proposed no change. Ask for some room between two parts.")
        AiRefusal.TARGET_NOT_MET in ai.refusals -> notEnough(proposal, ai, assumed)
        AiRefusal.DEGRADED_RULE in ai.refusals -> listOf(madeWorse(proposal))
        AiRefusal.UNCOVERED_REQUIREMENT in ai.refusals -> {
            val request = ChangeRequest(ai.moves, ai.rules, AiView.NONE, emptyList(), ai.feasibleClaim, "")
            val missing = SentenceLengths.uncovered(proposal.userPrompt, request).firstOrNull()?.let { "“${it.text}”" } ?: "A length"
            listOf("$missing is in your sentence, but not in the answer. Ask again.")
        }
        else -> listOf("The answer does not fit on this table.")
    }

    /** The gap that was wanted, the most that the design allows, and where that number comes from. */
    private fun notEnough(proposal: DiagnosisProposal, ai: AiProvenance, assumed: Boolean): List<String> {
        val index = ai.rules.indices.firstOrNull { i -> proposal.findings.firstOrNull { it.ruleId == "G${i + 1}" }?.status != ConstraintStatus.PASS }
            ?: return listOf("The gaps would still be too small.")
        val rule = ai.rules[index]
        val (most, corner) = ProposalVerifier.largest(rule, DesignLevel.ALLOW_REDESIGN)
        val wanted = if (assumed) null else "You asked for ${AssumedLengths.millimetres(rule.minGapMm)} mm."
        val gives = proposal.findings.firstOrNull { it.ruleId == "G${index + 1}" }?.measuredGapMm ?: 0f
        return listOfNotNull(wanted) + when {
            most <= 0f -> "This design cannot leave any gap there."
            most >= rule.minGapMm - 0.05 -> "These moves give ${tenths(gives)} mm. The design allows ${tenths(most)}: ask again."
            else -> "${tenths(most)} mm is the most this design allows: ${corner.filterNot { it.isZero }.sortedBy { it.partId }.joinToString(", ", transform = ::limit)}."
        }
    }

    /** « box 70 mm lower » */
    private fun limit(move: AiMove): String {
        val name = AssumedLengths.name(move.partId).removePrefix("the ")
        val out = move.partId == PartId.AVIONICS_BAY
        return "$name " + listOfNotNull(
            way(move.dxMm, if (out) "further in" else "to the right", if (out) "further out" else "to the left"), way(move.dyMm, "higher", "lower"), way(move.dzMm, "forward", "back")
        ).joinToString(", ")
    }

    private fun madeWorse(proposal: DiagnosisProposal): String {
        val first = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        val worse = proposal.findings.filter { !it.ruleId.startsWith("G") && it.status != ConstraintStatus.PASS }
            .firstOrNull { it.measuredGapMm < GeometryDiagnosisEngine.measureRule(first, first.rules.first { rule -> rule.id == it.ruleId }).measuredGapMm - 0.001f }
            ?: return "This makes another gap smaller."
        val name = if (worse.ruleId == GeometryBaseCatalog.RULE_AVN_CORE_ID) GapNames.CABLE else GapNames.LIDAR
        return "This makes the $name smaller: ${tenths(worse.measuredGapMm)} mm."
    }

    // ---- What the module and the table are like -------------------------------------------------------------------------------------------

    /** The rules of the gaps that are too small now. */
    private fun shortGaps(state: SpatialSpecState): List<String> =
        state.liveClearances.let { listOf(it.avnCore, it.optAvn) }.filter { it.status != ConstraintStatus.PASS }.map { it.ruleId }

    /** The module goes past the usable edge of its table. In the air there is no edge. */
    private fun tooBig(state: SpatialSpecState): Boolean = state.tableFit?.fits == false

    private fun tooSmall(gaps: Int): String = if (gaps == 1) "1 gap is too small" else "$gaps gaps are too small"

    private fun byTheAi(state: SpatialSpecState): Boolean = state.manualAvionicsOffsetXMeters == 0f && state.manualAvionicsOffsetYMeters == 0f &&
        state.activeGeometryCaseId != null && state.intentLog.any { it.decision == "APPLIED" && it.caseId == state.activeGeometryCaseId && it.ai != null }

    private fun overrun(state: SpatialSpecState): String {
        val fit = state.tableFit ?: return ""
        return TableFitPlanner.pastTheUsableEdge(maxOf(fit.overflowXMeters, fit.overflowZMeters, fit.contourOverflowMeters), exactTenths = true)
    }

    /** « It is ahead, to the left: 12.1 m to go. » The module can hide the arrow on the floor. Without a head position there is no arrow and no way to tell. */
    private fun wayToTheTable(state: SpatialSpecState): String? {
        val step = state.surfaceGuidanceStepCloserMeters ?: return null
        val side = when (state.surfaceGuidanceDirectionLabel) {
            "ahead" -> "straight ahead"
            "ahead-left" -> "ahead, to the left"
            "ahead-right" -> "ahead, to the right"
            "left" -> "on your left"
            "right" -> "on your right"
            "behind-left" -> "behind you, to the left"
            "behind-right" -> "behind you, to the right"
            else -> return null
        }
        return String.format(Locale.US, "It is %s: %.1f m to go.", side, floor((step + 0.05f) * 10f) / 10f)
    }

    /** The first module again, where it arrived: in front of the person. Somebody who has walked away from the table finds it in the middle. */
    fun fromTheStart(state: SpatialSpecState): List<SpatialAction> {
        val reset = SpatialSpecReducer.reduce(state, SpatialAction.ResetWorkspace)
        val there = SpatialSpecReducer.reduce(reset, SpatialAction.SnapToSurface())
        val sameTable = state.isSurfaceLocked && state.detectedSurface.isDetected && there.detectedSurface.surfaceId == state.detectedSurface.surfaceId
        return listOfNotNull(SpatialAction.ResetWorkspace, SpatialAction.SnapToSurface().takeIf { sameTable })
    }

    /** Back to the closed module, with all its parts. */
    fun wholeAgain(state: SpatialSpecState): List<SpatialAction> = listOfNotNull(
        SpatialAction.SetExplodeFactor(0f).takeIf { state.explodeFactor > 0f },
        SpatialAction.SetSectionCut(false).takeIf { state.sectionCutEnabled },
        SpatialAction.SetIsolation(emptyList()).takeIf { state.isolatedPartIds.isNotEmpty() }
    )

    /** On a table too small for the module: what the planner finds that fits, its button, and the steps that show it. */
    fun whatFits(state: SpatialSpecState): Pair<String, List<SpatialAction>>? {
        val middle = state.copy(surfaceOffsetXMeters = 0f, surfaceOffsetZMeters = 0f, surfaceSnappedToCenter = true, surfaceAutoPlaced = false)
        val plan: RoomPlanSummary = RoomDiagnosisPlanner.plan(EffectiveGeometry.caseForState(state), middle, requestedExplodeFraction = 0f, requestedScale = state.assemblyScale)
        if (!plan.available || plan.refused) return null
        val scale = SpatialAction.SetAssemblyScale(plan.plannedScale).takeIf { abs(plan.plannedScale - state.assemblyScale) > 0.001f }
        return if (plan.viewMode == RoomPlanViewMode.ISOLATE) {
            val parts = plan.isolatedPartIds
            (if (parts.size == 1) "Show only the part in conflict" else "Show only the ${parts.size} parts in conflict") to listOfNotNull(SpatialAction.SetIsolation(parts), scale)
        } else {
            scale?.let { String.format(Locale.US, "Show it at %.0f%%", plan.plannedScale * 100f) to listOf(it) }
        }
    }

    private fun tenths(mm: Float): String = String.format(Locale.US, "%.1f", floor((mm + 0.001f) * 10f) / 10f)

    private fun lines(vararg text: String) = text.map { AiCardLine(it) }
    private fun main(text: String, press: MainPress) = MainButton(text, press, MainButtonKind.MAIN)
    private fun light(text: String, press: MainPress) = MainButton(text, press)
    private fun quiet(text: String, press: MainPress) = MainButton(text, press, MainButtonKind.QUIET)
}

/** Everything that the stage shows without the engineer's tools: the texts of [MainScreen], the marks, and what stands around the module. */
data class MainStage(val card: MainCard, val sign: SceneVerdict, val gaps: List<GapMark>, val labels: List<GapLabel>, val scene: MainScene) {
    val shown: Set<MainPanel> = setOfNotNull(
        MainPanel.CARD, MainPanel.SIGN.takeIf { scene.signed }, MainPanel.CABLE_LABEL.takeIf { scene.labels }, MainPanel.LIDAR_LABEL.takeIf { scene.labels },
        MainPanel.PULL.takeIf { scene.invites }, MainPanel.EDGE_LABEL.takeIf { scene.edge != null }, MainPanel.SLIDE.takeIf { scene.edge?.way != null }
    )

    /** The point of the module, or of the red piece, that each label speaks of. */
    val points: Map<MainPanel, Vec3> = listOf(MainPanel.CABLE_LABEL, MainPanel.LIDAR_LABEL).zip(labels).associate { (panel, label) -> panel to scene.frame.toRoom(label.point) } +
        listOfNotNull(scene.edge?.let { MainPanel.EDGE_LABEL to it.tip })

    companion object {
        fun of(on: MainInputs): MainStage {
            val state = on.state
            val case = state.pendingProposal?.takeIf { it.ai != null }?.caseSpec ?: EffectiveGeometry.caseForState(state)
            val card = MainScreen.card(on)
            val sign = MainScreen.sign(on)
            val labels = MainScreen.labels(on)
            return MainStage(
                card, sign, GapMarks.of(state), labels,
                MainScene(
                    frame = ModuleFrame.of(state),
                    table = state.detectedSurface.takeIf { on.onTable },
                    box = EffectiveGeometry.boxFor(case, PartId.AVIONICS_BAY, 0f, state.designVariant),
                    parts = PartId.entries.map { EffectiveGeometry.boxFor(state, it) },
                    cardHeightDp = MainScreen.cardHeightDp(card, on.path.consentDetails),
                    signed = sign.visible,
                    labels = labels.isNotEmpty(),
                    invites = MainScreen.invitesToPull(on),
                    edge = EdgeMarks.of(state)
                )
            )
        }
    }
}

/** What a press on the card changes on the card itself. What it does to the module or to the AI is done by the stage. */
fun MainPath.after(press: MainPress): MainPath = when (press) {
    MainPress.Place, MainPress.SearchAgain -> copy(withoutTable = false)
    MainPress.StayWithoutTable -> copy(withoutTable = true)
    MainPress.AskTheAi -> copy(page = MainPage.LIVE, liveAgain = false, consentDetails = false)
    MainPress.Replay -> copy(page = MainPage.RECORDED)
    is MainPress.Choose -> copy(draft = press.request.sentence, liveAgain = false)
    MainPress.Write -> copy(page = MainPage.WRITING, draft = "", given = false)
    is MainPress.Correct -> copy(page = MainPage.WRITING, draft = press.sentence, given = true, liveAgain = false, consentDetails = false)
    MainPress.Send -> copy(page = MainPage.LIVE, liveAgain = false)
    MainPress.TryLive -> copy(liveAgain = true)
    MainPress.Back -> copy(page = if (page == MainPage.WRITING) MainPage.LIVE else MainPage.NONE)
    MainPress.ConsentDetails -> copy(consentDetails = !consentDetails)
    MainPress.NotNow, MainPress.TurnOff, MainPress.Apply, MainPress.Close, MainPress.StartAgain -> copy(page = MainPage.NONE)
    MainPress.ChooseTooMuch, MainPress.TurnOn, MainPress.Cancel, MainPress.ShowWhole, MainPress.ShowWhatFits, MainPress.FirstDesign, MainPress.Save, MainPress.SavedSeen -> this
}
