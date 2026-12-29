package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.OfflineLayoutPrompts
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.ActiveLayoutPolicy
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A command changes only what it names. « Explode 80% » took away the approved plan, BETA after a step of 1 mm gave the numbers of the
 * step, and closing a card lit ACTIVE on a scenario nobody had run.
 */
class OnlyWhatItNamesTest {
    private val offline = OfflineGeometryCopilotClient()
    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private fun SpatialSpecState.ask(words: String) = then(offline.evaluate(SpatialCopilotRequest.fromState(this, words)).toProposalAction()!!)
    private fun SpatialSpecState.approve(words: String) = ask(words).then(SpatialAction.ConfirmCopilotProposal)
    private fun SpatialSpecState.type(words: String) = run(words, null)
    private fun SpatialSpecState.run(words: String, scenario: CopilotScenarioId?): SpatialSpecState {
        val answer = offline.evaluate(SpatialCopilotRequest.fromState(this, words, scenario))
        assertTrue("« $words » is understood", !answer.unrecognized)
        return then(answer.toExecutableAction())
    }

    private fun afterGemini(): SpatialSpecState {
        val plan = AiTestFixtures.case("REC-1", source = AiSource.LIVE)
        val start = SpatialSpecState()
        return start.then(AiProposalBuilder.build(start, plan.exchange, plan.request, AiTestFixtures.verified(plan))).then(SpatialAction.ConfirmCopilotProposal)
    }

    private fun optics(state: SpatialSpecState) = OfflineLayoutPrompts.step(state, opticsMm = 1)

    /** Every way the parts come where they are. */
    private val starts: Map<String, SpatialSpecState> = SpatialSpecState().let { drawn ->
        mapOf(
            "Rev A as drawn" to drawn,
            "Rev A on the living-room table" to G4Fixtures.livingSeated(),
            "bay moved by hand" to drawn.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0.004f)),
            "Gemini's plan" to afterGemini(),
            "Gemini's plan, then by hand" to afterGemini().then(SpatialAction.ManuallyMoveAvionics(0.006f, 0f)),
            "an optics step approved" to drawn.approve(optics(drawn)),
            "BETA approved" to drawn.approve("diagnose case BETA"),
            "a target reached" to drawn.approve("diagnose case CUSTOM avn_dx_mm=-166 opt_y_mm=181 target_margin_mm=5"),
            "two parts on the small table" to G4Fixtures.bedroomSeated().approve(OfflineLayoutPrompts.THIS_LAYOUT),
            "Rev B, bay moved by hand" to drawn.then(SpatialAction.ToggleDesignVariant).then(SpatialAction.ManuallyMoveAvionics(0.003f, 0f))
        )
    }

    private data class Geometry(
        val revision: DesignVariant, val places: Map<PartId, Any>, val gaps: Any, val case: String?, val overrides: Map<String, Float>,
        val byHand: Pair<Float, Float>, val shown: List<PartId>, val name: String
    )

    private fun geometry(state: SpatialSpecState) = Geometry(
        state.designVariant, EffectiveGeometry.caseForState(state).parts.associate { it.partId to it.centerMeters }, state.liveClearances, state.activeGeometryCaseId,
        state.caseOverrides, state.manualAvionicsOffsetXMeters to state.manualAvionicsOffsetYMeters, state.isolatedPartIds, ActiveLayoutPolicy.describe(state).label
    )

    /** Typed views, with what each one names. The first two are buttons of the panel. */
    private val views: Map<String, (SpatialSpecState) -> Boolean> = mapOf<String, (SpatialSpecState) -> Boolean>(
        "Slice along Y axis at 60% with 3D pins on LiDAR" to { s -> s.sectionCutEnabled && s.sectionAxis == SectionAxis.Y_AXIAL && s.sectionPercent == 60 && s.showMeasurementPins },
        "Explode assembly to 80% and inspect berthing collar" to { s -> s.explodePercent == 80 && s.selectedPartId == PartId.BASE_RING },
        "Explode 30%" to { s -> s.explodePercent == 30 },
        "Cut it in half" to { s -> s.sectionCutEnabled && s.sectionPercent == 50 },
        "Show me a section" to { s -> s.sectionCutEnabled },
        "Section off" to { s -> !s.sectionCutEnabled },
        "Rotate 45" to { _ -> true },
        "Scale 0.8" to { s -> s.assemblyScale == 0.8f },
        "Hide pins" to { s -> !s.showMeasurementPins },
        "Envelopes off" to { s -> !s.showClearanceZones },
        "Show me the avionics" to { s -> s.selectedPartId == PartId.AVIONICS_BAY },
        "Where is the tightest gap?" to { s -> s.selectedPartId == s.auditSummary.tightestPartId && s.showMeasurementPins },
        // The words of the scenarios, typed: only their buttons go back to Rev A.
        "Thermal cut" to { s -> s.sectionCutEnabled && s.sectionAxis == SectionAxis.X_LATERAL && s.sectionPercent == 50 },
        "Active une coupe thermique et avionique" to { s -> s.sectionCutEnabled && s.sectionPercent == 50 },
        "Show me the thermal clearance" to { s -> s.sectionCutEnabled && s.explodePercent in 0..22 && s.showClearanceZones },
        "Run the full clearance audit" to { s -> !s.sectionCutEnabled && s.explodePercent in 0..45 && s.showClearanceZones && s.showMeasurementPins },
        "Isolate the critical gaps" to { s -> s.explodePercent in 0..75 && s.showMeasurementPins && s.selectedPartId == PartId.AVIONICS_BAY },
        "Where is the harness?" to { s -> s.showMeasurementPins && s.selectedPartId == PartId.AVIONICS_BAY },
        "Show the docked module" to { s -> s.explodePercent == 0 },
        "Reset the view" to { s -> s.explodePercent == 0 && !s.sectionCutEnabled && !s.showClearanceZones && !s.showMeasurementPins && s.turntableYawDeg == -18f }
    ) + offline.presetScenarios.take(3).associate { it.naturalLanguagePrompt to { s: SpatialSpecState -> s.showClearanceZones && s.showMeasurementPins } }

    private val cuts = listOf("Cut it in half", "Show me a section", "Section off", "Thermal cut", "Active une coupe thermique et avionique")

    @Test
    fun aViewMovesNoPartAndCancelsNoPlan() {
        assertTrue(views.keys.containsAll(cuts))
        for ((name, start) in starts) for ((words, done) in views) {
            val after = start.type(words)
            assertEquals("$name, « $words »", geometry(start), geometry(after))
            // On the small table a view that does not fit is refused, as it is with the buttons.
            if (start.isSurfaceLocked && after.intentLog.first().decision == "REFUSED") continue
            assertEquals("$name, « $words »", "APPLIED", after.intentLog.first().decision)
            assertTrue("$name, « $words » is done", done(after))
            assertEquals("$name, « $words »: no scenario was run", null, after.lastScenario)
            if (words in cuts) assertEquals("$name, « $words » opens nothing", start.explodePercent, after.explodePercent)
        }
    }

    @Test
    fun thePlanKeepsItsNameAfterManyViews() {
        val gemini = afterGemini()
        val after = (1..30).fold(gemini) { state, _ -> state.type("Rotate 5") }
        assertEquals(geometry(gemini), geometry(after))
        assertEquals("Rev A, moved by Gemini", ActiveLayoutPolicy.describe(after).label)
    }

    /** A scale that overruns the table engages a cut: the next command does not announce it again. */
    @Test
    fun aCommandTellsOnlyWhatItDid() {
        val museum = G3Fixtures.table(0.995f, 0.995f, cx = 0f, cz = -1.2f, contour = true, id = "MUSEUM")
        val cut = G3Fixtures.seated(museum).type("Scale 1.65")
        assertTrue(cut.copilotHeadline, "Section cut" in cut.copilotHeadline)
        assertEquals("Done · 3D Pins OFF", cut.type("Hide pins").copilotHeadline)
    }

    /** The scenarios tell the story of a revision as drawn: they are the only ones that need it back. */
    @Test
    fun aScenarioStartsFromTheRevisionItShows() {
        for ((name, start) in starts) for (scenario in CopilotScenarioId.entries) {
            val after = start.run("", scenario)
            if (after.intentLog.first().decision == "REFUSED") {
                assertEquals("$name, $scenario refused", geometry(start), geometry(after))
                assertNull("$name, $scenario refused", after.lastScenario)
                continue
            }
            val revision = if (scenario == CopilotScenarioId.SIMULATE_REV_B_MITIGATION) DesignVariant.REV_B_MITIGATED else DesignVariant.REV_A_BASELINE
            assertEquals("$name, $scenario", geometry(SpatialSpecState(designVariant = revision)), geometry(after))
            assertEquals("$name, $scenario", scenario, after.lastScenario)
        }
    }

    /** The numbers of the guide, whatever was done before. */
    @Test
    fun aCaseWithANameGivesItsOwnNumbers() {
        val out = SpatialSpecState().copy(caseOverrides = mapOf("avn_dx_mm" to 900f, "target_margin_mm" to 5f))
        for ((name, start) in starts + ("typed values left over" to out)) {
            fun numbers(words: String, case: String, r1: Float, r2: Float) {
                val answer = start.ask(words).pendingProposal!!
                assertEquals("$name, « $words »", case, answer.caseId)
                assertEquals("$name, « $words »", listOf(r1, r2), answer.findings.map { Math.round(it.measuredGapMm * 100f) / 100f })
                assertEquals("$name, « $words »", listOf(30f, 25f), answer.findings.map { it.requiredMm })
            }
            numbers("diagnose case ALPHA", "ALPHA", -0.5f, 0f)
            numbers("diagnose case BETA", "BETA", 34.5f, -13f)
            for (words in listOf("diagnose case ALPHA target +5 mm", "diagnose case INFEASIBLE")) {
                numbers(words, "ALPHA", 11.5f, 8f)
                val refused = start.ask(words).pendingProposal!!
                assertEquals("$name, « $words »", DiagnosisStatus.INFEASIBLE, refused.status)
                assertTrue("$name, « $words »: ${refused.infeasibleReason}", listOf("-18.5", "23.5").all { it in refused.infeasibleReason.orEmpty() })
            }
            // Values beside the name change that case, not the plan on the table.
            assertEquals(name, listOf(-175f, 150f), start.ask("diagnose case BETA opt_y_mm=150").pendingProposal!!.caseSpec!!.let { plan ->
                listOf(plan.part(PartId.AVIONICS_BAY).centerMeters.x * 1000f, plan.part(PartId.LIDAR_DOME).centerMeters.y * 1000f).map { Math.round(it * 10f) / 10f }
            })
        }
    }

    @Test
    fun aWaitingProposalStaysUnlessTheViewItWasMeasuredWithChanges() {
        val waiting = SpatialSpecState().ask("diagnose case ALPHA")
        assertNotNull("the pins are not part of it", waiting.type("Hide pins").pendingProposal)
        assertNotNull(waiting.then(SpatialAction.SetMeasurementPins(false)).pendingProposal)
        assertNull("the view is", waiting.type("Explode 30%").pendingProposal)
        assertNull(waiting.then(SpatialAction.SetExplodeFactor(0.3f)).pendingProposal)
    }

    @Test
    fun closingIsNotLaunching() {
        val fresh = SpatialSpecState()
        assertNull(fresh.lastScenario)
        for (words in listOf("diagnose case ALPHA", "diagnose case ALPHA target +5 mm", OfflineLayoutPrompts.THIS_LAYOUT)) {
            val asked = fresh.ask(words)
            for ((name, after) in mapOf(
                "asked" to asked, "closed" to asked.then(SpatialAction.DismissCopilotProposal), "approved" to asked.then(SpatialAction.ConfirmCopilotProposal),
                "cancelled by a move" to asked.then(SpatialAction.ManuallyMoveAvionics(0.002f, 0f)), "replaced" to asked.ask("diagnose case BETA")
            )) assertNull("« $words » $name", after.lastScenario)
        }
        // After a scenario: closing leaves the table as it was, approving puts another plan on it.
        val audited = fresh.run("", CopilotScenarioId.FULL_CLEARANCE_AUDIT)
        assertEquals(CopilotScenarioId.FULL_CLEARANCE_AUDIT, audited.ask("diagnose case ALPHA").then(SpatialAction.DismissCopilotProposal).lastScenario)
        assertNull(audited.approve("diagnose case ALPHA").lastScenario)
    }

    /** The parts change place only for a sentence that names what they become. */
    @Test
    fun aSentenceThatNamesARevisionOrTheStageGivesIt() {
        for ((name, start) in starts) {
            for ((words, revision) in mapOf(
                "Simulate the Rev B fix" to DesignVariant.REV_B_MITIGATED,
                "Run the full clearance audit on Rev B" to DesignVariant.REV_B_MITIGATED,
                "Isolate the critical gaps of Rev A" to DesignVariant.REV_A_BASELINE,
                "Reset the stage" to DesignVariant.REV_A_BASELINE,
                "Reset the stage and hide the pins" to DesignVariant.REV_A_BASELINE,
                "Reset the view of Rev B" to DesignVariant.REV_B_MITIGATED,
                "Restore the nominal stage" to DesignVariant.REV_A_BASELINE
            )) {
                val after = start.type(words)
                if (start.isSurfaceLocked && after.intentLog.first().decision == "REFUSED") continue
                assertEquals("$name, « $words »", geometry(SpatialSpecState(designVariant = revision)), geometry(after))
            }
            for (words in listOf("Are the gaps nominal?", "Reset the pins", "Restore the envelopes")) {
                assertTrue("$name, « $words » names no stage", offline.evaluate(SpatialCopilotRequest.fromState(start, words)).unrecognized)
            }
        }
        for ((words, scenario) in mapOf(
            "Simulate the Rev B fix" to CopilotScenarioId.SIMULATE_REV_B_MITIGATION, "Reset the stage" to CopilotScenarioId.NOMINAL_STAGE_RESET
        )) assertEquals(words, scenario, SpatialSpecState().type(words).lastScenario)
    }

    /** Typed, the words of a scenario give the view of its button. Nobody typed a number: the table says how wide. */
    @Test
    fun theWordsOfAScenarioShowItsViewAsWideAsTheTableAllows() {
        fun view(state: SpatialSpecState) = listOf(
            state.intentLog.first().decision, state.explodePercent, state.sectionCutEnabled, state.sectionAxis, state.sectionPercent, state.showClearanceZones,
            state.showMeasurementPins, state.selectedPartId, state.turntableYawDeg
        )
        val tables = listOf(0.65f to 0.405f, 0.7f to 0.5f, 0.8f to 0.6f, 1f to 1f).map { (width, depth) ->
            G3Fixtures.seated(G3Fixtures.table(width, depth, cx = 0f, cz = -1.2f, contour = true, id = "T"))
        }
        for (start in tables + G4Fixtures.livingSeated() + SpatialSpecState()) for ((words, scenario) in mapOf(
            "Run the full clearance audit" to CopilotScenarioId.FULL_CLEARANCE_AUDIT,
            "Isolate the critical gaps" to CopilotScenarioId.ISOLATE_CRITICAL_GAPS,
            "Show me the thermal clearance" to CopilotScenarioId.AVIONICS_THERMAL_SECTION
        )) {
            assertEquals("${start.detectedSurface.widthMeters} m wide, « $words »", view(start.run("", scenario)), view(start.type(words)))
        }
        val narrow = tables.first { table -> table.type("Isolate the critical gaps").let { it.intentLog.first().decision == "APPLIED" && it.explodePercent in 1..74 } }
        val open = narrow.type("Explode the avionics bay")
        assertEquals("the app chose 75%, so the app can open less", "APPLIED", open.intentLog.first().decision)
        assertTrue(open.copilotHeadline, open.explodePercent in 1..74)
        assertEquals("the person chose 75%", "REFUSED", narrow.type("Explode the avionics bay to 75%").intentLog.first().decision)
    }
}
