package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.copilot.OfflineDeterministicCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiGhostPolicy
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SceneVerdictTone
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.model.contourTone
import java.io.File
import java.util.Locale
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The model stays where it stands. Near an edge, `Apply` on a Gemini answer moved the whole model to the middle of the table, 48.5 cm away,
 * and nothing on the card or on the sign had said so.
 */
class WhereItStandsTest {
    private val offline = OfflineGeometryCopilotClient()
    private val turns = listOf(-18f, 72f, 162f, 252f)
    private val edges = mapOf("left" to Pair(-1f, 0f), "right" to Pair(1f, 0f), "front" to Pair(0f, 1f), "back" to Pair(0f, -1f))
    private val large = mapOf(
        "oval" to G4Fixtures.livingSeated(),
        "rectangle" to AiTestFixtures.seatedState(AiTestFixtures.table(contour = false))
    )
    private val answers = AiTestFixtures.caseIds.filter { AiTestFixtures.verified(AiTestFixtures.case(it)).verdict != AiVerdict.REJECTED }

    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)

    private fun SpatialSpecState.receive(id: String, view: AiView = AiView.NONE): SpatialSpecState {
        val answer = AiTestFixtures.case(id, view = view)
        return then(AiProposalBuilder.build(this, answer.exchange, answer.request, AiTestFixtures.verified(answer)))
    }

    private fun SpatialSpecState.replay(id: String) = then(AiTestFixtures.recorded(id).replay(this)!!)

    private fun place(state: SpatialSpecState) = Pair(state.surfaceOffsetXMeters, state.surfaceOffsetZMeters)

    /** The model pushed by a hand as far as the table goes: every edge, every quarter turn. */
    private fun pushed(seated: SpatialSpecState): Map<String, SpatialSpecState> = turns.flatMap { turn ->
        edges.map { (edge, way) ->
            "$turn°, $edge edge" to seated.then(SpatialAction.SetTurntableYaw(turn))
                .then(SpatialAction.TranslateOnSurface(way.first, way.second, drag = 1))
        }
    }.toMap()

    /** What the proposal would put past the margin of the table, at the place where the model stands. */
    private fun tooClose(state: SpatialSpecState, proposal: DiagnosisProposal, explode: Float = state.explodeFactor): Float {
        val footprint = TableFitPlanner.projectedFootprint(
            caseSpec = proposal.caseSpec ?: EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE),
            designVariant = state.designVariant,
            yawDeg = state.turntableYawDeg,
            pitchDeg = state.turntablePitchDeg,
            explodeFraction = explode,
            scale = state.assemblyScale
        )
        return TableFitPlanner.projectedOffsetOverflow(state.detectedSurface, footprint, state.surfaceOffsetXMeters, state.surfaceOffsetZMeters)
    }

    /** The line of a proposal that brings the model to the middle: nothing to say when it stands there already. */
    private fun sayingSo(state: SpatialSpecState) = AiCardText.TO_THE_MIDDLE.takeIf { place(state) != Pair(0f, 0f) }

    private fun cm(meters: Float) =
        String.format(Locale.US, "%.1f", kotlin.math.ceil((meters * 100.0 - 0.001) * 10.0).coerceAtLeast(0.0) / 10.0)

    /** The rule: an answer that fits where the model stands is applied there; one that would only fit elsewhere is refused, and says by how much. */
    @Test
    fun anAnswerNeverMovesTheModelNorShrinksIt() {
        var applied = 0
        var refused = 0
        for ((table, seated) in large) for (scale in listOf(1f, 0.65f)) for ((where, state) in pushed(seated.then(SpatialAction.SetAssemblyScale(scale)))) {
            assertTrue("$table $where: at the edge", hypot(state.surfaceOffsetXMeters, state.surfaceOffsetZMeters) > 0.05f)
            for (id in answers) {
                val name = "$table, ${scale}x, $where, $id"
                val received = state.receive(id)
                val proposal = received.pendingProposal!!
                val after = received.then(SpatialAction.ConfirmCopilotProposal)
                assertEquals(name, place(state), place(after))
                assertEquals(name, scale, after.assemblyScale, 0f)
                assertEquals(name, state.explodeFactor, after.explodeFactor, 0f)
                assertEquals(name, 5, after.renderedVisiblePartIds.size)
                val over = tooClose(state, proposal)
                if (over <= 0.0005f) {
                    applied++
                    assertTrue("$name: ${proposal.ai!!.refusals}", AiCardText.hasApply(proposal.ai!!))
                    assertNull(name, after.pendingProposal)
                    continue
                }
                refused++
                assertEquals(name, listOf(AiRefusal.NOT_HERE), proposal.ai!!.refusals)
                assertEquals(name, AiVerdict.REJECTED, proposal.ai!!.verdict)
                assertTrue(name, proposal.actions.isEmpty() && !AiCardText.hasApply(proposal.ai!!))
                assertEquals(name, received, after)
                // The sign, the outline of the table, the ghosts and the card say the same thing.
                val sign = SceneVerdictPolicy.evaluate(received)
                assertEquals(name, "NOT HERE · nothing was changed", sign.primary)
                assertEquals(name, "${cm(over)} cm past the usable edge", sign.secondary)
                assertEquals(name, SceneVerdictTone.RED, sign.tone)
                assertEquals(name, RoomPlanContourTone.RED, received.displayedRoomPlan.contourTone())
                // Among the tools the ghost has the colour of the verdict. Without them it is green: only the place is wrong (AiGhostPolicyTest).
                val ghosts = AiGhostPolicy.evaluate(received.copy(engineerTools = true))
                assertTrue(name, ghosts.isNotEmpty() && ghosts.all { it.color == AiGhostPolicy.REJECTED_COLOR })
                val gaps = if (proposal.findings.all { it.status == ConstraintStatus.PASS }) "The gaps themselves pass." else "The geometry itself was not refused."
                val line = "Refused at this place: the change goes ${cm(over)} cm past the usable edge. $gaps " +
                    "Slide the module away from the edge: this answer is checked again on the way."
                assertEquals(name, listOf(line), AiCardText.refusalLines(proposal).map { it.text })
                assertNull("$name: the geometry check agrees with Gemini", AiCardText.disagreementLine(proposal))
            }
        }
        assertTrue("$applied applied, $refused refused", applied > 100 && refused > 100)
    }

    /** The recorded answer of the demonstration: refused at the left edge, accepted 3 cm further. */
    @Test
    fun theSameAnswerPassesOnceBroughtBack() {
        val refused = large.flatMap { (table, seated) -> pushed(seated).map { (where, state) -> Triple(table, where, state) } }
            .filter { (_, _, state) -> tooClose(state, state.replay("REC-1").pendingProposal!!) > 0.0005f }
        assertTrue("${refused.size}", refused.any { it.first == "oval" && it.second == "-18.0°, left edge" } && refused.size >= 6)
        for ((table, where, state) in refused) {
            val here = state.replay("REC-1").pendingProposal!!
            assertEquals("$table, $where", listOf(AiRefusal.NOT_HERE), here.ai!!.refusals)
            assertTrue(AiCardText.refusalLines(here).single().text.endsWith("The gaps themselves pass. Slide the module away from the edge: this answer is checked again on the way."))
            val far = hypot(state.surfaceOffsetXMeters, state.surfaceOffsetZMeters)
            val back = state.then(SpatialAction.TranslateOnSurface(-state.surfaceOffsetXMeters / far * 0.03f, -state.surfaceOffsetZMeters / far * 0.03f))
            val again = back.replay("REC-1")
            assertEquals("$table, $where, 3 cm back", AiVerdict.VERIFIED, again.pendingProposal!!.ai!!.verdict)
            assertEquals("$table, $where, 3 cm back", place(back), place(again.then(SpatialAction.ConfirmCopilotProposal)))
        }
    }

    /** What the sign announces is the way to go: slid by that much from a straight edge, the same answer passes. */
    @Test
    fun theDistanceOnTheSignIsTheWayToGo() {
        var slid = 0
        for ((where, state) in pushed(large.getValue("rectangle"))) for (id in answers) {
            val received = state.receive(id)
            if (AiCardText.hasApply(received.pendingProposal!!.ai!!)) continue
            val way = edges.entries.first { where.contains(it.key) }.value
            val shown = SceneVerdictPolicy.evaluate(received).secondary!!.substringBefore(" cm").toFloat() / 100f
            val back = state.then(SpatialAction.TranslateOnSurface(-way.first * shown, -way.second * shown))
            assertTrue("$where, $id, $shown m", AiCardText.hasApply(back.receive(id).pendingProposal!!.ai!!))
            slid++
        }
        assertTrue("$slid", slid > 10)
    }

    /** A view asked with the change follows the same rule; where the table reduces it anyway, it is reduced to what fits at this place. */
    @Test
    fun aViewAskedToGeminiFollowsTheSameRule() {
        var refused = 0
        var reduced = 0
        var assembled = 0
        val narrow = AiTestFixtures.seatedState(AiTestFixtures.table(width = 1.2f, depth = 0.50f, contour = false))
        val small = narrow.then(SpatialAction.SetAssemblyScale(0.65f)).then(SpatialAction.SetExplodeFactor(0.3f))
        val tables = large + ("narrow" to narrow) + ("narrow, 0.65x, 30% exploded" to small)
        for ((table, seated) in tables) for ((where, state) in pushed(seated)) for (view in AiView.entries) {
            val name = "$table, $where, $view"
            val received = state.receive("REC-1", view)
            val proposal = received.pendingProposal!!
            val after = received.then(SpatialAction.ConfirmCopilotProposal)
            assertEquals(name, state.assemblyScale, after.assemblyScale, 0f)
            // Two parts alone are always shown in the middle: the card says it.
            if (view == AiView.ISOLATE) {
                assertEquals(name, Pair(0f, 0f), place(after))
                assertEquals(name, sayingSo(state), AiCardText.placeLine(proposal, received))
                continue
            }
            assertEquals(name, place(state), place(after))
            assertEquals(name, state.isolatedPartIds, after.isolatedPartIds)
            assertNull(name, AiCardText.placeLine(proposal, received))
            val asked = when (view) {
                AiView.EXPLODE -> 0.75f
                AiView.NONE -> state.explodeFactor
                else -> 0f
            }
            val middle = state.copy(surfaceOffsetXMeters = 0f, surfaceOffsetZMeters = 0f)
            fun holds(place: SpatialSpecState, explode: Float) = tooClose(place, proposal, explode) <= 0.0005f
            val onlyThere = holds(middle, asked) && !holds(state, asked)
            val partsOnlyThere = holds(middle, 0f) && !holds(state, 0f)
            assertEquals(name, onlyThere || partsOnlyThere, AiRefusal.NOT_HERE in proposal.ai!!.refusals)
            if (onlyThere || partsOnlyThere) {
                refused++
                // Where even the middle would reduce the view, the parts themselves are too close.
                if (!onlyThere) assembled++
                val over = cm(tooClose(state, proposal, if (onlyThere) asked else 0f))
                val what = if (onlyThere && view == AiView.EXPLODE) "the exploded view" else "the change"
                assertTrue(name, AiCardText.refusalLines(proposal).single().text.startsWith("Refused at this place: $what goes $over cm past the usable edge."))
            } else {
                assertTrue(name, AiCardText.hasApply(proposal.ai!!) && TableFitPlanner.fitsAt(after))
                if (after.explodeFactor < asked) {
                    reduced++
                    assertEquals(name, AiCardText.CLAMPED_BY_ROOM, AiCardText.viewClampedLine(proposal))
                }
            }
        }
        assertTrue("$refused refused, $assembled of them assembled, $reduced reduced", refused > 10 && assembled > 0 && reduced > 0)
    }

    /** The model enlarged by a hand: no place of the living-room table holds the answer at this scale. It comes to the middle, a little smaller. */
    @Test
    fun anEnlargedModelComesToTheMiddleAndTheCardSaysSo() {
        val seated = AiTestFixtures.seatedState(G4Fixtures.realLiving(), scale = 1.65f).then(SpatialAction.SetTurntableYaw(45f))
        var moved = 0
        for ((edge, way) in edges) {
            val state = seated.then(SpatialAction.TranslateOnSurface(way.first, way.second, drag = 1))
            val received = state.replay("REC-1")
            val proposal = received.pendingProposal!!
            assertTrue(edge, tooClose(state.copy(surfaceOffsetXMeters = 0f, surfaceOffsetZMeters = 0f), proposal) > 0.0005f)
            if (tooClose(state, proposal) <= 0.0005f) continue
            val after = received.then(SpatialAction.ConfirmCopilotProposal)
            assertEquals(edge, Pair(0f, 0f), place(after))
            assertTrue("$edge: ${after.assemblyScale}", after.assemblyScale in 1.6f..1.649f && TableFitPlanner.fitsAt(after))
            assertEquals(edge, 5, after.renderedVisiblePartIds.size)
            assertEquals(edge, AiCardText.TO_THE_MIDDLE, AiCardText.placeLine(proposal, received))
            moved++
        }
        assertTrue("$moved", moved > 0)
    }

    /** A table too small for the whole model, wherever it stands, keeps its way: the parts in conflict, in the middle, and the card says so. */
    @Test
    fun aSmallTableKeepsItsWay() {
        val medium = AiTestFixtures.seatedState(AiTestFixtures.table(width = 0.62f, depth = 0.60f, contour = false))
        var moved = 0
        for ((table, seated) in mapOf("bedroom" to G4Fixtures.bedroomSeated(), "medium" to medium)) for ((where, state) in pushed(seated)) {
            val name = "$table, $where"
            val received = state.replay("REC-1")
            val proposal = received.pendingProposal!!
            val middle = state.copy(surfaceOffsetXMeters = 0f, surfaceOffsetZMeters = 0f)
            if (tooClose(middle, proposal) <= 0.0005f || tooClose(state, proposal) <= 0.0005f) continue
            assertEquals(name, AiVerdict.VERIFIED, proposal.ai!!.verdict)
            assertEquals(name, RoomPlanViewMode.ISOLATE, proposal.roomPlan!!.viewMode)
            assertEquals(name, middle.replay("REC-1").pendingProposal!!.roomPlan, proposal.roomPlan)
            val after = received.then(SpatialAction.ConfirmCopilotProposal)
            assertEquals(name, Pair(0f, 0f), place(after))
            val says = AiCardText.placeLine(proposal, received)
            assertEquals(name, sayingSo(state), says)
            if (says != null) moved++
        }
        assertTrue("$moved", moved > 0)
    }

    /** Whatever is asked, from wherever the model stands: if `Apply` moves it, a line of the card says so, and only then. */
    @Test
    fun nothingMovesTheModelWithoutSayingSo() {
        val asked = listOf(
            "diagnose layout", "diagnose case ALPHA", "diagnose case BETA", "diagnose case ALPHA target +5 mm", "diagnose case INFEASIBLE",
            "diagnose case CUSTOM avn_dx_mm=-120 opt_y_mm=190", "diagnose case CUSTOM avn_dx_mm=-166 opt_y_mm=181 target_margin_mm=5",
            "diagnose case CUSTOM avn_dx_mm=-400 target_margin_mm=300"
        )
        var moved = 0
        var stayed = 0
        val medium = AiTestFixtures.seatedState(AiTestFixtures.table(width = 0.62f, depth = 0.60f, contour = false))
        val tables = large + ("bedroom" to G4Fixtures.bedroomSeated()) + ("medium" to medium)
        for ((table, seated) in tables) for ((where, state) in pushed(seated) + ("where it was put" to seated)) {
            fun check(name: String, received: SpatialSpecState) {
                val proposal = received.pendingProposal!!
                val after = received.then(SpatialAction.ConfirmCopilotProposal)
                val moves = place(after) != place(state)
                assertEquals("$table, $where, $name", moves, AiCardText.TO_THE_MIDDLE in AiCardText.beforeApply(proposal, received))
                if (moves) moved++ else stayed++
            }
            for (words in asked) check(words, state.then(offline.evaluate(SpatialCopilotRequest.fromState(state, words)).toProposalAction()!!))
            for (id in AiTestFixtures.caseIds) for (view in AiView.entries) check("$id $view", state.receive(id, view))
            // What runs at once has no card: it leaves the model where it stands, except the reset, which says it in its name.
            for (scenario in OfflineDeterministicCopilotClient().presetScenarios) {
                val answer = offline.evaluate(SpatialCopilotRequest.fromState(state, scenario.naturalLanguagePrompt, scenario.id))
                val after = state.then(answer.toExecutableAction())
                val expected = if (scenario.id == CopilotScenarioId.NOMINAL_STAGE_RESET) Pair(0f, 0f) else place(state)
                assertEquals("$table, $where, ${scenario.id}", expected, place(after))
            }
        }
        assertTrue("$moved moved, $stayed stayed", moved > 50 && stayed > 500)
        // Both cards draw the lines.
        val card = source("AiCopilotCard.kt").substringAfter("fun AiProposalCard(")
        val panel = source("SpatialPanels.kt").substringAfter("fun CopilotPanel(").substringBefore("\n@Composable")
        for (text in listOf(card, panel)) assertTrue(text.contains("AiCardText.beforeApply(proposal, state)"))
    }

    /** A typed view keeps the place too, and what it says to reduce to fits there. */
    @Test
    fun aTypedViewSaysWhatFitsHere() {
        var said = 0
        for ((table, seated) in large) for ((where, state) in pushed(seated)) {
            val after = state.then(offline.evaluate(SpatialCopilotRequest.fromState(state, "explode 80%")).toExecutableAction())
            assertEquals("$table, $where", place(state), place(after))
            if (after.explodeFactor > 0f) continue
            val message = after.tableFitRefusalMessage!!
            assertFalse(message, message.contains("+-"))
            val percent = Regex("explode <= (\\d+)%").find(message)?.groupValues?.get(1)?.toInt() ?: continue
            assertTrue("$table, $where: $message", TableFitPlanner.fitsAt(state, explodeFraction = percent / 100f))
            assertFalse("$table, $where: $message", TableFitPlanner.fitsAt(state, explodeFraction = (percent + 2) / 100f))
            said++
        }
        assertTrue("$said", said > 5)
    }

    @Test
    fun notHereNamesTheUsableEdge() {
        val edge = pushed(large.getValue("oval")).getValue("-18.0°, left edge")
        val proposal = edge.replay("REC-1").pendingProposal!!

        assertTrue(proposal.roomPlan!!.summaryLine, "past the usable edge" in proposal.roomPlan!!.summaryLine)
        assertTrue(
            AiCardText.refusalLines(proposal).single().text,
            "past the usable edge" in AiCardText.refusalLines(proposal).single().text
        )
    }

    private fun source(name: String): String = listOf("src/main/java", "app/src/main/java")
        .map { File("$it/com/yannabadie/spatialspeccopilot/content/$name") }.first { it.isFile }.readText()
}
