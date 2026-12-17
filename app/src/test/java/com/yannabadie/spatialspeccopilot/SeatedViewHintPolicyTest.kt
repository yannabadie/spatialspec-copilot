package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.SeatedViewHintPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeatedViewHintPolicyTest {
    @Test
    fun startViewAtLivingRoomTableIsOffscreenAndShowsHint() {
        val angle = SeatedViewHintPolicy.downAngleDegrees(
            eyeHeightMeters = 1.65f,
            tableTopY = 0.54235166f,
            viewerXMeters = 0f,
            viewerZMeters = -0.256f,
            tableCenterXMeters = 0.12055534f,
            tableCenterZMeters = -0.6722399f
        )
        assertEquals(68.6f, angle, 0.3f)
        assertTrue(
            SeatedViewHintPolicy.shouldShow(
                isSeated = true,
                isSurfaceDetected = true,
                dismissed = false,
                downAngleDegrees = angle
            )
        )
        // 0.79 m step-back still leaves the model below the horizontal frame: card stays.
        assertTrue(SeatedViewHintPolicy.shouldShow(true, true, false, 42.5f))
    }

    @Test
    fun steppingBackOrDismissingOrFloatingHidesHint() {
        val angleAfterStepBack = SeatedViewHintPolicy.downAngleDegrees(
            eyeHeightMeters = 1.65f,
            tableTopY = 0.54235166f,
            viewerXMeters = 0f,
            viewerZMeters = 1.533f,
            tableCenterXMeters = 0.12055534f,
            tableCenterZMeters = -0.6722399f
        )
        assertEquals(26.6f, angleAfterStepBack, 0.3f)
        assertFalse(
            SeatedViewHintPolicy.shouldShow(true, true, false, angleAfterStepBack)
        )
        assertFalse(
            SeatedViewHintPolicy.shouldShow(true, true, true, 68.6f)
        )
        assertFalse(
            SeatedViewHintPolicy.shouldShow(false, true, false, 68.6f)
        )
        assertFalse(
            SeatedViewHintPolicy.shouldShow(true, false, false, 68.6f)
        )
        // Missing head pose: keep the card visible, never auto-hide on a default origin pose.
        assertTrue(
            SeatedViewHintPolicy.shouldShow(
                isSeated = true,
                isSurfaceDetected = true,
                dismissed = false,
                downAngleDegrees = 0f,
                poseAvailable = false
            )
        )
        assertFalse(
            SeatedViewHintPolicy.shouldShow(
                isSeated = true,
                isSurfaceDetected = true,
                dismissed = true,
                downAngleDegrees = 0f,
                poseAvailable = false
            )
        )
    }
}
