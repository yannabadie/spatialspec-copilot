package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.content.constraintTitle
import com.yannabadie.spatialspeccopilot.content.pinReadingText
import com.yannabadie.spatialspeccopilot.content.tableLines
import com.yannabadie.spatialspeccopilot.content.tooBigForThisTable
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What a person can read on the panels, taken from the source: no key of the simulator, no name of a test room, no code where the sign
 * already has a name, no refusal of a change that nobody asked for.
 */
class OnScreenWordsTest {
    private val sources = listOf(
        "content/SpatialPanels.kt", "content/AiCopilotCard.kt", "content/AiCardText.kt", "content/HomeStage.kt",
        "model/ActiveLayoutPolicy.kt", "model/SceneVerdictPolicy.kt", "model/SpatialSpecState.kt",
        "scene/SceneSurfacePlacement.kt", "copilot/OfflineDeterministicCopilotClient.kt"
    )

    private val puzzling = listOf(
        "livingroom_day", "bedroom_day", "museum_day", "step back with", "auto-hide", " Adv\"", " Adv)", "AVN↔", "↔AVN",
        "Cyan slice", "Free prompt", "change refused\"", "· REFUSED\"", "Parts} PASS",
        // One gap, one name: the part is the LiDAR everywhere else, and 22 readers of 76 asked what « optics gap » was.
        "optics", "Optics", "OPTICS",
        // Words of the source: nobody who saw them on the panels could say what they meant.
        "DSL", "A/B Audit", "Native Surface"
    )

    private fun source(name: String): File =
        listOf("src/main/java", "app/src/main/java").map { File("$it/com/yannabadie/spatialspeccopilot/$name") }.first { it.isFile }

    private fun strings(source: String): List<String> {
        return source(source).readLines().filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
            .flatMap { line -> Regex("\"(?:[^\"\\\\]|\\\\.)*\"").findAll(line).map { it.value } }
    }

    @Test
    fun noWordOnThePanelsNeedsTheSourceToBeUnderstood() {
        val found = sources.flatMap { source ->
            strings(source).filter { text -> puzzling.any { it in text } }.map { "$source: $it" }
        }
        assertEquals(emptyList<String>(), found)
    }

    /**
     * Everything the panels, the pins, the sign, the sheet and the card of an answer take from [state]. The sentence a person typed and the
     * words Gemini wrote are theirs.
     */
    private fun everythingRead(state: SpatialSpecState): List<String> {
        val sign = SceneVerdictPolicy.evaluate(state)
        val part = state.selectedPart
        val open = state.pendingProposal
        val sheet = state.lastSignOffBrief
        return listOfNotNull(
            state.copilotHeadline, state.copilotAdvisory, state.surfaceBadgeLabel, state.surfaceGuidanceText,
            state.surfaceLowTableHint, state.tableFitRefusalMessage, state.designVariant.badgeLabel, part.name, part.subsystem, part.alloy,
            sign.primary, sign.secondary, sheet?.partsOnScreen, sheet?.activeMarginSummary, sheet?.activeLayoutLabel,
            open?.takeIf { it.ai == null }?.rationale, open?.infeasibleReason, open?.roomPlan?.summaryLine
        ) + with(tableLines(state)) { listOfNotNull(found, limit, reason) } + sign.gaps.map { it.text } + state.recentActions + state.measurementPins.map(::pinReadingText) +
            part.constraints.flatMap { listOf(constraintTitle(it), it.note) } +
            state.intentLog.flatMap { listOfNotNull(it.dslSummary, it.findingsSummary) } +
            open?.let { with(AiCardText) { understoodLines(it) + proposedMoveLines(it) + geometryCheckLines(it) + refusalLines(it) } }.orEmpty().map { it.text }
    }

    /** « HV Harness Bend Radius », « FOV baffle », « bend radius »: more names for the two gaps that the sign calls cable gap and LiDAR gap. */
    @Test
    fun eachOfTheTwoGapsHasOneName() {
        val otherNames = Regex("""harness|\bbend|baffle|\bfov\b|optics|optical (?!white|coating|rendezvous)""", RegexOption.IGNORE_CASE)
        val rows = OfflineGeometryCopilotClient().presetScenarios.map { it.shownSentence }
        val read = visited.flatMap(::everythingRead).toSortedSet() + rows
        assertEquals("", read.filter(otherNames::containsMatchIn).joinToString("\n"))
        // What no state shows is still written there. The planner alone keeps the old names, to understand them.
        val written = (sources - "copilot/OfflineDeterministicCopilotClient.kt").flatMap(::strings)
        assertEquals("", written.filter(otherNames::containsMatchIn).joinToString("\n"))
        assertFalse("naturalLanguagePrompt" in source("content/SpatialPanels.kt").readText())

        val opening = SpatialSpecState()
        val pressed = SpatialSpecReducer.reduce(opening, SpatialAction.SelectPart(PartId.LIDAR_DOME))
        assertEquals(listOf("Cable gap (19.5/30 mm)", "LiDAR gap (5.0/25 mm)"), opening.measurementPins.map(::pinReadingText))
        assertEquals("LiDAR gap: 5.0 mm, needs 25. Measured between the two parts, where they stand now.", pressed.copilotAdvisory)
        // In Rev B both are wide: the tightest clearance is another one, and it keeps the name of the drawing.
        val tightest = listOf(SpatialAction.ToggleDesignVariant, SpatialAction.FocusTightestClearance).fold(opening, SpatialSpecReducer::reduce)
        assertEquals("RCS Plume Impingement Keep-Out", tightest.copilotAdvisory.substringBefore(":"))
    }

    /**
     * The card under the buttons changes with every gesture. It wrote « collar seated flush on PICO-MESH-535C2144 (…, source=MESH_ANCHOR) »
     * where a person sees a table.
     */
    @Test
    fun theSummaryCardUsesNoNameOfTheSource() {
        val ofTheSource = Regex("""[A-Z]{2,}_[A-Z]|PICO-|REFERENCE-CAD|\bINT-|\w=\S|->|AABB|\bNL\b|\d\.\d{4,}|\[[A-Z]""")
        // A computed plan writes its calculation out, formula included, for those who want to check it.
        val calculations = visited.mapNotNull { it.pendingProposal?.rationale }.toSet()
        val read = visited.flatMap { listOf(it.copilotHeadline, it.copilotAdvisory) }.toSortedSet() - calculations
        assertEquals("", read.filter { ofTheSource.containsMatchIn(it) }.joinToString("\n"))
    }

    /** What the same card says instead, after the buttons and the gestures of a short visit. */
    @Test
    fun theSummaryCardSaysWhatJustHappened() {
        val seated = SpatialSpecReducer.reduce(SpatialSpecState(), SpatialAction.SnapToSurface(G4Fixtures.realLiving()))
        fun said(state: SpatialSpecState) = state.copilotHeadline + " | " + state.copilotAdvisory
        assertEquals("Ready · works without a network", SpatialSpecState().copilotHeadline)
        assertEquals("Seated on your table | Your table measures 1.56 × 0.93 m, 0.54 m high.", said(seated))
        val visit = listOf(
            SpatialAction.SelectPart(PartId.THERMAL_RADIATOR) to
                "Radiator selected · all clear | RCS Plume Impingement Keep-Out: 54.0 mm, needs 50. Radiator optical coating outside thruster cone.",
            SpatialAction.SelectPart(PartId.AVIONICS_BAY) to
                "Avionics selected · gap too small | Cable gap: 19.5 mm, needs 30. Measured between the two parts, where they stand now.",
            SpatialAction.SetExplodeFactor(0.45f) to "Exploded view · 45% | The parts move apart. The gaps stay those of the closed module.",
            SpatialAction.SetExplodeFactor(0f) to "Parts together · 0% | The parts are back in their places.",
            SpatialAction.SetClearanceZones(true) to "3D Clearance Envelopes ON · 2 Advisories / 3 Nominal | " +
                "The LiDAR turret has the smallest margin, -20.0 mm. An amber shell marks a part that lacks room.",
            SpatialAction.SetSurfaceOffset(0f, 0f) to "Moved on the table | The module stands in the middle.",
            SpatialAction.TranslateOnSurface(0.06f, -0.08f) to "Moved on the table | The module stands 10 cm from the middle.",
            SpatialAction.ToggleDesignVariant to
                "Rev B · 0 to fix | Outboard -42 mm avionics bracket + +32 mm LiDAR riser collar (0 advisories).",
            SpatialAction.ToggleDesignVariant to
                "Rev A · 2 to fix | Original layout: cable gap 19.5 mm (needs 30) and LiDAR gap 5.0 mm (needs 25).",
            SpatialAction.SetIsolation(listOf(PartId.LIDAR_DOME)) to
                "Shown alone · LiDAR turret | Showing only the part in worst conflict, recentred on the TABLE at true size.",
            SpatialAction.ResetWorkspace to "Back to the start | Rev A, parts together, true size, still on your table.",
            SpatialAction.FloatInStage to "Floating in front of you | Press Snap Surface to put the module back on your table."
        )
        val steps = visit.runningFold(seated) { state, (action, _) -> SpatialSpecReducer.reduce(state, action) }.drop(1)
        assertEquals(visit.joinToString("\n") { it.second }, steps.joinToString("\n", transform = ::said))
        val lost = SpatialSpecReducer.reduce(seated, SpatialAction.SurfaceLost)
        assertEquals("Table lost · press Rescan | The headset no longer sees your table, so the module floats again.", said(lost))
    }

    /** The sheet and the panel that nobody could read: their words, and the file that keeps its own. */
    @Test
    fun theSheetSaysWhereTheModuleStandsAndWhatWasMeasured() {
        val seated = SpatialSpecReducer.reduce(SpatialSpecState(), SpatialAction.SnapToSurface(AiTestFixtures.table()))
        val exporter = EngineeringSignOffExporter { "2026-12-26T06:00:00Z" }
        val brief = exporter.generateBrief(seated)
        val exported = SpatialSpecReducer.reduce(seated, SpatialAction.CompleteSignOffExport(brief))
        assertEquals("On the table", brief.spatialState.surfaceMode.shortLabel)
        assertEquals("Seated on your table", seated.copilotHeadline)
        // The screen says what was measured. It counted the changes of the file, and wrote « 0 steps recorded » under an approved plan.
        assertEquals("Sign-Off Export: REV A 0 of 2 gaps right", exported.recentActions.first())
        // Seating turns the module level and puts it down: two changes.
        val json = exporter.formatPrettyJson(brief)
        assertTrue(json, json.contains("\"mode\": \"DEVICE_SPATIAL_SURFACE\"") && json.contains("\"entryCount\": 2,"))
    }

    /** « REFUSED » and « change refused » stood under a module that had just been placed on a small table. */
    @Test
    fun aTableTooSmallIsNotARefusal() {
        fun seatedOn(width: Float, depth: Float) =
            SpatialSpecReducer.reduce(SpatialSpecState(), SpatialAction.SnapToSurface(AiTestFixtures.table(width = width, depth = depth)))

        val small = seatedOn(0.318f, 0.318f)
        assertEquals("The module is too big for this 0.32 × 0.32 m table", tooBigForThisTable(small))
        val pair = small.copy(isolatedPartIds = listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD))
        assertEquals("This view is too big for this 0.32 × 0.32 m table", tooBigForThisTable(pair))

        // On a table that is large enough, nothing is too big, and a change that would stick out is still refused.
        val desk = seatedOn(0.7f, 0.6f)
        assertNull(tooBigForThisTable(desk))
        val refused = SpatialSpecReducer.reduce(desk, SpatialAction.SetExplodeFactor(1f))
        assertNotNull(refused.tableFitRefusalMessage)
        assertNull(tooBigForThisTable(refused))
    }

    private companion object {
        /** Three ways to arrive, then every kind of action, scenario, sentence and recorded answer, once; then every action again. */
        val visited: List<SpatialSpecState> by lazy {
            val sentences = listOf(
                "explode 80%", "scale 1.2", "isolate the avionics bay", "section cut", "rotate 40", "make it nicer", "diagnose case GAMMA",
                "diagnose case ALPHA", "diagnose case ALPHA target +5 mm", "pins off", "tightest gap", "reset"
            )
            fun reduce(state: SpatialSpecState, action: SpatialAction) = SpatialSpecReducer.reduce(state, action)
            fun answered(state: SpatialSpecState, words: String, scenario: CopilotScenarioId?): SpatialSpecState {
                val answer = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(state, words, scenario))
                return reduce(state, answer.toProposalAction() ?: answer.toExecutableAction())
            }
            fun moved(state: SpatialSpecState) =
                (G4Fixtures.representativeActions(state).map { it.action } + PartId.entries.map(SpatialAction::SelectPart)).map { reduce(state, it) }

            val starts = listOf(SpatialSpecState(), G4Fixtures.livingSeated(), G4Fixtures.bedroomSeated())
            val once = starts.flatMap { start ->
                moved(start) + CopilotScenarioId.entries.map { answered(start, "", it) } + sentences.map { answered(start, it, null) } +
                    listOf("REC-1", "REC-2", "REC-3").map { reduce(start, AiTestFixtures.recorded(it).replay(start)!!) }
            }
            starts + once + once.flatMap { moved(it) + reduce(it, SpatialAction.ConfirmCopilotProposal) }
        }
    }
}
