package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.OfflineLayoutPrompts
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.ActiveLayoutPolicy
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The offline buttons work on the plan that is on the table. On an untouched Rev A they measured the case ALPHA, whose bay is 20 mm
 * closer to the core: on the small table the film announced "the plan as first drawn" and showed two other gaps.
 */
class ThisLayoutTest {
    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)

    /** The plan proposed by the offline program for these [words]. */
    private fun SpatialSpecState.ask(words: String): SpatialSpecState {
        val answer = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(this, words))
        return then(SpatialAction.ProposeCopilotPlan(answer.computedProposal!!, answer.caseSpec!!, answer.caseOverrides))
    }

    private fun SpatialSpecState.gaps() = pendingProposal!!.findings.map { it.measuredGapMm }
    private fun places(state: SpatialSpecState) = EffectiveGeometry.caseForState(state).parts.associate { it.partId to it.centerMeters }
    private fun proposed(state: SpatialSpecState) = state.pendingProposal!!.caseSpec!!.parts.associate { it.partId to it.centerMeters }

    private fun afterGemini(): SpatialSpecState {
        val plan = AiTestFixtures.case("REC-1", source = AiSource.LIVE)
        val start = SpatialSpecState()
        return start.then(AiProposalBuilder.build(start, plan.exchange, plan.request, AiTestFixtures.verified(plan)))
            .then(SpatialAction.ConfirmCopilotProposal)
    }

    /** Every way a plan comes on the table. */
    private val layouts = mapOf(
        "Rev A" to SpatialSpecState(),
        "Rev A on the living-room table" to G4Fixtures.livingSeated(),
        "Rev A on the small table" to G4Fixtures.bedroomSeated(),
        "Rev B" to SpatialSpecState().then(SpatialAction.ToggleDesignVariant),
        "Rev A, moved by hand" to SpatialSpecState().then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0f)),
        "Gemini" to afterGemini(),
        "Gemini, then by hand" to afterGemini().then(SpatialAction.ManuallyMoveAvionics(0.006f, 0f)),
        "ALPHA" to SpatialSpecState().ask("diagnose case ALPHA").then(SpatialAction.ConfirmCopilotProposal)
    )

    @Test
    fun theStepButtonsStartFromThePlanOnTheTable() {
        for ((name, state) in layouts) {
            val stepped = state.ask(OfflineLayoutPrompts.step(state, opticsMm = 1))
            for ((part, place) in places(state)) {
                val expected = if (part == PartId.LIDAR_DOME) place.y + 0.001f else place.y
                assertEquals("$name, $part x", place.x, proposed(stepped).getValue(part).x, 0.00006f)
                assertEquals("$name, $part y", expected, proposed(stepped).getValue(part).y, 0.00006f)
            }
            // A second press goes on from the plan that is proposed.
            val again = stepped.ask(OfflineLayoutPrompts.step(stepped, opticsMm = 1))
            assertEquals("$name, twice", places(state).getValue(PartId.LIDAR_DOME).y + 0.002f, proposed(again).getValue(PartId.LIDAR_DOME).y, 0.00012f)
            assertEquals("$name, twice", places(state).getValue(PartId.AVIONICS_BAY).x, proposed(again).getValue(PartId.AVIONICS_BAY).x, 0.00012f)
        }
        val rule = SpatialSpecState().let { it.ask(OfflineLayoutPrompts.step(it, rule1Mm = 1)) }.pendingProposal!!
        assertEquals(listOf(31f, 25f), rule.findings.map { it.requiredMm })
        assertEquals(19.5f, rule.findings.first().measuredGapMm, 0.01f)
    }

    /** With a fourth button in its row, « +5 mm TEST » was cut to « +5 mm ». */
    @Test
    fun thisLayoutHasItsOwnRowAboveTheThreeCases() {
        val drawer = listOf("src/main/java", "app/src/main/java").map { java.io.File("$it/com/yannabadie/spatialspeccopilot/content/SpatialPanels.kt") }
            .first { it.isFile }.readText().substringAfter("COMPUTED DIAGNOSIS CASES (OFFLINE RULE-BASED)")
        val row = drawer.substringAfter("Row(").substringBefore("Row(")
        assertEquals(listOf("ALPHA", "BETA", "+5 mm TEST"), Regex("Text\\(text = \"([^\"]+)\"").findAll(row).map { it.groupValues[1] }.toList())
        assertTrue("first of all", "\"This layout\"" in drawer.substringBefore("Row("))
    }

    @Test
    fun thisLayoutMeasuresThePlanOnTheTableAndMovesNothing() {
        for ((name, state) in layouts) {
            val asked = state.ask(OfflineLayoutPrompts.THIS_LAYOUT)
            assertEquals(name, places(state), proposed(asked))
            assertEquals(name, state.liveClearances.avnCore.marginMm + 30f, asked.gaps()[0], 0.01f)
            assertEquals(name, state.liveClearances.optAvn.marginMm + 25f, asked.gaps()[1], 0.01f)
            val applied = asked.then(SpatialAction.ConfirmCopilotProposal)
            assertEquals("$name: applied", places(state), places(applied))
            assertEquals("$name: the plan keeps its name", ActiveLayoutPolicy.describe(state), ActiveLayoutPolicy.describe(applied))
            assertEquals("$name: and its two gaps", state.liveClearances, applied.liveClearances)
        }
    }

    @Test
    fun aTargetLeftInThePlanIsNotSolvedAndValuesStillMakeACustomCase() {
        val solved = SpatialSpecState().ask("diagnose case CUSTOM avn_dx_mm=-200 opt_y_mm=200 target_margin_mm=5").then(SpatialAction.ConfirmCopilotProposal)
        assertEquals(5f, solved.activeGeometryCase!!.targetMarginMm)
        assertEquals(null, solved.ask(OfflineLayoutPrompts.THIS_LAYOUT).pendingProposal!!.targetMarginMm)
        assertEquals("CUSTOM", SpatialSpecState().ask("diagnose layout avn_dx_mm=-150").pendingProposal!!.caseId)
    }

    @Test
    fun onTheSmallTableTheWorstPairOfTheUntouchedPlanStaysAndFits() {
        val seated = G4Fixtures.bedroomSeated()
        assertEquals(0.318f, seated.detectedSurface.widthMeters, 0.001f)
        val asked = seated.ask(OfflineLayoutPrompts.THIS_LAYOUT)
        assertEquals(listOf(19.5f, 5.0f), asked.gaps().map { Math.round(it * 10f) / 10f })
        val applied = asked.then(SpatialAction.ConfirmCopilotProposal)
        assertEquals(setOf(PartId.LIDAR_DOME, PartId.AVIONICS_BAY), applied.isolatedPartIds.toSet())
        assertEquals("0.65x", applied.formattedScale)
        assertTrue("the pair fits on 32 cm", TableFitPlanner.fitsAt(applied))
        assertFalse("the whole module did not", TableFitPlanner.fitsAt(seated))
        assertEquals("the worst gap of the plan is the one shown", -20.0f, applied.liveClearances.optAvn.marginMm, 0.01f)
    }

    // GPT's review of 26 December, point 2.
    @Test
    fun explodingAnApprovedPlanKeepsItsGeometry() {
        val start = afterGemini()
        val answer = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(start, "Explode assembly to 80% and inspect berthing collar"))
        val exploded = start.then(answer.toExecutableAction())
        assertEquals(places(start), places(exploded))
        assertEquals(start.liveClearances, exploded.liveClearances)
    }

    // GPT's review of 26 December, point 3.
    @Test
    fun betaAfterAnOpticsStepIsStillBeta() {
        val start = SpatialSpecState()
        val custom = start.ask(OfflineLayoutPrompts.step(start, opticsMm = 1)).then(SpatialAction.ConfirmCopilotProposal)
        val beta = custom.ask("diagnose case BETA")
        assertEquals("BETA", beta.pendingProposal!!.caseId)
        assertEquals(34.5f, beta.gaps()[0], 0.01f)
        assertEquals(-13f, beta.gaps()[1], 0.01f)
    }

    // GPT's review of 26 December, point 5.
    @Test
    fun closingAnImpossibleCaseDidNotRunTheAudit() {
        val closed = SpatialSpecState().ask("diagnose case ALPHA target +5 mm").then(SpatialAction.DismissCopilotProposal)
        assertFalse(closed.intentLog.first().scenarioId == CopilotScenarioId.FULL_CLEARANCE_AUDIT)
    }

    // GPT's review of 26 December, point 11.
    @Test
    fun aFeasibleSolutionAppliesTheGeometryItMeasured() {
        val proposed = SpatialSpecState().ask("diagnose case CUSTOM avn_dx_mm=-166 opt_y_mm=181 target_margin_mm=5")
        val applied = proposed.then(SpatialAction.ConfirmCopilotProposal)
        assertEquals(proposed.gaps()[0], applied.liveClearances.avnCore.measuredGapMm, 0.01f)
        assertEquals(proposed.gaps()[1], applied.liveClearances.optAvn.measuredGapMm, 0.01f)
        assertTrue(applied.liveClearances.avnCore.marginMm >= 4.99f)
        assertTrue(applied.liveClearances.optAvn.marginMm >= 4.99f)
    }

    // GPT's review of 26 December, point 12.
    @Test
    fun missingHeadPoseDisablesTheDistanceCheckAtSnap() {
        val table = AiTestFixtures.table(cx = 0f, cz = -3f)
        val result = SpatialSpecState(surfaceViewerPoseAvailable = false).then(SpatialAction.SnapToSurface(table))
        assertTrue(result.isNativeSurfaceDetected)
    }

    // GPT's review of 26 December, point 1.
    @Test
    fun switchingRevisionRestoresTheCurrentVerdict() {
        val exported = G4Fixtures.livingSeated().then(SpatialAction.ToggleDesignVariant).then(SpatialAction.RequestSignOffExport)
        val a = exported.then(SpatialAction.ToggleDesignVariant)
        assertFalse(a.showSignOffCard)
        assertTrue(SceneVerdictPolicy.evaluate(a).visible)
    }

    // GPT's review of 26 December, point 9.
    @Test
    fun isolationVerdictCountsThePartsLeftByTheCut() {
        val cut = G4Fixtures.bedroomSeated().ask("diagnose case ALPHA").then(SpatialAction.ConfirmCopilotProposal)
            .then(SpatialAction.SetSectionCut(true, SectionAxis.X_LATERAL, 0.5f))
        assertEquals(1, cut.renderedVisiblePartIds.size)
        assertTrue(SceneVerdictPolicy.evaluate(cut).primary.contains("the part in worst conflict"))
    }
}
