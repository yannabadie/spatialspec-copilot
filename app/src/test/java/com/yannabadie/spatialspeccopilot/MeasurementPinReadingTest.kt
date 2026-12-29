package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.pinReadingText
import com.yannabadie.spatialspeccopilot.model.AvionicsGrabPolicy
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reading printed on the two 3D measurement pins. */
class MeasurementPinReadingTest {

    private fun readings(state: SpatialSpecState): List<String> = state.measurementPins.map { pinReadingText(it) }

    @Test
    fun openingReadingsAreRoundedToATenthAndTheRuleToAMillimetre() {
        val opening = SpatialSpecState()
        val raw = opening.measurementPins.first { it.constraintId == "CLR-OPT-01" }.measuredMm
        assertTrue("the raw value must still carry the float error this test is about: $raw", raw != 5.0f)
        assertEquals(
            listOf(
                "Cable gap (19.5/30 mm)",
                "LiDAR gap (5.0/25 mm)"
            ),
            readings(opening)
        )
    }

    @Test
    fun readingFollowsTheAvionicsBayMillimetreByMillimetre() {
        var state = SpatialSpecState()
        for (step in 1..12) {
            state = SpatialSpecReducer.reduce(state, AvionicsGrabPolicy.stepAvionicsX(-1))
            assertEquals(
                "Cable gap (${19 + step}.5/30 mm)",
                readings(state).first()
            )
        }
    }

    @Test
    fun readingKeepsADecimalPointInEveryLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)
            assertEquals("LiDAR gap (5.0/25 mm)", readings(SpatialSpecState()).last())
        } finally {
            Locale.setDefault(previous)
        }
    }
}
