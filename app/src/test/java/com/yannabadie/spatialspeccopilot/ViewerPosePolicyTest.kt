package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.FloorArrowPolicy
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.model.ViewerPosePolicy
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class ViewerPosePolicyTest {
    /** Positions sent to the state during a step of 40 cm to the right, in samples of 3 mm. */
    private fun sentDuringAStep(state: SpatialSpecState): List<Float> {
        val sent = mutableListOf<Vec3>()
        for (i in 0..133) Vec3(i * 0.003f, 1.6f, 0f).let { if (ViewerPosePolicy.movedEnough(sent.lastOrNull(), it, state)) sent += it }
        return sent.map { it.x }
    }

    @Test
    fun aHeadThatMovesInFrontOfASeatedModelSendsAPositionEveryFiveCentimetres() {
        val seated = G4Fixtures.livingSeated()
        val sent = sentDuringAStep(seated)
        assertEquals("the first one, then one for each step of more than 5 cm", 8, sent.size)
        assertTrue("the state is never more than 5 cm and one sample late", sent.zipWithNext().all { (a, b) -> b - a < 0.0531f })

        // While the table is too far, the arrow on the floor still follows every centimetre.
        val searching = SpatialSpecReducer.reduce(seated, SpatialAction.FloatInStage)
        assertEquals(34, sentDuringAStep(searching).size)
        assertEquals("a head that trembles sends nothing", false, ViewerPosePolicy.movedEnough(Vec3(0f, 1.6f, 0f), Vec3(0.009f, 1.591f, 0f), searching))
    }

    /** The bedroom of the PICO Emulator: the table is 3.4 m away, 78 degrees to the left of the front of the stage. */
    private val bedroom = SpatialSpecReducer.reduce(
        SpatialSpecState(surfaceViewerPoseAvailable = true),
        SpatialAction.SyncSurfaceProbeOutcome(
            capabilities = G4Fixtures.livingSeated().surfaceCapabilities!!,
            surface = SceneSurfaceCatalog.referenceFallbackTabletop,
            fallbackReason = "TABLE_TOO_FAR",
            discoveryState = SurfaceDiscoveryState.TABLE_TOO_FAR,
            tableCandidates = emptyList(),
            rejectedTableDistanceMeters = 3.395f,
            farTable = SceneSurfaceCatalog.referenceFallbackTabletop.copy(
                surfaceId = "FAR", centerXMeters = -3.32f, elevationYMeters = 0.75f, centerZMeters = -0.70f, widthMeters = 0.341f, depthMeters = 0.342f
            )
        )
    )

    private fun lookingTo(degreesToTheRight: Float) =
        SpatialSpecReducer.reduce(bedroom, SpatialAction.UpdateViewerPose(0f, 0f, true, headingDegrees = degreesToTheRight)).surfaceGuidanceText

    @Test
    fun theWayToATableTooFarIsCountedFromWhereOneLooks() {
        assertEquals("Table 3.4 m away · left (78°) · move 1.0 m closer", bedroom.surfaceGuidanceText)
        assertEquals("Table 3.4 m away · left (78°) · move 1.0 m closer", lookingTo(0f))
        assertEquals("Table 3.4 m away · ahead (0°) · move 1.0 m closer", lookingTo(-78f))
        assertEquals("Table 3.4 m away · ahead-left (28°) · move 1.0 m closer", lookingTo(-50f))
        assertEquals("Table 3.4 m away · behind-left (138°) · move 1.0 m closer", lookingTo(60f))
        // Past the half turn, the shorter way is the other one.
        assertEquals("Table 3.4 m away · behind-right (172°) · move 1.0 m closer", lookingTo(110f))
        // A lost head has no way to anywhere. It keeps the last direction for the moment it is back.
        val lost = SpatialSpecReducer.reduce(
            SpatialSpecReducer.reduce(bedroom, SpatialAction.UpdateViewerPose(0f, 0f, true, headingDegrees = -78f)),
            SpatialAction.UpdateViewerPose(0f, 0f, false)
        )
        assertEquals(null, lost.surfaceGuidanceText)
        val back = SpatialSpecReducer.reduce(lost, SpatialAction.UpdateViewerPose(0f, 0f, true))
        assertEquals("Table 3.4 m away · ahead (0°) · move 1.0 m closer", back.surfaceGuidanceText)
    }

    @Test
    fun theDirectionOfTheGazeIsSentOnlyWhileATableIsTooFar() {
        assertTrue(ViewerPosePolicy.turnedEnough(0f, 6f, bedroom))
        assertTrue("across the half turn", ViewerPosePolicy.turnedEnough(178f, -176f, bedroom))
        assertEquals("a head that trembles", false, ViewerPosePolicy.turnedEnough(0f, 3f, bedroom))
        assertEquals("a head that trembles, behind", false, ViewerPosePolicy.turnedEnough(179f, -179f, bedroom))
        assertEquals("on a table, nothing needs it", false, ViewerPosePolicy.turnedEnough(0f, 90f, G4Fixtures.livingSeated()))
        assertEquals("nor without any table", false, ViewerPosePolicy.turnedEnough(0f, 90f, SpatialSpecState()))
    }

    @Test
    fun theDirectionOfTheGazeIsHorizontal() {
        assertEquals(0f, ViewerPosePolicy.headingDegrees(Vec3(0f, -0.5f, -0.86f), last = 40f), 0.01f)
        assertEquals(90f, ViewerPosePolicy.headingDegrees(Vec3(1f, 0f, 0f), last = 0f), 0.01f)
        assertEquals(-45f, ViewerPosePolicy.headingDegrees(Vec3(-0.5f, -0.7f, -0.5f), last = 0f), 0.01f)
        assertEquals("straight down there is none", 40f, ViewerPosePolicy.headingDegrees(Vec3(0.05f, -0.99f, 0.05f), last = 40f), 0f)
    }

    @Test
    fun theArrowOnTheFloorLiesWhereOneLooksAndPointsToTheTable() {
        val table = SceneSurfaceCatalog.referenceFallbackTabletop.copy(centerXMeters = -3.32f, centerZMeters = -0.70f)
        val eye = Vec3(0f, 1.64f, 0f)
        // Before the head turns: where it was.
        val first = FloorArrowPolicy.place(eye, 0f, table)
        assertEquals(0.30f, first.start.x, 0.001f)
        assertEquals(-3.00f, first.start.z, 0.001f)
        assertEquals(0.30f - 1.60f * 0.9785f, first.tip.x, 0.002f)
        assertEquals(-3.00f - 1.60f * 0.2063f, first.tip.z, 0.002f)
        for (heading in -180..180 step 10) {
            val arrow = FloorArrowPolicy.place(eye, heading.toFloat(), table)
            val seen = ViewerPosePolicy.headingDegrees(arrow.start - eye, last = 999f) - heading
            assertTrue("looking to $heading, the arrow starts $seen degrees aside", abs((seen + 540f) % 360f - 180f) < 32f)
            val way = arrow.tip - arrow.start
            assertEquals("it points to the table", 1f, (way.x * -3.32f + way.z * -0.70f) / (hypot(way.x, way.z) * hypot(3.32f, 0.70f)), 0.0001f)
            val along = (arrow.tip.x * -3.32f + arrow.tip.z * -0.70f) / hypot(3.32f, 0.70f)
            assertTrue("looking to $heading, it ends $along m on the way to a table 3.39 m away", along < 3.39f - 0.3f)
        }
        // A table far ahead, as in the museum: 3 m ahead, as before.
        assertEquals(-3.00f, FloorArrowPolicy.place(eye, 0f, table.copy(centerXMeters = 0f, centerZMeters = -14.5f)).start.z, 0.001f)
    }

    // GPT's review of 26 December, point 6.
    @Test
    fun aRescanMustNotDisableFarTableGuidance() {
        val afterScan = SpatialSpecReducer.reduce(bedroom, SpatialAction.SnapToSurface(bedroom.detectedSurface))
        assertFalse(afterScan.isSurfaceLocked)
        assertTrue(ViewerPosePolicy.turnedEnough(0f, -78f, afterScan))
    }
}
