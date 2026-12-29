package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.DragPolicy
import com.yannabadie.spatialspeccopilot.content.DragReleaseGuard
import com.yannabadie.spatialspeccopilot.content.DragStep
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A pull counts from where the hand closed. Each of its steps used to start from the place shown: pulled slowly, the model never left the
 * magnet of the centre, and what a hand had asked past an edge was lost.
 */
class WholeGestureTest {
    private val hand = SpatialInputModality.GAZE_PINCH
    private val stepsOfOnePull = listOf(1, 2, 10, 50)

    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private fun SpatialSpecState.slid(x: Float, z: Float, steps: Int = 1, drag: Int = 1) =
        (1..steps).fold(this) { state, _ -> state.then(SpatialAction.TranslateOnSurface(x / steps, z / steps, hand, drag)) }
    private fun SpatialSpecState.pulledBay(x: Float, y: Float, steps: Int = 1, drag: Int = 1) =
        (1..steps).fold(this) { state, _ -> state.then(SpatialAction.ManuallyMoveAvionics(x / steps, y / steps, hand, drag)) }

    private val SpatialSpecState.place get() = surfaceOffsetXMeters to surfaceOffsetZMeters
    private val SpatialSpecState.bay get() = manualAvionicsOffsetXMeters to manualAvionicsOffsetYMeters
    private fun assertSame(what: String, expected: Pair<Float, Float>, actual: Pair<Float, Float>, tolerance: Float = 0.00001f) =
        assertTrue("$what: $expected, $actual", hypot(expected.first - actual.first, expected.second - actual.second) <= tolerance)

    /** The oval table of the living room, a round one, a small one, a rectangle without an outline, the reference table. */
    private val tables: Map<String, SpatialSpecState> = mapOf(
        "oval table" to G4Fixtures.livingSeated(),
        "round table" to AiTestFixtures.seatedState(AiTestFixtures.roundTable(1.0f, "ROUND")),
        "small table" to AiTestFixtures.seatedState(AiTestFixtures.table(width = 0.60f, depth = 0.55f)),
        "table without outline" to AiTestFixtures.seatedState(AiTestFixtures.table(contour = false)),
        "reference table" to SpatialSpecState().then(SpatialAction.SnapToSurface())
    )

    private fun views(state: SpatialSpecState) = mapOf(
        "as seated" to state,
        "at the centre" to state.then(SpatialAction.SetSurfaceOffset(0f, 0f)),
        "turned, open" to state.then(SpatialAction.SetSurfaceOffset(0f, 0f)).then(SpatialAction.SetTurntableYaw(35f)).then(SpatialAction.SetExplodeFactor(0.12f)),
        "at the edge" to state.then(SpatialAction.SetSurfaceOffset(0f, 0f)).slid(0.9f, 0.1f, drag = 7)
    )

    /** Every pull of the grid: twelve ways round the table, from inside the magnet to far past the edge. */
    private fun pulls(vararg lengths: Float): List<Pair<Float, Float>> = lengths.flatMap { length ->
        (0 until 360 step 30).map { Math.toRadians(it + 7.0) }.map { (length * cos(it)).toFloat() to (length * sin(it)).toFloat() }
    }

    @Test
    fun theSameWayGivesTheSamePlaceInOneStepOrInFifty() {
        for ((table, seated) in tables) for ((view, start) in views(seated)) {
            assertTrue("$table, $view", start.isSurfaceLocked && TableFitPlanner.fitsAt(start))
            for ((x, z) in pulls(0.012f, 0.031f, 0.034f, 0.08f, 0.25f, 0.7f)) {
                val what = "$table, $view, a pull of (${x * 1000f}, ${z * 1000f}) mm"
                val places = stepsOfOnePull.map { start.slid(x, z, it).place }
                for ((steps, place) in stepsOfOnePull.zip(places)) assertSame("$what in $steps steps", places.first(), place)
            }
        }
    }

    /** The magnet first, then the place itself, then the edge: nothing else decides where a pull ends. */
    @Test
    fun theModelIsUnderTheHandOrAsNearAsTheTableAllows() {
        val seen = mutableMapOf<String, Int>()
        for ((table, seated) in tables) for ((view, start) in views(seated)) {
            for ((x, z) in pulls(0.02f, 0.05f, 0.12f, 0.3f, 0.7f)) {
                val what = "$table, $view, a pull of (${x * 1000f}, ${z * 1000f}) mm"
                val asked = start.surfaceOffsetXMeters + x to start.surfaceOffsetZMeters + z
                val end = start.slid(x, z, steps = 10)
                val there = start.copy(surfaceOffsetXMeters = asked.first, surfaceOffsetZMeters = asked.second)
                val case = when {
                    hypot(asked.first, asked.second) <= SceneSurfaceCatalog.MAGNETIC_SNAP_RADIUS_M -> {
                        assertEquals(what, 0f to 0f, end.place)
                        assertTrue(what, end.surfaceSnappedToCenter)
                        "magnet"
                    }
                    !start.isNativeSurfaceDetected -> {
                        val x240 = SceneSurfaceCatalog.MAX_SURFACE_OFFSET_X_M
                        val z160 = SceneSurfaceCatalog.MAX_SURFACE_OFFSET_Z_M
                        assertSame(what, asked.first.coerceIn(-x240, x240) to asked.second.coerceIn(-z160, z160), end.place)
                        "reference table"
                    }
                    TableFitPlanner.fitsAt(there) -> {
                        assertSame(what, asked, end.place, tolerance = 0.0005f)
                        assertNull("$what: nothing was refused", end.tableFitRefusalMessage)
                        "on the table"
                    }
                    else -> {
                        assertTrue("$what: still on the table", TableFitPlanner.fitsAt(end))
                        val out = hypot(end.surfaceOffsetXMeters, end.surfaceOffsetZMeters)
                        val farther = end.copy(
                            surfaceOffsetXMeters = end.surfaceOffsetXMeters * (1f + 0.003f / out),
                            surfaceOffsetZMeters = end.surfaceOffsetZMeters * (1f + 0.003f / out)
                        )
                        assertTrue("$what: at its edge, ${end.place}", !TableFitPlanner.fitsAt(farther))
                        assertNotNull("$what: the outline turns red", end.tableFitRefusalMessage)
                        assertTrue(end.tableFitRefusalMessage!!, "previous offset kept" !in end.tableFitRefusalMessage!!)
                        "edge"
                    }
                }
                seen.merge(case, 1, Int::plus)
            }
        }
        assertTrue("$seen", seen.size == 4 && seen.values.all { it > 40 })
    }

    @Test
    fun aHandThatComesBackFindsTheModelUnderIt() {
        for ((table, seated) in tables) for ((view, start) in views(seated)) for ((x, z) in pulls(0.06f, 0.8f)) {
            val direct = start.slid(0.05f, -0.03f)
            val detour = start.slid(x, z, steps = 8).slid(-x, -z, steps = 5).slid(0.05f, -0.03f, steps = 2)
            assertSame("$table, $view, by (${x * 1000f}, ${z * 1000f}) mm", direct.place, detour.place)
            assertEquals("$table, $view: the outline follows", direct.tableFitRefusalMessage, detour.tableFitRefusalMessage)
        }
    }

    @Test
    fun aHandThatGoesAlongTheEdgeTakesTheModelWithIt() {
        for ((table, seated) in tables) {
            val centre = views(seated).getValue("at the centre")
            for (way in listOf(1f, -1f)) {
                val edge = centre.slid(0.9f * way, 0f, steps = 20, drag = 1)
                for ((hand, start) in mapOf("the same hand" to 1, "the next hand, a little outwards" to 2)) {
                    val along = edge.slid(0.01f * way, 0.10f, steps = 10, drag = start)
                    assertTrue("$table, $hand: ${edge.place}, ${along.place}", along.place.second - edge.place.second > 0.02f)
                    assertTrue("$table, $hand: ${edge.place}, ${along.place}", TableFitPlanner.fitsAt(along))
                }
            }
        }
    }

    /** Too big for its table, alone in the middle of it, or in the air: the model does not slide, in one step or in fifty. */
    @Test
    fun whatCannotSlideStaysWhereItIs() {
        val locked = mapOf(
            "too big for the table" to G4Fixtures.bedroomSeated(),
            "a part alone" to tables.getValue("oval table").then(SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY))),
            "in the air" to SpatialSpecState()
        )
        for ((name, start) in locked) for (steps in stepsOfOnePull) {
            val end = start.slid(0.06f, 0.02f, steps)
            assertEquals("$name, in $steps steps", start.place, end.place)
            assertNotNull("$name, in $steps steps", end.tableFitRefusalMessage)
        }
        for ((x, y) in pulls(0.01f, 0.03f, 0.08f)) {
            val ends = stepsOfOnePull.map { locked.getValue("too big for the table").pulledBay(x, y, it).bay }
            for (end in ends) assertSame("the bay on the small table, a pull of ($x, $y)", ends.first(), end)
        }
    }

    /** With the bay far out, a narrow table takes the model beside its centre only: the magnet brings it as near as it may. */
    @Test
    fun theMagnetNeverTakesTheModelOffANarrowTable() {
        val table = AiTestFixtures.table(width = 0.44f, depth = 0.55f, contour = false)
        val centre = AiTestFixtures.seatedState(table).copy(manualAvionicsOffsetXMeters = 0.09f)
        val beside = centre.copy(surfaceOffsetXMeters = -0.0073f, surfaceOffsetZMeters = 0.0265f, surfaceSnappedToCenter = false)
        assertTrue(!TableFitPlanner.fitsAt(centre) && TableFitPlanner.fitsAt(beside))
        val ends = stepsOfOnePull.map { beside.slid(0.002f, -0.003f, it) }
        for (end in ends) {
            assertTrue("${end.place}", TableFitPlanner.fitsAt(end) && !end.surfaceSnappedToCenter)
            assertSame("the same place", ends.first().place, end.place)
        }
    }

    @Test
    fun theNextHandStartsFromThePlaceShown() {
        for ((table, seated) in tables) {
            val centre = views(seated).getValue("at the centre")
            assertEquals("$table: two pulls of 2 cm", 0f to 0f, centre.slid(0.02f, 0f, steps = 4, drag = 1).slid(0.02f, 0f, steps = 4, drag = 2).place)
            assertSame("$table: one pull of 4 cm", 0.04f to 0f, centre.slid(0.02f, 0f, steps = 4).slid(0.02f, 0f, steps = 4).place)
            val edge = centre.slid(0.9f, 0f, steps = 20, drag = 1)
            assertSame("$table: the next hand has nothing to catch up", edge.place.first - 0.01f to edge.place.second, edge.slid(-0.01f, 0f, steps = 5, drag = 2).place)
        }
    }

    /** `Snap (0,0)`, another table, a typed place: what moves the model during a pull is what the rest of the pull starts from. */
    @Test
    fun whatMovesTheModelDuringAPullStartsItAgain() {
        for ((table, seated) in tables) {
            val centre = views(seated).getValue("at the centre")
            val snapped = centre.slid(0.1f, 0f, steps = 5).then(SpatialAction.SetSurfaceOffset(0f, 0f))
            assertEquals("$table, Snap (0,0), then 2 cm", 0f to 0f, snapped.slid(0.02f, 0f, steps = 5).place)
            assertSame("$table, Snap (0,0), then 5 cm", 0.05f to 0f, snapped.slid(0.05f, 0f, steps = 5).place)
        }
        val bay = tables.getValue("oval table").pulledBay(-0.02f, 0f, steps = 5).then(SpatialAction.ResetWorkspace)
        assertSame("reset", -0.01f to 0f, bay.pulledBay(-0.01f, 0f, steps = 5).bay)
    }

    /** The other hand presses `Scale -`, a sentence turns the model: the pull goes on from the place shown, as a new one would. */
    @Test
    fun whateverElseChangesTheModelStartsThePullAgain() {
        val others: Map<String, (SpatialSpecState) -> SpatialAction> = mapOf(
            "smaller" to { _ -> SpatialAction.SetAssemblyScale(0.8f) },
            "larger" to { _ -> SpatialAction.SetAssemblyScale(1.1f) },
            "open" to { s -> SpatialAction.SetExplodeFactor(s.explodeFactor + 0.05f) },
            "turned" to { _ -> SpatialAction.RotateTurntable(15f) },
            "cut" to { _ -> SpatialAction.SetSectionCut(true) },
            "the other revision" to { _ -> SpatialAction.ToggleDesignVariant },
            "a part alone" to { _ -> SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY)) },
            "another table" to { _ -> SpatialAction.SnapToSurface(AiTestFixtures.table(width = 1.1f, depth = 0.8f, id = "OTHER")) }
        )
        fun view(state: SpatialSpecState) = with(state) {
            listOf(assemblyScale, explodeFactor, turntableYawDeg, sectionCutEnabled, designVariant, isolatedPartIds, detectedSurface.surfaceId)
        }
        val seen = mutableMapOf<String, Int>()
        for ((table, seated) in tables) for ((other, action) in others) for ((x, z) in pulls(0.02f, 0.3f)) {
            val centre = views(seated).getValue("at the centre")
            for ((what, pulled) in mapOf("the model" to centre.slid(x, z, steps = 5), "the bay" to centre.pulledBay(x, z, steps = 5))) {
                val changed = pulled.then(action(pulled))
                // Refused at this place, it changed nothing.
                if (view(changed) == view(pulled)) continue
                seen.merge("$other, $what", 1, Int::plus)
                for (more in listOf(-0.05f, 0.05f, 0.6f)) {
                    fun goesOn(drag: Int) = if (what == "the bay") changed.pulledBay(x * more, z * more, drag = drag).bay else changed.slid(x * more, z * more, drag = drag).place
                    assertSame("$table, $other after a pull of (${x * 1000f}, ${z * 1000f}) mm, $what, $more", goesOn(drag = 2), goesOn(drag = 1))
                }
            }
        }
        assertTrue("$seen", seen.size == 2 * others.size && seen.values.all { it > 10 })
    }

    /** Looking, choosing a part, showing the gaps: the pull goes on. */
    @Test
    fun whatLeavesTheModelAloneLeavesThePull() {
        for ((table, seated) in tables) for (other in listOf(
            SpatialAction.UpdateViewerPose(0.4f, 0.2f, true, 12f), SpatialAction.SelectPart(PartId.LIDAR_DOME), SpatialAction.SetClearanceZones(true)
        )) {
            val centre = views(seated).getValue("at the centre")
            assertSame("$table, $other", centre.slid(0.04f, 0f).place, centre.slid(0.02f, 0f, steps = 5).then(other).slid(0.02f, 0f, steps = 5).place)
            assertSame("$table, $other", 0.03f to 0f, centre.pulledBay(0.2f, 0f, steps = 5).then(other).pulledBay(-0.17f, 0f, steps = 5).bay, tolerance = 0.0001f)
        }
    }

    /** One hand on the model, the other on its bay: neither inherits the way of the other. */
    @Test
    fun theModelAndItsBayAreTwoPulls() {
        val starts = tables.mapValues { (_, seated) -> views(seated).getValue("at the centre") } + ("too small a table" to G4Fixtures.bedroomSeated())
        for ((table, centre) in starts) {
            assertSame("$table: the model, then the bay", centre.pulledBay(-0.001f, 0f).bay, centre.slid(0.025f, 0f, steps = 5).pulledBay(-0.001f, 0f).bay)
            val bayAtItsStop = centre.pulledBay(0.2f, 0f, steps = 5).pulledBay(-0.09f, 0f)
            assertSame("$table: the bay, then the model", centre.slid(0.03f, 0f).place, bayAtItsStop.slid(0.03f, 0f).place)
        }
    }

    /** A button, a sentence, a test command: each is a whole gesture, as before. */
    @Test
    fun aCommandWithoutAHandStaysOnItsOwn() {
        val centre = views(tables.getValue("oval table")).getValue("at the centre")
        val twoCentimetres = SpatialAction.TranslateOnSurface(0.02f, 0f)
        assertEquals("two commands of 2 cm", 0f to 0f, centre.then(twoCentimetres).then(twoCentimetres).place)
        assertEquals("after a hand", 0f to 0f, centre.slid(0.02f, 0f).then(twoCentimetres).place)
        val refused = centre.then(SpatialAction.SetSurfaceOffset(0.05f, 0f)).then(SpatialAction.TranslateOnSurface(0.9f, 0f))
        assertSame("off the table", 0.05f to 0f, refused.place)
        assertTrue(refused.tableFitRefusalMessage!!, "previous offset kept" in refused.tableFitRefusalMessage!!)
    }

    /** The bay follows the same rule: its stops and the edge of the table cut the place, not the way. */
    @Test
    fun theBayTooIsWhereTheWholePullPutsIt() {
        var stopped = 0
        var atTheEdge = 0
        for ((table, seated) in tables) for ((view, start) in views(seated)) for (moved in listOf(0f, -0.012f)) {
            val from = start.pulledBay(moved, 0f, drag = 5)
            for ((x, y) in pulls(0.0004f, 0.02f, 0.06f, 0.2f)) {
                val what = "$table, $view, bay at ${moved * 1000f}, a pull of (${x * 1000f}, ${y * 1000f}) mm"
                val ends = stepsOfOnePull.map { from.pulledBay(x, y, it) }
                for ((steps, end) in stepsOfOnePull.zip(ends)) assertSame("$what in $steps steps", ends.first().bay, end.bay)
                val asked = (from.bay.first + x).coerceIn(-0.090f, 0.090f) to (from.bay.second + y).coerceIn(-0.070f, 0.100f)
                if (TableFitPlanner.fitsAt(from.copy(manualAvionicsOffsetXMeters = asked.first, manualAvionicsOffsetYMeters = asked.second))) {
                    assertSame(what, asked, ends.first().bay)
                    if (asked != from.bay.first + x to from.bay.second + y) stopped++
                } else {
                    assertTrue("$what: still on the table", TableFitPlanner.fitsAt(ends.last()))
                    assertNotNull("$what: the outline turns red", ends.last().tableFitRefusalMessage)
                    atTheEdge++
                }
                assertSame("$what, and back", from.bay, from.pulledBay(x, y, 7).pulledBay(-x, -y, 3).bay)
            }
        }
        assertTrue("$stopped at a stop, $atTheEdge at the edge", stopped > 50 && atTheEdge > 20)
    }

    /** From the events of the headset to the table: the number changes when the hand opens, and a slow hand goes as far as a fast one. */
    @Test
    fun theHeadsetCountsOnePullUntilTheHandOpens() {
        val centre = views(tables.getValue("oval table")).getValue("at the centre")
        val guard = DragReleaseGuard()
        fun SpatialSpecState.events(vararg pixels: Float, part: PartId? = null) = pixels.fold(this) { state, x ->
            val step = guard.next(DragStep(x, 0f, 0f)) ?: return@fold state
            DragPolicy.step(guard.holds { DragPolicy.pull(part, null, part == null, false, state) }, step, null, state, hand, guard.drag)?.let { state.then(it) } ?: state
        }
        assertSame("100 pixels, slowly", 0.04f to 0f, centre.events(*FloatArray(50) { 2f }).place)
        guard.end()
        assertSame("100 pixels at once", 0.04f to 0f, centre.events(100f).place)
        guard.end()
        val firstHand = centre.events(25f, 25f)
        guard.end()
        assertEquals("50 pixels, then 50 pixels of another hand", 0f to 0f, firstHand.events(25f, 25f).place)
        guard.end()
        val stopped = centre.events(*FloatArray(6) { 50f }, part = PartId.AVIONICS_BAY)
        assertSame("the bay, 12 cm to the right, at its stop", 0.090f to 0f, stopped.bay)
        assertSame("and back", 0f to 0f, stopped.events(*FloatArray(6) { -50f }, part = PartId.AVIONICS_BAY).bay)
    }
}
