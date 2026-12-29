package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.HeadPose
import com.yannabadie.spatialspeccopilot.model.LookDownGuidePolicy
import com.yannabadie.spatialspeccopilot.model.LookDownGuideState
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.acos
import kotlin.math.sqrt

class LookDownGuidePolicyTest {

    @Test
    fun tableBelowViewDownAngleGeometryMatchesSeatedView() {
        val angle = LookDownGuidePolicy.downAngleDegrees(
            eyeHeightMeters = 1.65f,
            tableTopY = 0.54235166f,
            viewerXMeters = 0f,
            viewerZMeters = -0.256f,
            tableCenterXMeters = 0.12055534f,
            tableCenterZMeters = -0.6722399f
        )
        assertEquals(68.6f, angle, 0.3f)
        val angleAfterStepBack = LookDownGuidePolicy.downAngleDegrees(
            eyeHeightMeters = 1.65f,
            tableTopY = 0.54235166f,
            viewerXMeters = 0f,
            viewerZMeters = 1.533f,
            tableCenterXMeters = 0.12055534f,
            tableCenterZMeters = -0.6722399f
        )
        assertEquals(26.6f, angleAfterStepBack, 0.3f)
        assertTrue(angle > LookDownGuidePolicy.TABLE_BELOW_VIEW_DOWN_ANGLE_DEGREES)
        assertTrue(angleAfterStepBack < LookDownGuidePolicy.TABLE_BELOW_VIEW_DOWN_ANGLE_DEGREES)
    }

    @Test
    fun pitchComesFromGazeForwardVector() {
        assertEquals(0f, LookDownGuidePolicy.pitchDegreesFromForward(Vec3(0f, 0f, -1f)), 0.001f)
        val down50 = Math.toRadians(50.0)
        val downForward = Vec3(0f, -kotlin.math.sin(down50).toFloat(), -kotlin.math.cos(down50).toFloat())
        assertEquals(-50f, LookDownGuidePolicy.pitchDegreesFromForward(downForward), 0.01f)
        val up20 = Math.toRadians(20.0)
        val upForward = Vec3(0f, kotlin.math.sin(up20).toFloat(), -kotlin.math.cos(up20).toFloat())
        assertEquals(20f, LookDownGuidePolicy.pitchDegreesFromForward(upForward), 0.01f)
        assertTrue(LookDownGuidePolicy.pitchDegreesFromForward(Vec3(0f, 0f, 0f)).isNaN())
    }

    @Test
    fun noGuideBeforeSeatingOrWithoutDetectedSurfaceOrPose() {
        var state = LookDownGuidePolicy.update(
            current = LookDownGuideState(),
            nowMs = 0L,
            isSeated = false,
            isSurfaceDetected = true,
            poseAvailable = true,
            pitchDegrees = 0f
        )
        assertFalse(state.visible)
        assertNull(state.horizontalSinceMs)
        repeat(10) {
            state = LookDownGuidePolicy.update(
                current = state,
                nowMs = 1000L + it * 1000L,
                isSeated = false,
                isSurfaceDetected = true,
                poseAvailable = true,
                pitchDegrees = 0f
            )
            assertFalse(state.visible)
        }
        state = LookDownGuidePolicy.update(
            current = state,
            nowMs = 20000L,
            isSeated = true,
            isSurfaceDetected = false,
            poseAvailable = true,
            pitchDegrees = 0f
        )
        assertFalse(state.visible)
        assertNull(state.horizontalSinceMs)
        state = LookDownGuidePolicy.update(
            current = LookDownGuideState(),
            nowMs = 20000L,
            isSeated = true,
            isSurfaceDetected = true,
            poseAvailable = false,
            pitchDegrees = 0f
        )
        assertFalse(state.visible)
        assertNull(state.horizontalSinceMs)
        state = LookDownGuidePolicy.update(
            current = LookDownGuideState(horizontalSinceMs = 20000L),
            nowMs = 30000L,
            isSeated = true,
            isSurfaceDetected = true,
            poseAvailable = true,
            pitchDegrees = Float.NaN
        )
        assertFalse(state.visible)
        assertNull(state.horizontalSinceMs)
    }

    @Test
    fun showsOnlyAfterOneSecondOfHorizontalGazeWhileSeated() {
        var state = LookDownGuideState()
        state = LookDownGuidePolicy.update(state, 1000L, true, true, true, -10f)
        assertFalse(state.visible)
        assertEquals(1000L, state.horizontalSinceMs)
        state = LookDownGuidePolicy.update(state, 1999L, true, true, true, -10f)
        assertFalse(state.visible)
        state = LookDownGuidePolicy.update(state, 2000L, true, true, true, -10f)
        assertTrue(state.visible)
        assertEquals(1000L, state.horizontalSinceMs)
    }

    @Test
    fun leavingHorizontalBeforeDwellRestartsTheOneSecondWindow() {
        var state = LookDownGuidePolicy.update(LookDownGuideState(), 0L, true, true, true, 0f)
        state = LookDownGuidePolicy.update(state, 800L, true, true, true, -16f)
        assertFalse(state.visible)
        assertNull(state.horizontalSinceMs)
        state = LookDownGuidePolicy.update(state, 900L, true, true, true, 0f)
        assertEquals(900L, state.horizontalSinceMs)
        state = LookDownGuidePolicy.update(state, 1899L, true, true, true, 0f)
        assertFalse(state.visible)
        state = LookDownGuidePolicy.update(state, 1900L, true, true, true, 0f)
        assertTrue(state.visible)
    }

    @Test
    fun hysteresisAvoidsFlickerAndTheGuideStaysAwayOnceTheTableWasSeen() {
        var state = LookDownGuidePolicy.update(LookDownGuideState(), 0L, true, true, true, 0f)
        state = LookDownGuidePolicy.update(state, 1000L, true, true, true, 0f)
        assertTrue(state.visible)
        // In the -15°..-22° hysteresis band the visible state is retained on both sides.
        state = LookDownGuidePolicy.update(state, 2000L, true, true, true, -18f)
        assertTrue(state.visible)
        state = LookDownGuidePolicy.update(state, 3000L, true, true, true, -21.9f)
        assertTrue(state.visible)
        state = LookDownGuidePolicy.update(state, 4000L, true, true, true, -22f)
        assertFalse(state.visible)
        // The table was seen: reading the header, looking at someone or losing the pose does not bring the guide back.
        for (second in 5L..60L) {
            state = LookDownGuidePolicy.update(state, second * 1000L, true, true, poseAvailable = second != 30L, pitchDegrees = 5f)
            assertFalse("at $second s", state.visible)
        }
        // A new seating starts from a new state (another table, Rescan): the guide is possible again.
        state = LookDownGuidePolicy.update(LookDownGuideState(), 61_000L, true, true, true, 5f)
        state = LookDownGuidePolicy.update(state, 62_000L, true, true, true, 5f)
        assertTrue(state.visible)
        // Losing the pose or the seat hides it immediately.
        assertFalse(LookDownGuidePolicy.update(state, 63_000L, true, true, false, -5f).visible)
        assertFalse(LookDownGuidePolicy.update(state, 63_000L, false, true, true, -5f).visible)
        // A viewer who already looks at the table when the model is seated never needs the guide.
        state = LookDownGuidePolicy.update(LookDownGuideState(), 0L, true, true, true, -40f)
        state = LookDownGuidePolicy.update(state, 1000L, true, true, true, 0f)
        state = LookDownGuidePolicy.update(state, 9000L, true, true, true, 0f)
        assertFalse(state.visible)
    }

    /** With the table on the side or behind, the guide pointed at an empty floor, and a look at that floor ended it for good. */
    @Test
    fun theGuideIsOnlyForATableInFrontOfThePerson() {
        val seated = G4Fixtures.livingSeated()
        val table = seated.detectedSurface
        val eye = Vec3(0f, 1.65f, 0f)
        val towards = Math.toDegrees(kotlin.math.atan2((table.centerXMeters - eye.x).toDouble(), -(table.centerZMeters - eye.z).toDouble()))
        /** The head turned by [side] degrees from the table, and tilted: one update of the guide. */
        fun LookDownGuideState.at(nowMs: Long, side: Int, pitch: Int): LookDownGuideState {
            val turn = Math.toRadians(towards + side)
            val tilt = Math.toRadians(pitch.toDouble())
            val forward = Vec3((kotlin.math.sin(turn) * kotlin.math.cos(tilt)).toFloat(), kotlin.math.sin(tilt).toFloat(), (-kotlin.math.cos(turn) * kotlin.math.cos(tilt)).toFloat())
            return LookDownGuidePolicy.next(this, nowMs, seated, HeadPose(eye, forward), true, LookDownGuidePolicy.pitchDegreesFromForward(forward))
        }
        for (side in listOf(0, 30, -30, 58, -58)) {
            val shown = LookDownGuideState().at(0L, side, 0).at(1000L, side, 0)
            assertTrue("$side° from the table", shown.visible)
            assertTrue("$side° from the table, seen", shown.at(2000L, side, -30).tableSeen)
        }
        for (side in listOf(62, -62, 90, -90, 135, 180)) {
            var state = LookDownGuideState()
            for (ms in 0L..5000L step 100L) {
                state = state.at(ms, side, 0)
                assertFalse("$side° from the table, at $ms ms", state.visible)
            }
            state = state.at(5100L, side, -40)
            assertFalse("$side° from the table: only the floor was seen", state.tableSeen)
            state = state.at(6000L, 0, 0).at(7000L, 0, 0)
            assertTrue("back to the table, after $side°", state.visible)
            state = state.at(7100L, side, 0)
            assertFalse("turned away by $side° again", state.visible)
            assertTrue("and back", state.at(8000L, 0, 0).at(9000L, 0, 0).visible)
        }
        // Over the middle of the table, every look down is a look at it.
        val above = HeadPose(Vec3(table.centerXMeters, 1.65f, table.centerZMeters + 0.02f), Vec3(0f, -0.94f, 0.34f))
        assertTrue(LookDownGuidePolicy.next(LookDownGuideState(), 0L, seated, above, true, -70f).tableSeen)
    }

    @Test
    fun noGuideForAModelInTheAirNorForATableAlreadyInView() {
        val seated = G4Fixtures.livingSeated()
        val floating = SpatialSpecReducer.reduce(seated, SpatialAction.FloatInStage)
        val near = HeadPose(Vec3(0f, 1.65f, 0f), Vec3(0f, 0f, -1f))
        val farther = near.copy(position = Vec3(0f, 1.65f, 1.533f))
        fun after(state: SpatialSpecState, head: HeadPose) = listOf(0L, 1000L, 2000L).fold(LookDownGuideState()) { guide, now ->
            LookDownGuidePolicy.next(guide, now, state, head, true, 0f)
        }.visible
        assertTrue("seated, near", after(seated, near))
        assertFalse("in the air", after(floating, near))
        assertFalse("from 1.5 m further, the table is in view", after(seated, farther))
    }

    @Test
    fun panelIsAnchoredTwelveDegreesBelowGazeAtOnePointTwoMeters() {
        val eye = Vec3(0f, 1.65f, -0.256f)
        val forward = Vec3(0f, 0f, -1f)
        val pose = LookDownGuidePolicy.panelPose(eye, forward)
        assertNotNull(pose)
        pose!!
        val offset = pose.center - eye
        val distance = sqrt(offset.x * offset.x + offset.y * offset.y + offset.z * offset.z)
        assertEquals(1.2f, distance, 0.001f)
        assertEquals(0f, pose.center.x, 0.001f)
        assertEquals(eye.y - 1.2f * kotlin.math.sin(Math.toRadians(12.0)).toFloat(), pose.center.y, 0.002f)
        assertEquals(eye.z - 1.2f * kotlin.math.cos(Math.toRadians(12.0)).toFloat(), pose.center.z, 0.002f)
        val cosine = (offset.y * forward.y + offset.z * forward.z) / distance
        assertEquals(12f, Math.toDegrees(acos(cosine.coerceIn(-1f, 1f).toDouble())).toFloat(), 0.02f)
        assertEquals(0f, pose.yawDegrees, 0.02f)
        assertEquals(-12f, pose.pitchDegrees, 0.02f)
    }

    @Test
    fun panelStaysAtOnePointTwoMetersAndFacesViewerForYawedAndPitchedGaze() {
        val eye = Vec3(0.4f, 1.58f, -0.1f)
        val rawForward = Vec3(0.5f, -0.25f, -0.82f)
        val length = sqrt(rawForward.x * rawForward.x + rawForward.y * rawForward.y + rawForward.z * rawForward.z)
        val forward = Vec3(rawForward.x / length, rawForward.y / length, rawForward.z / length)
        val pose = LookDownGuidePolicy.panelPose(eye, forward)
        assertNotNull(pose)
        pose!!
        val offset = pose.center - eye
        val distance = sqrt(offset.x * offset.x + offset.y * offset.y + offset.z * offset.z)
        assertEquals(1.2f, distance, 0.001f)
        val dir = Vec3(offset.x / distance, offset.y / distance, offset.z / distance)
        val dot = dir.x * forward.x + dir.y * forward.y + dir.z * forward.z
        assertEquals(12f, Math.toDegrees(acos(dot.coerceIn(-1f, 1f).toDouble())).toFloat(), 0.02f)
        val toEye = eye - pose.center
        val horizontal = kotlin.math.hypot(toEye.x, toEye.z).coerceAtLeast(0.01f)
        assertEquals(
            Math.toDegrees(kotlin.math.atan2(toEye.x.toDouble(), toEye.z.toDouble())).toFloat(),
            pose.yawDegrees,
            0.02f
        )
        assertEquals(
            Math.toDegrees(kotlin.math.atan2(-toEye.y.toDouble(), horizontal.toDouble())).toFloat(),
            pose.pitchDegrees,
            0.02f
        )
    }

    @Test
    fun panelPoseRejectsInvalidForwardVector() {
        assertNull(LookDownGuidePolicy.panelPose(Vec3(0f, 1.65f, -0.25f), Vec3(0f, 0f, 0f)))
        assertNull(LookDownGuidePolicy.panelPose(Vec3(0f, 1.65f, -0.25f), Vec3(Float.NaN, 0f, -1f)))
        assertNotNull(LookDownGuidePolicy.panelPose(Vec3(0f, 1.65f, -0.25f), Vec3(0f, -1f, 0f)))
    }
}
