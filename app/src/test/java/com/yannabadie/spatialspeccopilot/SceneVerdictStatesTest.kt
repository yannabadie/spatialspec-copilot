package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SceneSignLayout
import com.yannabadie.spatialspeccopilot.model.SceneVerdict
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SceneVerdictTone
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Goes through every state the sign can be in: five tables, plans of both kinds on every view, approved one after the other, then the hand,
 * the scale, the section, the isolation. In each one, what the sign says is compared with the parts on screen, measured again from their boxes.
 */
class SceneVerdictStatesTest {
    private data class Visit(val path: List<String>, val state: SpatialSpecState)

    private val tables: Map<String, DetectedHorizontalSurface> = mapOf(
        "living" to G4Fixtures.realLiving(),
        "museum" to AiTestFixtures.roundTable(0.995f, "PICO-MESH-MUSEUM"),
        "side" to AiTestFixtures.roundTable(0.50f, "PICO-MESH-SIDE"),
        "bedside" to AiTestFixtures.roundTable(0.318f, "PICO-MESH-BEDSIDE"),
        "saucer" to AiTestFixtures.roundTable(0.12f, "PICO-MESH-SAUCER")
    )

    private fun reduce(state: SpatialSpecState, action: SpatialAction) = SpatialSpecReducer.reduce(state, action)

    private fun gemini(id: String, view: AiView): (SpatialSpecState) -> SpatialSpecState = { state ->
        val fixture = AiTestFixtures.case(id, source = AiSource.LIVE, view = view)
        reduce(state, AiProposalBuilder.build(state, fixture.exchange, fixture.request, AiTestFixtures.verified(fixture)))
    }

    private val proposals: Map<String, (SpatialSpecState) -> SpatialSpecState> = buildMap {
        put("ALPHA") { G3Fixtures.proposeAlpha(it) }
        put("BETA") { G3Fixtures.proposeAlpha(it, "diagnose case BETA") }
        put("ALPHA +5 mm") { G3Fixtures.proposeAlpha(it, "diagnose case ALPHA target +5 mm") }
        for (view in AiView.entries) put("REC-1 $view", gemini("REC-1", view))
        put("REC-2", gemini("REC-2", AiView.NONE))
        put("REC-2 alone", gemini("REC-2", AiView.ISOLATE))
        put("REC-3", gemini("REC-3", AiView.NONE))
        put("P03", gemini("P03", AiView.NONE))
        put("P05-a", gemini("P05-a", AiView.NONE))
    }

    private val hands: Map<String, (SpatialSpecState) -> SpatialSpecState> = mapOf(
        "bay 11 mm out" to { s -> reduce(s, SpatialAction.ManuallyMoveAvionics(-0.011f, 0f)) },
        "bay 15 mm out, 25 mm down" to { s -> reduce(s, SpatialAction.ManuallyMoveAvionics(-0.015f, -0.025f)) },
        "bay 60 mm in" to { s -> reduce(s, SpatialAction.ManuallyMoveAvionics(0.060f, 0f)) },
        "scale 1.65" to { s -> reduce(s, SpatialAction.SetAssemblyScale(1.65f)) },
        "scale 1" to { s -> reduce(s, SpatialAction.SetAssemblyScale(1f)) },
        "scale 0.65" to { s -> reduce(s, SpatialAction.SetAssemblyScale(0.65f)) },
        "explode" to { s -> reduce(s, SpatialAction.SetExplodeFactor(0.62f)) },
        "section on" to { s -> reduce(s, SpatialAction.SetSectionCut(true)) },
        "section across the bay" to { s -> reduce(s, SpatialAction.SetSectionCut(true, SectionAxis.X_LATERAL, 0.5f)) },
        "section off" to { s -> reduce(s, SpatialAction.SetSectionCut(false)) },
        "section past every part" to { s -> reduce(s, SpatialAction.SetSectionCut(true, SectionAxis.Z_FORE_AFT, 0f)) },
        "whole assembly" to { s -> reduce(s, SpatialAction.SetIsolation(emptyList())) },
        "bay and core alone" to { s -> reduce(s, SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD))) },
        "turret and bay alone" to { s -> reduce(s, SpatialAction.SetIsolation(listOf(PartId.LIDAR_DOME, PartId.AVIONICS_BAY))) },
        "Rev B" to { s -> reduce(s, SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED)) },
        "turn" to { s -> reduce(s, SpatialAction.RotateTurntable(15f)) },
        "float" to { s -> reduce(s, SpatialAction.FloatInStage) },
        "sign-off" to { s -> reduce(s, SpatialAction.CompleteSignOffExport(EngineeringSignOffExporter { "2026-12-25T20:00:00Z" }.generateBrief(s))) }
    )

    /** On one table: a plan waiting, then dismissed or approved, or a hand; from there a hand, or a second plan, its approval and a hand. */
    private fun everyState(name: String, table: DetectedHorizontalSurface): Sequence<Visit> = sequence {
        val start = Visit(listOf(name), reduce(AiTestFixtures.seatedState(table), SpatialAction.SnapToSurface(table)))
        yield(start)
        for (one in planned(start) + handled(start)) {
            yield(one)
            yieldAll(handled(one))
            if (one.state.pendingProposal != null) {
                yield(one.then("dismiss") { s -> reduce(s, SpatialAction.DismissCopilotProposal) })
            } else {
                for (two in planned(one)) {
                    yield(two)
                    if (two.state.pendingProposal == null) yieldAll(handled(two))
                }
            }
        }
    }

    private fun Visit.then(step: String, act: (SpatialSpecState) -> SpatialSpecState) = Visit(path + step, act(state))

    private fun handled(from: Visit): List<Visit> = hands.map { (hand, act) -> from.then(hand, act) }

    /** Each proposal waiting, then approved. */
    private fun planned(from: Visit): List<Visit> = proposals.flatMap { (plan, propose) ->
        val pending = from.then(plan, propose)
        listOf(pending, pending.then("approve") { s -> reduce(s, SpatialAction.ConfirmCopilotProposal) })
    }

    /** Both clearances of the parts on screen, measured from their boxes: rule, parts, gap and margin in millimetres. */
    private data class Gap(val parts: Set<PartId>, val gapMm: Float, val marginMm: Float) {
        val short: Boolean get() = marginMm < -0.005f
    }

    private fun gapsOnScreen(state: SpatialSpecState): List<Gap> {
        fun box(id: PartId) = EffectiveGeometry.boxFor(state, id, explodeFactor = 0f)
        val bay = box(PartId.AVIONICS_BAY)
        val core = box(PartId.CORE_MANIFOLD)
        val turret = box(PartId.LIDAR_DOME)
        val lateral = abs(bay.centerMeters.x - core.centerMeters.x) - (bay.sizeMeters.x + core.sizeMeters.x) / 2f
        val axial = abs(turret.centerMeters.y - bay.centerMeters.y) - (turret.sizeMeters.y + bay.sizeMeters.y) / 2f
        val live = state.liveClearances
        return listOf(
            Gap(setOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD), lateral * 1000f, lateral * 1000f - live.avnCore.requiredMm),
            Gap(setOf(PartId.LIDAR_DOME, PartId.AVIONICS_BAY), axial * 1000f, axial * 1000f - live.optAvn.requiredMm)
        )
    }

    /** What the sign says that the state does not. */
    private fun contradictions(state: SpatialSpecState, sign: SceneVerdict): List<String> = buildList {
        fun check(what: String, isTrue: Boolean) { if (!isTrue) add(what) }
        val text = sign.primary
        // Alone on the table: the parts that were isolated, less those the cut hides.
        val shown = if (state.isolatedPartIds.isEmpty()) emptyList() else state.renderedVisiblePartIds
        val gaps = gapsOnScreen(state)
        val short = gaps.count { it.short }
        val receipt = state.showSignOffCard && state.lastSignOffBrief != null
        check("the sign is there with a seated model, and only then", sign.visible == (state.isSurfaceLocked && state.isNativeSurfaceDetected && !receipt))
        if (!sign.visible) return@buildList
        // The sign of an open answer is about the answer: it can be right for a module that is too wide for this table.
        val tooWideForTheAnswer = state.pendingProposal?.ai != null && state.proposedRoomPlan?.isolationForcedByRoom == true
        check("a red line under a green sign", tooWideForTheAnswer || state.tableLineTone != RoomPlanContourTone.RED || sign.tone != SceneVerdictTone.GREEN)
        if (text == "Section hides every part") {
            check(text, state.renderedVisiblePartIds.isEmpty())
            return@buildList
        }

        val pending = state.pendingProposal
        if (pending?.ai != null || text.startsWith("Proposed · ") || (pending?.roomPlan?.refused == true && text.contains("cannot fit"))) {
            check("a proposal is waiting", pending != null)
            pending?.let { aboutTheProposal(it, sign, ::check) }
            return@buildList
        }

        Regex("""(\d+) gaps? too small""").find(text)?.let { check("$text, but $short are", it.groupValues[1].toInt() == short) }
        if (text.contains("all gaps pass") || text.contains("true size")) check("$text, but $short gaps are short", short == 0)
        if (text.contains("true size")) check(text, abs(state.assemblyScale - 1f) < 0.005f)
        if (text.contains("worst conflict")) {
            check("$text, but the worst short gap is elsewhere: $gaps", gaps.filter { it.short }.minByOrNull { it.marginMm }?.parts?.containsAll(shown) == true)
        }
        Regex("""showing (?:the )?(\d+) (?:of (\d+) )?parts""").find(text)?.let {
            check(text, it.groupValues[1].toInt() == shown.size && (it.groupValues[2].ifEmpty { "5" }).toInt() == state.activeParts.size)
        }
        if (text.contains("showing the part ")) check(text, shown.size == 1)
        if (text.startsWith("FITS") || text.contains("overflows")) {
            check("$text is about the whole assembly", shown.isEmpty())
            check(text, state.tableFit?.fits == text.startsWith("FITS"))
        } else if (shown.isNotEmpty() && !text.contains("section cut")) {
            check("$text does not say that parts are hidden", text.contains("howing "))
        }
        if (text.startsWith("Showing ")) check(text, text.split(" + ").size == shown.size)
        if (shown.isEmpty() && !text.contains("section cut")) {
            val exploded = state.explodePercent > 0
            check("the strips give the gaps on screen", sign.gaps.map { it.ok } == if (exploded || !text.startsWith("FITS")) emptyList() else gaps.map { !it.short })
        }
        val stopped = text.startsWith("FITS") && state.tableFitRefusalMessage != null
        check("the sign says that the table stops a change", (sign.secondary == "Stopped at the edge of the table") == stopped)
        check("green is kept for a whole layout that fits and passes", (sign.tone == SceneVerdictTone.GREEN) == (text.startsWith("FITS") && short == 0 && !stopped))
        check("red is kept for a table that is too small", (sign.tone == SceneVerdictTone.RED) == text.startsWith("TOO SMALL"))
    }

    private fun aboutTheProposal(proposal: DiagnosisProposal, sign: SceneVerdict, check: (String, Boolean) -> Unit) {
        val text = sign.primary
        val short = proposal.findings.filter { it.ruleId == "R1" || it.ruleId == "R2" }.count { it.status != ConstraintStatus.PASS }
        val moves = proposal.ai?.moves.orEmpty().any { !it.isZero }
        when {
            text.startsWith("VERIFIED") -> check("$text, but $short are short", proposal.findings.all { it.status == ConstraintStatus.PASS })
            text == "PARTIAL · existing rule still short" -> check(text, short > 0 && moves)
            text == "PARTIAL · already met, nothing to move" -> check(text, short > 0 && !moves)
            text.startsWith("REJECTED") -> check(text, proposal.actions.isEmpty())
            text.startsWith("Proposed · section cut") -> check(text, proposal.roomPlan?.viewMode == RoomPlanViewMode.SECTION)
            text.startsWith("Proposed · ") -> check(text, proposal.roomPlan?.viewMode == RoomPlanViewMode.ISOLATE)
            text.startsWith("TOO SMALL") -> check(text, proposal.roomPlan?.refused == true)
            else -> check("unknown sentence about a proposal: $text", false)
        }
        // An accepted answer gives both gaps with its moves, and only one that is too small says what it needs.
        val measured = listOf("cable gap" to "R1", "LiDAR gap" to "R2").map { (name, rule) ->
            val gap = proposal.findings.first { it.ruleId == rule }
            "$name ${"%.1f".format(Locale.US, gap.measuredGapMm)} mm · " + if (gap.status == ConstraintStatus.PASS) "OK" else "needs ${gap.requiredMm.toInt()}"
        }
        check("the strips give the gaps of the answer: ${sign.gaps}", sign.gaps.map { it.text } == measured.takeIf { text.startsWith("VERIFIED") || text.startsWith("PARTIAL") }.orEmpty())
        check("the colours of the strips: ${sign.gaps}", sign.gaps.all { it.ok == it.text.endsWith("OK") })
    }

    /** The sentence without what changes from one table to the next. */
    private fun kind(sign: SceneVerdict): String = when {
        !sign.visible -> "(no sign)"
        sign.primary.contains("schematic section cut") -> "<why the room cut it> → schematic section cut"
        else -> sign.primary.replace(Regex("""\d\.\d\dx"""), "<scale>")
            .replace(Regex("""^(Showing|Proposed ·) (?!section)[a-zA-Z +]+$"""), "$1 <parts>")
    }

    @Test
    fun theSignNeverSaysAnythingTheScreenDenies() {
        val visits = tables.entries.parallelStream().map { (name, table) ->
            everyState(name, table).map { visit ->
                val sign = SceneVerdictPolicy.evaluate(visit.state)
                Triple(kind(sign), contradictions(visit.state, sign), visit.path.joinToString(" > "))
            }.toList()
        }.toList().flatten()
        val wrong = visits.flatMap { (_, denied, path) -> denied.map { it to path } }.distinctBy { it.first }
        assertTrue(wrong.joinToString("\n", "\n") { (what, path) -> "$what   [$path]" }, wrong.isEmpty())
        assertEquals("every sentence of the sign is seen here, and no other", SENTENCES, visits.map { it.first }.toSortedSet().toList())
    }

    /**
     * The last line of an accepted answer was cut in half by the edge of the sign. A line is as high as its font makes it, whatever line
     * height is asked. Measured on the PICO Emulator: 1.325 times the size of the text, and 0.5 times that size in width per character.
     */
    @Test
    fun everyLineOfTheSignIsWhole() {
        val width = SceneSignLayout.WIDTH_DP - 2 * SceneSignLayout.SIDE_PADDING_DP
        fun height(text: String, sp: Float): Float = 1.325f * sp * ceil(text.length * 0.5f * sp / width).coerceIn(1f, 2f)
        fun textHeight(sign: SceneVerdict): Float = height(sign.primary, SceneSignLayout.titleSp(sign)) +
            (sign.secondary?.let { SceneSignLayout.SOURCE_SPACE_DP + height(it, SceneSignLayout.SOURCE_SP) } ?: 0f) +
            sign.gaps.sumOf { (SceneSignLayout.GAP_SPACE_DP + height(it.text, SceneSignLayout.GAP_SP)).toDouble() }.toFloat()

        val signs = tables.flatMap { (name, table) -> everyState(name, table).map { SceneVerdictPolicy.evaluate(it.state) }.filter { it.visible } }
        val cut = signs.filter { textHeight(it) > SceneSignLayout.heightDp(it) - 2 * SceneSignLayout.EDGE_PADDING_DP }
        assertEquals("cut by the edge", emptySet<String>(), cut.map { "${kind(it)}: ${textHeight(it)} dp of text" }.toSet())
        val taller = signs.filter { SceneSignLayout.heightDp(it) > 150f }
        assertEquals("taller", setOf("VERIFIED", "PARTIAL", "FITS THE TABLE"), taller.map { it.primary.substringBefore(" · ") }.toSet())
        assertTrue("a module that fits, only when the table stops it", taller.filter { it.primary.startsWith("FITS") }.all { it.secondary == "Stopped at the edge of the table" })
        assertTrue("the sign stays inside its panel", signs.all { SceneSignLayout.heightDp(it) <= SceneSignLayout.PANEL_HEIGHT_DP })
    }

    private companion object {
        val SENTENCES = listOf(
            "(no sign)",
            "<why the room cut it> → schematic section cut",
            "FITS THE TABLE · 1 gap too small",
            "FITS THE TABLE · 2 gaps too small",
            "FITS THE TABLE · <scale>",
            "FITS THE TABLE · <scale> · 1 gap too small",
            "FITS THE TABLE · <scale> · 2 gaps too small",
            "FITS THE TABLE · true size",
            "PARTIAL · already met, nothing to move",
            "PARTIAL · existing rule still short",
            "Proposed · <parts>",
            "Proposed · section cut",
            "REJECTED · nothing was changed",
            "Section hides every part",
            "Showing <parts>",
            "TOO SMALL · assembly overflows",
            "TOO SMALL · cannot fit on this table",
            "TOO SMALL · showing 1 of 5 parts · 2 gaps too small",
            "TOO SMALL · showing 1 of 5 parts · all gaps pass",
            "TOO SMALL · showing 2 of 5 parts · 1 gap too small",
            "TOO SMALL · showing 2 of 5 parts · 2 gaps too small",
            "TOO SMALL · showing 2 of 5 parts · all gaps pass",
            "TOO SMALL · showing the 2 parts in worst conflict",
            "TOO SMALL · showing the part in worst conflict",
            "VERIFIED · all clearances pass"
        )
    }
}
