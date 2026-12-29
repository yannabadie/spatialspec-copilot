package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.DragPolicy
import com.yannabadie.spatialspeccopilot.content.DragReleaseGuard
import com.yannabadie.spatialspeccopilot.content.DragStep
import com.yannabadie.spatialspeccopilot.content.Pull
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.SpatialDragMode
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One switch for the panels, the cuts, the scale and the turning of version 1.1: off at the start. */
class EngineerToolsTest {
    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private val seated = G4Fixtures.livingSeated()
    private val tools = seated.then(SpatialAction.SetEngineerTools(true))
    private val leftEdge = seated.then(SpatialAction.TranslateOnSurface(-1f, 0f, drag = 1))
    private val notHere = leftEdge.then(AiTestFixtures.recorded("REC-1").replay(leftEdge)!!)

    @Test
    fun theSwitchIsOffAtTheStartAndMovesNothing() {
        assertFalse(SpatialSpecState().engineerTools)
        for (state in listOf(SpatialSpecState(), seated, notHere, seated.then(SpatialAction.SetExplodeFactor(0.3f)))) {
            val on = state.then(SpatialAction.SetEngineerTools(true))
            assertTrue(on.engineerTools)
            assertEquals("only the switch", state, on.copy(engineerTools = false, revision = state.revision, recentActions = state.recentActions))
            assertEquals(state, on.then(SpatialAction.SetEngineerTools(false)).copy(revision = state.revision, recentActions = state.recentActions))
        }
        assertEquals("a second press changes nothing", tools, tools.then(SpatialAction.SetEngineerTools(true)))
    }

    /** A person who asked for the tools keeps them until the switch goes back, whatever happens to the module. */
    @Test
    fun nothingElseTurnsThemOffOrOn() {
        for (action in G4Fixtures.representativeActions(tools).map { it.action } + SpatialAction.ResetWorkspace) {
            if (action is SpatialAction.SetEngineerTools) continue
            assertTrue(action.toDslString(), tools.then(action).engineerTools)
            assertFalse(action.toDslString(), seated.then(action).engineerTools)
        }
    }

    @Test
    fun theDebugBuildCanTurnThem() {
        assertEquals(SpatialAction.SetEngineerTools(true), SpatialSpecReducer.parseExternalCommand("ENGINEER_TOOLS_ON"))
        assertEquals(SpatialAction.SetEngineerTools(false), SpatialSpecReducer.parseExternalCommand("engineer_tools_off"))
    }

    private fun pull(state: SpatialSpecState, part: PartId? = null, marker: String? = null, deck: Boolean = false, nothing: Boolean = false) =
        DragPolicy.pull(part, marker, deck, nothing, state)

    /** On a table, whatever part one takes, the whole module slides; only the black box comes out. Turning is a tool. */
    @Test
    fun withoutTheToolsAPullSlidesTheModuleOrTheBox() {
        for (part in PartId.entries) {
            assertEquals("$part", if (part == PartId.AVIONICS_BAY) Pull.BAY else Pull.MODULE, pull(seated, part = part))
        }
        assertEquals(Pull.MODULE, pull(seated, deck = true))
        assertEquals("the table in use", Pull.MODULE, pull(seated, marker = seated.detectedSurface.surfaceId))
        assertEquals("another table", Pull.NOTHING, pull(seated, marker = "ANOTHER-TABLE"))
        assertEquals("a hand that closes in the air does not send the module away", Pull.NOTHING, pull(seated, nothing = true))
        for (mode in SpatialDragMode.entries) assertEquals("$mode", Pull.MODULE, pull(seated.copy(spatialDragMode = mode), part = PartId.LIDAR_DOME))
    }

    /** Before any table: the box can already be pulled, and nothing turns the module away from the person. */
    @Test
    fun beforeTheTableOnlyTheBoxMoves() {
        val floating = SpatialSpecState()
        for (part in PartId.entries) {
            assertEquals("$part", if (part == PartId.AVIONICS_BAY) Pull.BAY else Pull.NOTHING, pull(floating, part = part))
        }
        assertEquals(Pull.NOTHING, pull(floating, nothing = true))
        val pulled = floating.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0f, SpatialInputModality.GAZE_PINCH, drag = 1))
        assertEquals("the gap of the cable follows the hand", 31.5f, pulled.liveClearances.avnCore.measuredGapMm, 0.01f)
    }

    @Test
    fun withTheToolsAPullTurnsTheModuleAsBefore() {
        assertEquals(Pull.TURN, pull(tools, part = PartId.LIDAR_DOME))
        assertEquals(Pull.TURN, pull(tools, nothing = true))
        assertEquals(Pull.BAY, pull(tools, part = PartId.AVIONICS_BAY))
        assertEquals(Pull.MODULE, pull(tools, deck = true))
        val sliding = tools.then(SpatialAction.SetSpatialDragMode(SpatialDragMode.SURFACE_SLIDE))
        for (hit in listOf(pull(sliding, part = PartId.LIDAR_DOME), pull(sliding, nothing = true), pull(sliding, marker = "ANOTHER-TABLE"))) assertEquals(Pull.MODULE, hit)
        val floating = SpatialSpecState().then(SpatialAction.SetEngineerTools(true))
        assertEquals(Pull.TURN, pull(floating, part = PartId.CORE_MANIFOLD))
        assertEquals(Pull.NOTHING, pull(floating, marker = "ANOTHER-TABLE"))
    }

    /** « Slide the whole module this way »: people pulled the box, and it came out alone. */
    @Test
    fun whileThisPlaceIsRefusedEveryPartSlidesTheModule() {
        assertTrue(notHere.refusedHere)
        assertFalse(seated.refusedHere)
        for (state in listOf(notHere, notHere.then(SpatialAction.SetEngineerTools(true)))) {
            for (part in PartId.entries) assertEquals("$part, tools ${state.engineerTools}", Pull.MODULE, pull(state, part = part))
        }
        val tooMuch = seated.then(AiTestFixtures.recorded("REC-3").replay(seated)!!)
        assertFalse("refused by the part, not by the place", tooMuch.refusedHere)
        assertEquals(Pull.BAY, pull(tooMuch, part = PartId.AVIONICS_BAY))
    }

    /** The place turns right while the hand is still closed on the box: the module goes on sliding, the box does not come out. */
    @Test
    fun aHandKeepsWhatItTookUntilItOpens() {
        val guard = DragReleaseGuard()
        assertEquals(Pull.MODULE, guard.holds { Pull.MODULE })
        assertEquals("still the same drag", Pull.MODULE, guard.holds { Pull.BAY })
        guard.end()
        assertEquals("the next one", Pull.BAY, guard.holds { Pull.BAY })
    }

    @Test
    fun eachPullHasItsMovement() {
        val step = DragStep(-25f, 0f, 0f)
        fun moves(pull: Pull) = DragPolicy.step(pull, step, null, seated, SpatialInputModality.GAZE_PINCH, 1)
        assertTrue(moves(Pull.MODULE) is SpatialAction.TranslateOnSurface)
        assertTrue(moves(Pull.BAY) is SpatialAction.ManuallyMoveAvionics)
        assertTrue(moves(Pull.TURN) is SpatialAction.ManipulateOrbit)
        assertNull(moves(Pull.NOTHING))
    }
}
