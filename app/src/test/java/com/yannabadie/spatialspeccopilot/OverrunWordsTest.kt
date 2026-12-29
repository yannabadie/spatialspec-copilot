package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.shortTableFitAlert
import com.yannabadie.spatialspeccopilot.content.shortTableFitRefusal
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlin.math.abs

/**
 * The app keeps 5 cm free at the edge of a table and measures an overrun from the line drawn there, the usable edge. The sign wrote
 * « 11 cm past the table contour » over a view that would run 6 cm past the table.
 */
class OverrunWordsTest {
    private val exporter = EngineeringSignOffExporter { "2026-12-26T12:00:00Z" }

    private fun reduce(state: SpatialSpecState, vararg actions: SpatialAction) = actions.fold(state, SpatialSpecReducer::reduce)

    private fun seatedOn(width: Float, depth: Float, contour: Boolean): SpatialSpecState {
        val table = G3Fixtures.table(width, depth, cx = 0f, cz = -2f, contour = contour)
        return reduce(G3Fixtures.seated(table), SpatialAction.SnapToSurface(table))
    }

    private fun enlarged(state: SpatialSpecState) = reduce(state, *Array(4) { SpatialAction.ScaleAssemblyBy(1.14f) })

    /** Tables of several sizes, true size and enlarged, each with a refused opening and with every computed case open and applied. */
    private val states: List<SpatialSpecState> by lazy {
        val seats = listOf(0.2f to 0.2f, 0.32f to 0.32f, 0.65f to 0.5f, 0.8f to 0.8f, 1f to 1f, 1.56f to 0.93f)
            .flatMap { (width, depth) -> listOf(true, false).map { seatedOn(width, depth, it) } }
        (seats + seats.map(::enlarged)).flatMap { start ->
            val open = listOf("diagnose case LAYOUT", "diagnose case ALPHA", "diagnose case BETA").map { G3Fixtures.proposeAlpha(start, it) }
            listOf(start, reduce(start, SpatialAction.SetExplodeFactor(1f)), reduce(start, SpatialAction.SetAssemblyScale(1.65f))) +
                open + open.map { reduce(it, SpatialAction.ConfirmCopilotProposal) }
        }
    }

    /** What the sign, the cards, the bar, the inspector and the exported file say of the table in [state]. */
    private fun aboutTheTable(state: SpatialSpecState): List<String> {
        val sign = SceneVerdictPolicy.evaluate(state)
        return listOfNotNull(
            sign.primary, sign.secondary, state.copilotHeadline, state.copilotAdvisory, state.pendingProposal?.rationale,
            state.pendingProposal?.infeasibleReason, state.pendingProposal?.roomPlan?.summaryLine, state.lastAppliedRoomPlan?.summaryLine,
            state.tableFitRefusalMessage, state.tableFitRefusalMessage?.let(::shortTableFitRefusal), state.tableFitRefusalMessage?.let(::shortTableFitAlert),
            state.tableFit?.takeUnless { it.fits }?.let { shortTableFitRefusal(it.recommendation) }
        ) + exporter.formatPrettyJson(exporter.generateBrief(state)).lines().filter { "\": \"" in it }
    }

    @Test
    fun everyOverrunIsSaidFromTheUsableEdge() {
        val gives = Regex("""past the|overrun|overran|exceed|overflow|too close""", RegexOption.IGNORE_CASE)
        val aLength = Regex("""\d(?:\.\d+)? (?:cm|mm|m)\b""")
        val read = states.flatMap(::aboutTheTable).toSortedSet().filter { gives.containsMatchIn(it) && aLength.containsMatchIn(it) }
        assertTrue("only ${read.size} sentences with an overrun", read.size > 20)
        // « … exceed the real TABLE contour inset by 50 mm » names the line as well.
        assertEquals("", read.filterNot { "usable" in it || "inset by 50 mm" in it }.joinToString("\n"))
    }

    /** Square tables without a contour: where they end is plain arithmetic. */
    @Test
    fun theNumberStartsAtTheLineDrawnFiveCentimetresInsideTheEdge() {
        val cut = (90..125).map { cm -> cm / 100f }.mapNotNull { side ->
            val state = enlarged(seatedOn(side, side, contour = false))
            state.lastAppliedRoomPlan?.takeIf { it.viewMode == RoomPlanViewMode.SECTION }?.let { plan ->
                val opened = TableFitPlanner.projectedFootprint(state, plan.requestedExplodeFraction, state.assemblyScale)
                val furthest = opened.corners.maxOf { (x, z) ->
                    maxOf(abs(x + state.effectiveSurfaceOffsetXMeters), abs(z + state.effectiveSurfaceOffsetZMeters))
                }
                val pastTheTableCm = (furthest - side / 2f) * 100f
                val fromTheLine = pastTheTableCm + 5f
                val number = String.format(Locale.US, if (fromTheLine < 1f) "%.1f" else "%.0f", fromTheLine)
                assertTrue(plan.summaryLine, plan.summaryLine.endsWith("62% exploded preview · $number cm past the usable edge → schematic section cut"))
                pastTheTableCm
            }
        }
        assertTrue("only ${cut.size} tables where the open view passes the line", cut.size >= 20)
        // On some of them the view stays on the table: « past the table » was wrong, not only five centimetres too much.
        assertTrue("$cut", cut.any { it < 0f } && cut.any { it > 1f })
    }

    /** What the bar and the inspector say after a refusal, with the number of the refusal, and without one when it is under a centimetre. */
    @Test
    fun theShortFormsKeepTheNumber() {
        fun both(message: String) = listOf(shortTableFitAlert(message), shortTableFitRefusal(message))
        fun expected(words: String) = listOf(words, "$words — reduce scale/explode")
        val contour = "OVERFLOW REFUSED: 0.94 x 0.80 m footprint corners exceed the real TABLE contour inset by 50 mm (overrun +0.11 m). Max scale 0.90x."
        val rectangle = "OVERFLOW REFUSED: 1.21 x 0.95 m footprint exceeds usable 0.90 x 0.90 m TABLE by +0.31 m X / +0.05 m Z; at current offset +0.00 X / +0.00 Z m."
        assertEquals(expected("11 cm past the usable edge"), both(contour))
        assertEquals(expected("31 cm past the usable edge"), both(rectangle))
        assertEquals(expected("31 cm past the usable edge"), both(rectangle.replace("+0.05 m Z", "0.00 mm Z")))
        assertEquals(expected("past the usable edge"), both(contour.replace("+0.11 m", "4.20 mm")))
        // A refusal that is not about an overrun keeps its own words.
        for (other in listOf(
            "SLIDE REFUSED · not seated on the native TABLE — snap to surface first.",
            "TABLE TRANSLATION LOCKED · isolation active — the conflicting part is recentred on the TABLE.",
            "COMPUTED PLAN REFUSED · the final state no longer fits the measured table — rerun the diagnosis."
        )) assertEquals(listOf(other, other), both(other))
    }

    /** No sentence of the source measures from the edge of the table itself, on the panels that no test of a state can read either. */
    @Test
    fun noTextOfTheSourceMeasuresFromTheTableItself() {
        val root = listOf("src/main/java", "app/src/main/java").map(::File).first { it.isDirectory }
        val wrong = listOf(
            "past the table", "past the contour", "past the X", "past the Z", "X edge", "Z edge", "contour overrun", "exceeds contour",
            "exceeds table edge", "edge overflow", "OVERRUN\"", " X / +%"
        )
        val found = root.walk().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") || it.trimStart().startsWith("/*") }
                .flatMap { line -> Regex("\"(?:[^\"\\\\]|\\\\.)*\"").findAll(line).map { it.value } }
                .filter { text -> wrong.any { it in text } }.map { "${file.name}: $it" }
        }
        assertEquals("", found.joinToString("\n"))
    }

    @Test
    fun theAutomaticCutNamesTheUsableEdgeToo() {
        val enlargedMuseum = enlarged(seatedOn(0.9965f, 0.9965f, true))
        val scaledExploded = reduce(
            seatedOn(0.70f, 0.70f, false),
            SpatialAction.SetExplodeFactor(0.3f),
            SpatialAction.ScaleAssemblyBy(1.14f)
        )
        for (state in listOf(enlargedMuseum, scaledExploded)) {
            assertEquals(RoomPlanViewMode.SECTION, state.lastAppliedRoomPlan?.viewMode)
            assertTrue(state.copilotAdvisory, "past the usable edge" in state.copilotAdvisory)
            assertTrue(state.copilotAdvisory, "overran" !in state.copilotAdvisory.lowercase())
        }
    }
}
