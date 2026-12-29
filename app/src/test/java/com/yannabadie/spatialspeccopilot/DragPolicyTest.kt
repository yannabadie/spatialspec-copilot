package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.DragPolicy
import com.yannabadie.spatialspeccopilot.content.DragStep
import com.yannabadie.spatialspeccopilot.model.AvionicsGrabPolicy
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.SpatialDragMode
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which way and how far each pull moves what it holds, with the engineer's tools. What it holds without them: [EngineerToolsTest]. */
class DragPolicyTest {
    private val seated = SpatialSpecReducer.reduce(SpatialSpecState(engineerTools = true), SpatialAction.SnapToSurface(AiTestFixtures.table()))
    private val right = DragStep(25f, 0f, 0f)

    private fun drag(
        state: SpatialSpecState,
        part: PartId? = null,
        marker: String? = null,
        deck: Boolean = false,
        nothing: Boolean = false,
        step: DragStep = right,
        toHead: Vec3? = null
    ) = DragPolicy.step(DragPolicy.pull(part, marker, deck, nothing, state), step, toHead, state, SpatialInputModality.GAZE_PINCH, drag = 1)

    /** The bay slides along the model's own axis, which points at (cos yaw, −sin yaw) in the room. At 180°, a pull to the right pushed it left. */
    @Test
    fun theBayNeverGoesAgainstTheHand() {
        for (yaw in -180..180 step 5) {
            for (pull in listOf(right, DragStep(-25f, 0f, 0f))) {
                val move = drag(seated.copy(turntableYawDeg = yaw.toFloat()), part = PartId.AVIONICS_BAY, step = pull) as SpatialAction.ManuallyMoveAvionics
                val inTheRoom = move.deltaXMeters * cos(Math.toRadians(yaw.toDouble()))
                assertTrue("yaw $yaw°, pull of ${pull.x} pixels: ${move.deltaXMeters} m on the model", inTheRoom * pull.x >= -1e-9)
                assertEquals("same distance at any angle", 0.010f, abs(move.deltaXMeters), 0.00001f)
            }
        }
    }

    /** `AVN +1 mm` is a dimension of the model: it does not depend on the way the model is turned. */
    @Test
    fun theOneMillimetreButtonsStayOnTheModel() {
        for (yaw in listOf(0f, 180f)) {
            val moved = SpatialSpecReducer.reduce(seated.copy(turntableYawDeg = yaw), AvionicsGrabPolicy.stepAvionicsX(+1))
            assertEquals("yaw $yaw°", 0.001f, moved.manualAvionicsOffsetXMeters, 0.00001f)
        }
    }

    /** The marker of the table in use covers its deck: the drag met it, and nothing moved unless the slide mode was on. */
    @Test
    fun aDragOnTheBareTableSlidesTheModelInBothModes() {
        for (mode in SpatialDragMode.entries) {
            val state = seated.copy(spatialDragMode = mode)
            val slide = SpatialAction.TranslateOnSurface(0.010f, 0f, SpatialInputModality.GAZE_PINCH, drag = 1)
            assertEquals("$mode, deck", slide, drag(state, deck = true))
            assertEquals("$mode, marker of the table in use", slide, drag(state, marker = state.detectedSurface.surfaceId))
        }
        assertNull("another table", drag(seated, marker = "ANOTHER-TABLE"))
        assertNull("nothing is placed yet", drag(SpatialSpecState(), marker = "ANOTHER-TABLE"))
    }

    /** Raised in front of the table, the hand brought the model back; lowered, it pushed it away. Measured on PICO Emulator 6.3.1: 11 cm the wrong way. */
    @Test
    fun aHandThatGoesUpPushesTheModelAwayFromEverySideOfTheTable() {
        fun slide(step: DragStep, toHead: Vec3?): Pair<Float, Float> =
            (drag(seated, deck = true, step = step, toHead = toHead) as SpatialAction.TranslateOnSurface).let { it.deltaXMeters to it.deltaZMeters }
        fun check(where: String, step: DragStep, toHead: Vec3?, x: Float, z: Float) = slide(step, toHead).let { (gotX, gotZ) ->
            assertEquals("$where: x", x, gotX, 0.00001f)
            assertEquals("$where: z", z, gotZ, 0.00001f)
        }
        for (side in 0 until 360 step 15) {
            val angle = Math.toRadians(side.toDouble())
            val x = -sin(angle).toFloat()
            val z = -cos(angle).toFloat()         // away from the person: 0 is in front of the model, 180 behind it
            val head = Vec3(-0.8f * x, 0.6f, -0.8f * z)
            check("up, seen from $side°", DragStep(0f, -25f, 0f), head, 0.010f * x, 0.010f * z)
            check("down, seen from $side°", DragStep(0f, 25f, 0f), head, -0.010f * x, -0.010f * z)
            check("up and a little away, seen from $side°", DragStep(5f * x, -25f, 5f * z), head, 0.010f * x, 0.010f * z)
            // A hand that really goes away or back in the room is followed as it goes, whatever it does in height.
            for (height in listOf(-50f, 0f, 50f)) {
                check("away and $height pixels, seen from $side°", DragStep(25f * x, height, 25f * z), head, 0.010f * x, 0.010f * z)
                check("back and $height pixels, seen from $side°", DragStep(-25f * x, height, -25f * z), head, -0.010f * x, -0.010f * z)
            }
            // To the side and up: both count, each its own way.
            check("to the side and up, seen from $side°", DragStep(-25f * z, -25f, 25f * x), head, 0.010f * (x - z), 0.010f * (z + x))
        }
        for (head in listOf(null, Vec3(0f, 0.6f, 0f), Vec3(0.02f, 0.6f, -0.03f))) {
            check("no side to tell ($head), as from the front", DragStep(0f, -25f, 0f), head, 0f, -0.010f)
        }
    }

    /** A drag is measured along the axes of the room: for a person behind the table, the x axis goes to the left. */
    @Test
    fun theModelTurnsWithTheHandFromEverySideOfTheTable() {
        for (side in 0 until 360 step 15) {
            val angle = Math.toRadians(side.toDouble())
            val x = sin(angle).toFloat()
            val z = cos(angle).toFloat()          // 0: the person is in front of the model, 180: behind it
            val turn = drag(seated, part = PartId.LIDAR_DOME, step = DragStep(25f * z, 0f, -25f * x), toHead = Vec3(0.8f * x, 0.6f, 0.8f * z))
            assertEquals("a pull to the right, seen from $side°", 4.5f, (turn as SpatialAction.ManipulateOrbit).deltaYawDeg, 0.01f)
            val pushed = drag(seated, part = PartId.LIDAR_DOME, step = DragStep(-25f * x, 0f, -25f * z), toHead = Vec3(0.8f * x, 0.6f, 0.8f * z))
            assertEquals("a push straight away, seen from $side°", 0f, (pushed as SpatialAction.ManipulateOrbit?)?.deltaYawDeg ?: 0f, 0.01f)
        }
        val above = drag(seated, part = PartId.LIDAR_DOME, toHead = Vec3(0f, 0.6f, 0f)) as SpatialAction.ManipulateOrbit
        assertEquals("right above the model, as in front of it", 4.5f, above.deltaYawDeg, 0.01f)
    }

    @Test
    fun aDragOnAPartOrInTheAirStillTurnsTheModelOrSlidesIt() {
        val turn = drag(seated, part = PartId.LIDAR_DOME) as SpatialAction.ManipulateOrbit
        assertEquals(4.5f, turn.deltaYawDeg, 0.001f)
        assertEquals(turn, drag(seated, nothing = true))
        val sliding = seated.copy(spatialDragMode = SpatialDragMode.SURFACE_SLIDE)
        assertTrue(drag(sliding, part = PartId.LIDAR_DOME) is SpatialAction.TranslateOnSurface)
        assertTrue(drag(sliding, part = PartId.AVIONICS_BAY) is SpatialAction.ManuallyMoveAvionics)
        assertNull("no movement, no action", drag(seated, part = PartId.AVIONICS_BAY, step = DragStep(0f, 0f, 0f)))
    }

    // GPT's review of 26 December, point 4.
    @Test
    fun aSlowContinuousDragEscapesTheMagnet() {
        val start = SpatialSpecReducer.reduce(seated, SpatialAction.SetSurfaceOffset(0f, 0f))
        fun move(s: SpatialSpecState, x: Float) = SpatialSpecReducer.reduce(s, drag(s, deck = true, step = DragStep(x, 0f, 0f))!!)
        val slow = move(move(start, 50f), 50f)
        val fast = move(start, 100f)
        assertEquals(fast.surfaceOffsetXMeters, slow.surfaceOffsetXMeters, 0.00001f)
    }
}
