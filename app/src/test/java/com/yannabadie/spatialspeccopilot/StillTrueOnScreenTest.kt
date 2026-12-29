package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.content.OfflineLayoutPrompts
import com.yannabadie.spatialspeccopilot.content.pinsButton
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiEvent
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.reduceAiSession
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffBrief
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SectionPartState
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What is on screen describes what is on the table. The card « 5 of 5 parts clear » (today « 2 of 2 gaps right ») stayed in front of Rev A and hid the red sign, « VERIFIED »
 * stayed after its proposal had left, and the sign counted a part that the cut had taken away.
 */
class StillTrueOnScreenTest {
    private val offline = OfflineGeometryCopilotClient()
    private val exporter = EngineeringSignOffExporter { "2026-12-26T03:00:00Z" }

    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private fun SpatialSpecState.typed(words: String, scenario: CopilotScenarioId? = null): SpatialAction {
        val answer = offline.evaluate(SpatialCopilotRequest.fromState(this, words, scenario))
        return answer.toProposalAction() ?: answer.toExecutableAction()
    }
    private fun SpatialSpecState.approve(words: String) = then(typed(words)).then(SpatialAction.ConfirmCopilotProposal)
    private fun SpatialSpecState.gemini(id: String = "REC-1"): SpatialSpecState {
        val plan = AiTestFixtures.case(id, source = AiSource.RECORDED)
        return then(AiProposalBuilder.build(this, plan.exchange, plan.request, AiTestFixtures.verified(plan)))
    }

    /** Every way something comes on the table, or stays in the air. */
    private val starts: Map<String, SpatialSpecState> = run {
        val living = G4Fixtures.livingSeated()
        mapOf(
            "Rev A" to living,
            "Rev B" to living.then(SpatialAction.ToggleDesignVariant),
            "Rev A, bay moved by hand" to living.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0f)),
            "Rev A, bay brought to its limit" to living.then(SpatialAction.ManuallyMoveAvionics(-0.0105f, 0f)),
            "Gemini's plan" to living.gemini().then(SpatialAction.ConfirmCopilotProposal),
            "Gemini's plan, then by hand" to living.gemini().then(SpatialAction.ConfirmCopilotProposal).then(SpatialAction.ManuallyMoveAvionics(0.006f, 0f)),
            "BETA" to living.approve("diagnose case BETA"),
            "Rev B, exploded" to living.then(SpatialAction.ToggleDesignVariant).then(SpatialAction.SetExplodeFactor(0.3f)),
            "two parts on the small table" to G4Fixtures.bedroomSeated().approve(OfflineLayoutPrompts.THIS_LAYOUT),
            "ALPHA on the small table" to G4Fixtures.bedroomSeated().approve("diagnose case ALPHA"),
            "Gemini's plan on the small table" to G4Fixtures.bedroomSeated().gemini().then(SpatialAction.ConfirmCopilotProposal),
            "Rev A in the air" to SpatialSpecState(),
            "Rev B in the air" to SpatialSpecState().then(SpatialAction.ToggleDesignVariant)
        )
    }

    /** Everything a hand, a button, a sentence, the headset or the test command can send. */
    private fun everyAction(state: SpatialSpecState): List<SpatialAction> = G4Fixtures.representativeActions(state).map { it.action } +
        CopilotScenarioId.entries.map { state.typed("", it) } +
        listOf("Explode assembly to 80% and inspect berthing collar", "show the section", "diagnose case ALPHA", OfflineLayoutPrompts.THIS_LAYOUT).map { state.typed(it) } +
        listOf(
            SpatialAction.ManuallyMoveAvionics(-0.020f, 0f),
            SpatialAction.ManuallyMoveAvionics(0f, -0.015f),
            // Less than the card's tenth of a millimetre: only the name, or only the number of parts, changes.
            SpatialAction.ManuallyMoveAvionics(0.00003f, 0f),
            // The search finds another table: in the air, the card says nothing of it.
            SpatialAction.SyncDetectedSurface(AiTestFixtures.table(id = "FOUND-TABLE")),
            SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD)),
            SpatialAction.SnapToSurface(AiTestFixtures.table(id = "ANOTHER-TABLE", cx = 0.4f, cz = -0.9f))
        )

    /** What the card writes about the table, and the table itself. */
    private fun written(brief: EngineeringSignOffBrief): List<String> = with(brief) {
        listOf(partsOnScreen, activeLayoutLabel, activeMarginSummary, "${spatialState.explodePercent}%", spatialState.surfaceMode.shortLabel) +
            if (spatialState.surfaceLocked) listOf(spatialState.surfaceId) else emptyList()
    }

    @Test
    fun theSignOffCardStaysExactlyAsLongAsItIsTrue() {
        var stays = 0
        val closedBy = mutableSetOf<String>()
        for ((name, start) in starts) {
            val brief = exporter.generateBrief(start)
            val exported = start.then(SpatialAction.CompleteSignOffExport(brief))
            assertTrue("$name: the card opens", exported.showSignOffCard)
            for (action in everyAction(exported)) {
                if (action is SpatialAction.CompleteSignOffExport || action == SpatialAction.RequestSignOffExport) continue
                val after = exported.then(action)
                val what = "$name, then ${action.toDslString()}"
                val now = written(exporter.generateBrief(after))
                if (after.showSignOffCard) {
                    assertEquals("$what: the open card", written(brief), now)
                    stays++
                } else {
                    // A proposal, the welcome card, a reset and `Dismiss` take its place; nothing else closes a card that is still true.
                    if (!takesItsPlace(action)) assertNotEquals("$what: the closed card", written(brief), now)
                    if (after.isSurfaceLocked && after.isNativeSurfaceDetected) {
                        assertTrue("$what: the sign is back", SceneVerdictPolicy.evaluate(after).visible)
                    }
                    closedBy += action::class.simpleName!!
                }
                assertSame("$what: the exported brief stays", brief, after.lastSignOffBrief)
            }
        }
        assertTrue("$stays actions leave it open", stays > 300)
        assertTrue(
            "closed by $closedBy",
            closedBy.containsAll(listOf("ToggleDesignVariant", "SetDesignVariant", "ManuallyMoveAvionics", "SetExplodeFactor", "SnapToSurface", "SurfaceLost", "FloatInStage"))
        )
    }

    /** On the small table, « Full 5-module volumetric assembly restored. » came with two parts on it, once the cut was taken away. */
    @Test
    fun theSummaryCountsNoPartThatIsAway() {
        val everyPart = Regex("""\b(all (?:four|five|\d)|five modules|5-module|full assembly)\b""", RegexOption.IGNORE_CASE)
        val wrong = sortedSetOf<String>()
        var alone = 0
        for ((_, start) in starts) {
            for (first in everyAction(start)) {
                val once = start.then(first)
                val cut = SpatialAction.SetSectionCut(true, SectionAxis.X_LATERAL, 0.5f)
                val open = once.then(SpatialAction.ToggleExplodedView)
                for (after in listOf(once, once.then(cut), once.then(cut).then(cut.copy(enabled = false)), open, open.then(SpatialAction.ToggleExplodedView))) {
                    val summary = "${after.copilotHeadline} | ${after.copilotAdvisory}"
                    if (after.isolatedPartIds.isEmpty()) {
                        if ("showing the" in summary) wrong += "whole: $summary"
                    } else {
                        alone++
                        if (everyPart.containsMatchIn(summary)) wrong += "${after.isolatedPartIds.size} parts: $summary"
                    }
                }
            }
        }
        assertEquals("$alone states with parts away\n${wrong.joinToString("\n")}", emptySet<String>(), wrong)
        assertTrue("$alone", alone > 100)
    }

    /** « All 5 keep-out envelopes » stood under two parts, and « 2 Callouts … M4-OPT-402 » when the LiDAR turret and its pin were away. */
    @Test
    fun envelopesAndPinsAreCountedOnThePartsShown() {
        val counts = mutableSetOf<Int>()
        for ((name, start) in starts) {
            val slices = SectionAxis.entries.flatMap { axis -> listOf(0f, 0.35f, 0.6f).map { SpatialAction.SetSectionCut(true, axis, it) } }
            for (state in listOf(start, start.then(SpatialAction.SetIsolation(listOf(PartId.THERMAL_RADIATOR)))) + slices.map { start.then(it) }) {
                val shown = state.renderedVisiblePartIds.map(state::partSpecFor)
                val amber = shown.filter { it.worstStatus == ConstraintStatus.WARNING }
                val shells = state.then(SpatialAction.SetClearanceZones(true))
                val here = "$name, ${shown.map { it.id }}: ${shells.copilotHeadline} | ${shells.copilotAdvisory}"
                assertEquals(here, "3D Clearance Envelopes ON · ${amber.size} ${if (amber.size == 1) "Advisory" else "Advisories"} / ${shown.size - amber.size} Nominal", shells.copilotHeadline)
                val worst = amber.minByOrNull { it.primaryClearance.marginMm }
                if (worst != null) {
                    assertTrue(here, shells.copilotAdvisory.startsWith("The ${worst.id.plainName} has the smallest margin"))
                } else {
                    assertEquals(here, "Every part shown has the room it needs: its shell is green.", shells.copilotAdvisory)
                }
                val pinned = state.then(SpatialAction.SetMeasurementPins(true))
                val (there, away) = pinned.measurementPins.partition(pinned::shouldShowPin)
                val said = "$name, ${there.map { it.id }}: ${pinned.copilotHeadline} | ${pinned.copilotAdvisory}"
                assertTrue(said, pinned.copilotHeadline.endsWith(if (there.size == 1) " · 1 Callout" else " · ${there.size} Callouts"))
                assertTrue(said, there.all { it.partCode in pinned.copilotAdvisory } && away.none { it.partCode in pinned.copilotAdvisory })
                if (there.isEmpty()) {
                    assertEquals(said, "The parts that carry a pin are not in this view.", pinned.copilotAdvisory)
                    assertEquals(said, "3D pins ON (none in this view)", pinned.recentActions.first())
                }
                counts += there.size
            }
        }
        assertEquals(setOf(0, 1, 2), counts)
    }

    /** Two parts on the small table, one of them cut away: the panel said « 3 masked » and « 3D Pins (2) », and the file listed both pins. */
    @Test
    fun theCutThePinsAndTheFileCountThePartsShown() {
        val counts = mutableSetOf<Int>()
        for ((name, start) in starts) {
            val slices = SectionAxis.entries.flatMap { axis -> listOf(0f, 0.35f, 0.6f).map { SpatialAction.SetSectionCut(true, axis, it) } }
            for (state in listOf(start, start.then(SpatialAction.SetIsolation(listOf(PartId.THERMAL_RADIATOR)))) + slices.map { start.then(it) }) {
                val drawn = state.renderedVisiblePartIds
                val what = "$name, ${state.isolatedPartIds}, ${state.formatSectionSummary()}, drawn $drawn"
                assertEquals(what, state.isolatedPartIds.ifEmpty { PartId.entries }.size - drawn.size, state.maskedPartCount)
                assertEquals(what, drawn.count { state.sectionSliceFor(it).state == SectionPartState.SLICED }, state.slicedPartCount)
                val pins = state.measurementPins.filter { it.partId in drawn }.map { it.id }
                for (view in listOf(state, state.then(SpatialAction.ToggleMeasurementPins))) {
                    assertEquals("$what, pins on: ${view.showMeasurementPins}", "3D Pins (${pins.size})", pinsButton(view))
                    assertEquals(what, pins, exporter.generateBrief(view).spatialState.activePins.map { it.id })
                    assertEquals(what, if (view.showMeasurementPins) pins else emptyList<String>(), view.measurementPins.filter(view::shouldShowPin).map { it.id })
                }
                counts += pins.size
            }
        }
        assertEquals(setOf(0, 1, 2), counts)
    }

    /**
     * Gemini's answer came while a cut hid the whole module: `Apply` was refused, the answer was lost, and the bar said « TABLE FIT REFUSED »
     * of a plan that fits.
     */
    @Test
    fun aCutThatWouldHideThePlanGoesOffWithApplyAndTheCardSaysSo() {
        var off = 0
        for ((name, start) in starts) for (axis in SectionAxis.entries) for (depth in listOf(0f, 0.35f, 0.6f, 1f)) {
            val cut = start.then(SpatialAction.SetSectionCut(true, axis, depth))
            val asked = listOf("diagnose case ALPHA", "diagnose case BETA", OfflineLayoutPrompts.THIS_LAYOUT).map { cut.then(cut.typed(it)) } +
                listOf("REC-1", "REC-2").map { cut.gemini(it) }
            for (open in asked) {
                val proposal = open.pendingProposal!!
                val what = "$name, cut ${axis.name} at $depth, ${proposal.caseId}"
                val said = AiCardText.CUT_TURNED_OFF in AiCardText.beforeApply(proposal, open)
                if (proposal.isInfeasible) {
                    assertFalse("$what: nothing to apply", said)
                    continue
                }
                val after = open.then(SpatialAction.ConfirmCopilotProposal)
                assertEquals("$what: ${after.copilotAdvisory}", "APPLIED", after.intentLog.first().decision)
                assertTrue("$what: parts are shown", after.renderedVisiblePartIds.isNotEmpty())
                val wanted = proposal.actions.filterIsInstance<SpatialAction.SetSectionCut>().lastOrNull()?.enabled ?: true
                val hidesAll = wanted && after.copy(sectionCutEnabled = true).renderedVisiblePartIds.isEmpty()
                assertEquals("$what: the cut", wanted && !hidesAll, after.sectionCutEnabled)
                assertEquals("$what: the card", hidesAll, said)
                if (hidesAll) off++
            }
        }
        assertTrue("$off cuts hid the whole plan", off > 30)
    }

    /** « TABLE FIT REFUSED » speaks of the table. A plan refused for another reason leaves that line as it was. */
    @Test
    fun aPlanRefusedForAnotherReasonSaysNothingOfTheTable() {
        for ((name, start) in mapOf("living room" to G4Fixtures.livingSeated(), "small table" to G4Fixtures.bedroomSeated())) {
            val open = start.gemini()
            for (changed in listOf(open.copy(designVariant = DesignVariant.REV_B_MITIGATED), open.copy(turntableYawDeg = 40f))) {
                val after = changed.then(SpatialAction.ConfirmCopilotProposal)
                assertEquals(name, "REFUSED", after.intentLog.first().decision)
                assertEquals("$name: ${after.copilotAdvisory}", open.tableFitRefusalMessage, after.tableFitRefusalMessage)
            }
            val proposal = open.pendingProposal!!
            val plan = proposal.roomPlan!!
            for (tooWide in listOf(plan.copy(refused = true), plan.copy(plannedScale = 1.65f, plannedExplodeFraction = 1f))) {
                val after = open.copy(pendingProposal = proposal.copy(roomPlan = tooWide)).then(SpatialAction.ConfirmCopilotProposal)
                assertEquals("$name: this one is of the table", after.copilotAdvisory, after.tableFitRefusalMessage)
            }
        }
    }

    /**
     * A refusal belongs to what was asked. On the small table `Rev A` was refused; the recorded answer opened after it said « VERIFIED »
     * over a red outline and « TABLE FIT REFUSED · overrun » on the bar.
     */
    @Test
    fun aRefusalIsOverWhenAProposalOpens() {
        val living = G4Fixtures.livingSeated()
        val small = G4Fixtures.bedroomSeated()
        val refusals = mapOf(
            "Rev A on the small table" to small.approve("diagnose case ALPHA").then(SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE)),
            "a pull past the edge" to living.then(SpatialAction.TranslateOnSurface(0.08f, 0.08f)).let { near ->
                (1..20).fold(near) { state, _ -> state.then(SpatialAction.TranslateOnSurface(0.08f, 0.08f)) }
            },
            "an opening too wide" to G3Fixtures.seated(G3Fixtures.table(0.7f, 0.6f)).then(SpatialAction.SetExplodeFactor(1f))
        )
        fun asked(state: SpatialSpecState) = listOf("diagnose case ALPHA", "diagnose case BETA", OfflineLayoutPrompts.THIS_LAYOUT).map { state.then(state.typed(it)) } +
            listOf("REC-1", "REC-2", "REC-3").map { state.gemini(it) }
        for ((name, refused) in refusals) {
            assertNotNull("$name: refused", refused.tableFitRefusalMessage)
            assertTrue("$name: what is on the table fits", TableFitPlanner.fitsAt(refused))
            for (open in asked(refused)) {
                assertTrue(name, open.pendingProposal != null)
                assertNull("$name, then ${open.pendingProposal!!.caseId}: ${open.tableFitRefusalMessage}", open.tableFitRefusalMessage)
            }
        }
        // What stands on the table and sticks out of it goes on being said: nobody asked for it, and it is still so.
        assertFalse(TableFitPlanner.fitsAt(small))
        for (open in asked(small)) assertEquals(SpatialSpecReducer.SEATED_VIEW_OVERFLOW_MESSAGE, open.tableFitRefusalMessage)
    }

    /** The two columns of « Same sentence offline », for a [sentence] asked with this state on the table. */
    private fun SpatialSpecState.compared(sentence: String, session: AiSession = AiSession(phase = AiPhase.READY)): AiSession {
        val answer = offline.evaluate(SpatialCopilotRequest.fromState(this, sentence))
        return reduceAiSession(session, AiEvent.Compared(AiCardText.comparison(this, answer, pendingProposal, sentence)))
    }

    @Test
    fun aComparisonLeavesWithItsProposalWhateverTakesItAway() {
        var stays = 0
        val gone = mutableSetOf<String>()
        for ((name, start) in starts) {
            val open = start.gemini()
            val proposal = open.pendingProposal!!
            val session = open.compared(proposal.userPrompt)
            assertTrue("$name: Gemini has its column", session.comparison!!.geminiLines.isNotEmpty())
            for (action in everyAction(open)) {
                val after = open.then(action)
                val shown = AiCardText.comparisonOnScreen(session, after, draft = proposal.userPrompt)
                if (after.pendingProposal == proposal) {
                    assertEquals("$name, then ${action.toDslString()}: its proposal is still there", session.comparison, shown)
                    stays++
                } else {
                    assertNull("$name, then ${action.toDslString()}: its proposal has left", shown)
                    gone += action::class.simpleName!!
                }
            }
        }
        assertTrue("$stays actions leave it", stays > 200)
        assertTrue(
            "taken away by $gone",
            gone.containsAll(listOf("ConfirmCopilotProposal", "DismissCopilotProposal", "SetDesignVariant", "ToggleDesignVariant", "ManuallyMoveAvionics", "SnapToSurface", "ResetWorkspace"))
        )
    }

    @Test
    fun aComparisonIsShownUnderItsOwnQuestion() {
        val state = SpatialSpecState()
        val session = state.compared("avionics")
        fun shown(state: SpatialSpecState, draft: String) = AiCardText.comparisonOnScreen(session, state, draft)
        assertEquals(session.comparison, shown(state, "avionics"))
        assertEquals("the same sentence once cleaned", session.comparison, shown(state, "  avionics "))
        assertNull("another sentence is typed", shown(state, "core"))
        assertNull("another plan is on the table", shown(state.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0f)), "avionics"))
        assertNull("a proposal has its own question", shown(state.gemini(), "avionics"))
    }

    /** Off the table, « Exploded view 0% » stayed from the small one. What is shown is what the same press would show now. */
    @Test
    fun aComparisonStaysOnlyWhileTheSamePressWouldGiveIt() {
        var stays = 0
        val gone = mutableSetOf<String>()
        for ((name, start) in starts) for (sentence in listOf("diagnose case ALPHA", OfflineLayoutPrompts.THIS_LAYOUT, "Where is the tightest gap?", "Verify Rev B")) {
            val session = start.compared(sentence)
            for (action in everyAction(start)) {
                val after = start.then(action)
                val shown = AiCardText.comparisonOnScreen(session, after, sentence)
                val what = "$name, « $sentence », then ${action.toDslString()}"
                if (shown == null) {
                    gone += action::class.simpleName!!
                } else {
                    assertEquals(what, after.compared(sentence).comparison!!.offlineLines, shown.offlineLines)
                    stays++
                }
            }
        }
        assertTrue("$stays stay", stays > 200)
        assertTrue("$gone", gone.containsAll(listOf("FloatInStage", "SnapToSurface", "ManuallyMoveAvionics", "ToggleDesignVariant", "SetAssemblyScale")))
    }

    /** « Verify Rev B » moved two parts and said « Geometry changed: no ». */
    @Test
    fun theOfflineColumnSaysWhetherThePartsMove() {
        fun places(state: SpatialSpecState) = PartId.entries.map { EffectiveGeometry.boxFor(state.copy(explodeFactor = 0f), it).centerMeters }
        fun move(before: SpatialSpecState, after: SpatialSpecState) = places(before).zip(places(after)).any { (a, b) -> maxOf(abs(a.x - b.x), abs(a.y - b.y), abs(a.z - b.z)) > 1e-4f }
        val said = mutableSetOf<Pair<String, Boolean>>()
        var refused = 0
        for ((name, start) in starts) for (sentence in listOf(
            "Verify Rev B", "Slice along Y axis at 60% on Rev B", "Isolate the critical gaps of Rev A", "Reset the stage", "Reset the view", "Thermal cut",
            "Run the full clearance audit", "Explode the avionics bay", "Rotate 45", "Tell me a joke", "diagnose case ALPHA", "diagnose case BETA", "diagnose case INFEASIBLE",
            OfflineLayoutPrompts.THIS_LAYOUT, AiTestFixtures.case("REC-1").exchange.sentence
        )) {
            val answer = offline.evaluate(SpatialCopilotRequest.fromState(start, sentence))
            val lines = AiCardText.comparisonOfflineLines(start, answer)
            val done = if (answer.computedProposal == null) start.then(answer.toExecutableAction()) else start.then(answer.toProposalAction()!!).then(SpatialAction.ConfirmCopilotProposal)
            val moves = move(start, done)
            assertEquals("$name, « $sentence »: $lines", "Geometry changed: ${if (moves) "yes" else "no"}", lines.last())
            assertTrue("$name, « $sentence » in plain words: $lines", lines.none { line -> "_" in line || "(" in line })
            // A small table refuses the whole answer: « Simulates Rev B geometry » is not what would happen there.
            if (done.copilotHeadline.startsWith("Refused")) {
                assertEquals("$name, « $sentence »", listOf("Refused: cannot fit on this table", "Geometry changed: no"), lines)
                refused++
            } else {
                assertEquals("$name, « $sentence », every step is said: $lines", answer.actions.size + 1, lines.size)
            }
            // « Exploded view 75% » is what was asked: the table lets it open to 55%.
            lines.singleOrNull { it.startsWith("Exploded view") }?.let {
                assertEquals("$name, « $sentence »", "Exploded view ${(done.explodeFactor * 100f).roundToInt()}%", it)
            }
            said += sentence to moves
        }
        assertTrue("$refused refused", refused > 0)
        for (either in listOf("Verify Rev B", "Reset the stage")) assertTrue(either, either to true in said && either to false in said)
        for (view in listOf("Reset the view", "Thermal cut", "Run the full clearance audit", "Rotate 45")) assertFalse(view, view to true in said)
    }

    /** The choice to compare outlives the comparison: the next answer is compared too. */
    @Test
    fun theChoiceToCompareStaysUntilAProposalIsClosed() {
        val exchange = AiTestFixtures.case("REC-1").exchange
        val wanted = SpatialSpecState().compared("avionics")
        assertTrue(wanted.wantsComparison)
        val waiting = reduceAiSession(wanted, AiEvent.AskPressed("{}", 1L))
        val next = mapOf(
            "asked" to waiting,
            "cancelled" to reduceAiSession(waiting, AiEvent.Interrupted),
            "failed" to reduceAiSession(waiting, AiEvent.Failed(waiting.attempt, AiFailure.NoNetwork)),
            "answered" to reduceAiSession(waiting, AiEvent.Answered(waiting.attempt, exchange)),
            "recorded" to reduceAiSession(wanted, AiEvent.RecordedChosen(exchange))
        )
        for ((moment, session) in next) {
            assertNull("$moment: the old lines are gone", session.comparison)
            assertTrue("$moment: the choice stays", session.wantsComparison)
        }
        for (end in listOf(AiEvent.ProposalClosed, AiEvent.TurnedOff)) {
            val closed = reduceAiSession(next.getValue("answered"), end)
            assertFalse("$end", closed.wantsComparison)
            assertNull("$end", closed.comparison)
            assertNull("$end", closed.exchange)
        }
        val screens = listOf("AiCopilotCard.kt", "HomeStage.kt").joinToString("\n") { file ->
            listOf("src/main/java", "app/src/main/java").map { File("$it/com/yannabadie/spatialspeccopilot/content/$file") }.first { it.isFile }.readText()
        }
        assertFalse("the cards and the stage ask for the comparison that is still true", "ession.comparison" in screens)
    }

    private fun takesItsPlace(action: SpatialAction): Boolean = action is SpatialAction.ProposeCopilotPlan || action == SpatialAction.ShowOnboarding ||
        action == SpatialAction.ResetWorkspace || action == SpatialAction.DismissSignOffCard ||
        action is SpatialAction.ExecuteCopilotPlan && SpatialAction.ResetWorkspace in action.steps

    @Test
    fun theSentenceOfAnIsolationCountsThePartsTheCutLeaves() {
        val pair = listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD)
        val cut = G4Fixtures.bedroomSeated().then(SpatialAction.SetSectionCut(true, SectionAxis.X_LATERAL, 0.5f)).then(SpatialAction.SetIsolation(pair))
        assertEquals(listOf(PartId.AVIONICS_BAY), cut.renderedVisiblePartIds)
        // The bay is left, and the worst gap of Rev A is above it.
        assertTrue(cut.copilotAdvisory, cut.copilotAdvisory.startsWith("Showing only the part in worst conflict,"))
        val nothing = G4Fixtures.bedroomSeated().then(SpatialAction.SetSectionCut(true, SectionAxis.Z_FORE_AFT, 0f)).then(SpatialAction.SetIsolation(pair))
        assertTrue(nothing.renderedVisiblePartIds.isEmpty())
        assertTrue(nothing.copilotAdvisory, nothing.copilotAdvisory.startsWith("Showing only 0 of 5 parts,"))
    }

    @Test
    fun resettingTheExplodedViewKeepsTheApprovedPlan() {
        val approved = SpatialSpecState().gemini()
            .then(SpatialAction.ConfirmCopilotProposal)
        val opened = approved.then(SpatialAction.SetExplodeFactor(0.4f))
        for (words in listOf("reset the exploded view", "restore the exploded view", "reset the separation")) {
            val after = opened.then(opened.typed(words))
            assertEquals(words, 0f, after.explodeFactor, 0f)
            assertEquals(words, approved.activeGeometryCaseId, after.activeGeometryCaseId)
            assertEquals(words, approved.liveClearances, after.liveClearances)
        }
        for (words in listOf("reset the clearance envelopes", "reset the section cut", "reset scale")) {
            assertTrue(words, offline.evaluate(SpatialCopilotRequest.fromState(opened, words)).unrecognized)
        }
    }
}
