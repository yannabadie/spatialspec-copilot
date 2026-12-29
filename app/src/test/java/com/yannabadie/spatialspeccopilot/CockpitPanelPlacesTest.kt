package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.CockpitLayout
import com.yannabadie.spatialspeccopilot.model.CockpitPanelId
import com.yannabadie.spatialspeccopilot.model.CockpitPanelLayout
import com.yannabadie.spatialspeccopilot.model.HeadPose
import com.yannabadie.spatialspeccopilot.model.PanelPlace
import com.yannabadie.spatialspeccopilot.model.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The panels are placed again at each sample of the head, apart from everything else that is drawn. The places below were read in the PICO
 * Emulator while the whole stage was still drawn again at each sample: they must not move.
 */
class CockpitPanelPlacesTest {
    private val onTheTable = CockpitLayout(pivot = Vec3(0.1899f, 0.7324f, -0.9117f), seated = true)
    private val floating = CockpitLayout(pivot = Vec3(-0.02f, 1.43f, -1.40f), seated = false)
    private fun headAt(x: Float) = HeadPose(position = Vec3(x, 1.65f, -0.256f), forward = Vec3(0f, 0f, -1f))

    private fun assertPlaces(expected: String, places: Map<CockpitPanelId, PanelPlace>) {
        val rows = expected.trim().lines().map { it.trim().split(Regex("\\s+")) }
        assertEquals("every panel has a place", CockpitPanelId.entries.toSet(), places.keys)
        assertEquals(places.size, rows.size)
        for (row in rows) {
            val panel = CockpitPanelId.valueOf(row[0])
            val (x, y, z, pitch, yaw) = row.subList(1, 6).map { it.toFloat() }
            val place = places.getValue(panel)
            assertEquals("$panel x", x, place.position.x, 0.0003f)
            assertEquals("$panel y", y, place.position.y, 0.0003f)
            assertEquals("$panel z", z, place.position.z, 0.0003f)
            assertEquals("$panel pitch", pitch, place.euler.first, 0.03f)
            assertEquals("$panel yaw", yaw, place.euler.second, 0.03f)
            assertEquals("$panel roll", 0f, place.euler.third, 0f)
            assertEquals("$panel scale", row[6].toFloat(), place.scale, 0.001f)
        }
    }

    @Test
    fun onATableThePanelsStandWhereTheyStoodAroundTheModule() {
        assertPlaces(
            """
            HEADER      0.2606 1.1955 -1.1557 -25.88 -16.15 0.576
            VERDICT     0.2183 1.0825 -1.0098 -35.87 -16.15 0.942
            ONBOARDING  0.2111 1.0632 -0.9849 -37.71 -16.15 0.606
            SIGN_OFF    0.2152 1.0743 -0.9991 -36.66 -16.15 0.942
            INSPECTOR  -0.2506 0.9199 -0.9180 -52.21 -16.15 0.648
            COPILOT     0.5656 0.9199 -0.6816 -52.21 -16.15 0.606
            GAZE_BAR    0.0750 0.6994 -0.5150 -74.16 -16.15 0.602
            """,
            CockpitPanelLayout.places(onTheTable, headAt(0f))
        )
        // The head 40 cm to the right: the same panels, seen from there.
        assertPlaces(
            """
            HEADER      0.1125 1.1977 -1.1532 -25.64 17.77 0.579
            VERDICT     0.1589 1.0836 -1.0084 -35.63 17.77 0.946
            ONBOARDING  0.1668 1.0641 -0.9837 -37.48 17.77 0.608
            SIGN_OFF    0.1623 1.0753 -0.9978 -36.42 17.77 0.946
            INSPECTOR  -0.1805 0.9195 -0.6699 -51.97 17.77 0.650
            COPILOT     0.6318 0.9195 -0.9302 -51.97 17.77 0.608
            GAZE_BAR    0.3162 0.6969 -0.5175 -73.93 17.77 0.604
            """,
            CockpitPanelLayout.places(onTheTable, headAt(0.4f))
        )
    }

    @Test
    fun withoutATableTheHeadMovesNoPanel() {
        val places = CockpitPanelLayout.places(floating, headAt(0f))
        assertPlaces(
            """
            HEADER     -0.02 2.05 -1.48  8   0 1.50
            VERDICT    -0.02 1.84 -1.48  4   0 1.15
            ONBOARDING -0.02 1.85 -1.48  7   0 1.45
            SIGN_OFF   -0.02 1.88 -1.48  6   0 1.45
            INSPECTOR  -0.64 1.43 -1.48  0  18 1.44
            COPILOT     0.46 1.39 -1.48  0 -18 1.45
            GAZE_BAR   -0.02 0.86 -1.48 -8   0 1.60
            """,
            places
        )
        for (head in listOf(headAt(0.2f), headAt(-1f), null)) assertEquals(places, CockpitPanelLayout.places(floating, head))
    }

    @Test
    fun onATableWhileTheHeadIsUnknownThePanelsKeepTheirUsualPlacesAroundTheModule() {
        // The module 20 cm to the right, 70 cm lower and 50 cm nearer than in the air: so are the panels.
        assertPlaces(
            """
            HEADER      0.18 1.35 -0.98  8   0 1.50
            VERDICT     0.18 1.14 -0.98  4   0 1.15
            ONBOARDING  0.18 1.15 -0.98  7   0 1.45
            SIGN_OFF    0.18 1.18 -0.98  6   0 1.45
            INSPECTOR  -0.60 0.73 -0.98  0  18 1.55
            COPILOT     0.88 0.73 -0.98  0 -18 1.45
            GAZE_BAR    0.18 0.40 -0.98 -8   0 1.60
            """,
            CockpitPanelLayout.places(CockpitLayout(pivot = Vec3(0.18f, 0.73f, -0.90f), seated = true), head = null)
        )
    }

    @Test
    fun onATableEachStepOfTheHeadMovesThePanelsByAsLittle() {
        // Half a millimetre at a time, as a headset reports it: no panel waits, and none moves by more than the head does.
        val steps = (0..800).map { CockpitPanelLayout.places(onTheTable, headAt(it * 0.0005f)) }
        for (panel in CockpitPanelId.entries) {
            val moves = steps.zipWithNext { a, b ->
                val d = b.getValue(panel).position - a.getValue(panel).position
                maxOf(abs(d.x), abs(d.y), abs(d.z))
            }
            assertTrue("$panel waited", moves.all { it > 0f })
            assertTrue("$panel jumped by ${moves.max()} m", moves.all { it < 0.0005f })
        }
    }

    @Test
    fun theDimensionCardsTurnToTheEyeWithThePanels() {
        val point = onTheTable.pivot + Vec3(-0.16f, 0.12f, 0.05f)
        for (degrees in 0 until 360 step 15) {
            val around = Math.toRadians(degrees.toDouble())
            val eye = onTheTable.pivot + Vec3(0.8f * sin(around).toFloat(), 0.75f, 0.8f * cos(around).toFloat())
            val card = CockpitPanelLayout.card(point, onTheTable.pivot, HeadPose(eye, Vec3(0f, 0f, -1f)))
            val (pitch, yaw, roll) = card.euler.toList().map { Math.toRadians(it.toDouble()) }
            val front = Vec3((sin(yaw) * cos(pitch)).toFloat(), (-sin(pitch)).toFloat(), (cos(yaw) * cos(pitch)).toFloat())
            val toEye = eye - card.position
            val facing = (front.x * toEye.x + front.y * toEye.y + front.z * toEye.z) / length(toEye)
            assertTrue("from $degrees degrees the card shows its face: $facing", facing > 0.96f)
            assertEquals(0.0, roll, 0.0)
            assertTrue("it stands on the side of the eye", length(toEye) < length(eye - point) - 0.02f)
            assertEquals("6 cm from its point", 0.06f, length(card.position - point), 0.0005f)
            assertEquals("like the panels", CockpitPanelLayout.places(onTheTable, HeadPose(eye, Vec3(0f, 0f, -1f)))
                .getValue(CockpitPanelId.COPILOT).euler.second, card.euler.second, 0.1f)
        }
    }

    @Test
    fun fromTheFrontAndInTheAirTheDimensionCardsStayWhereTheyWere() {
        val point = Vec3(-0.18f, 1.52f, -1.35f)
        val before = PanelPlace(point + Vec3(0f, 0f, 0.06f), Triple(0f, 0f, 0f), 1f)
        assertEquals(before, CockpitPanelLayout.card(point, floating.pivot, head = null))
        val inFront = CockpitPanelLayout.card(point, onTheTable.pivot, HeadPose(onTheTable.pivot + Vec3(0f, 0f, 0.9f), Vec3(0f, 0f, -1f)))
        assertEquals(0f, length(inFront.position - before.position), 0.0001f)
        for (angle in inFront.euler.toList()) assertEquals(0f, angle, 0.0001f)
    }

    private fun length(v: Vec3) = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)

    @Test
    fun geminisOpenCardOnlyChangesTheCopilot() {
        val usual = CockpitPanelLayout.places(onTheTable, headAt(0f))
        val reading = CockpitPanelLayout.places(onTheTable.copy(reading = true), headAt(0f))
        for (panel in CockpitPanelId.entries - CockpitPanelId.COPILOT) assertEquals(usual[panel], reading[panel])
        assertNotEquals(usual[CockpitPanelId.COPILOT], reading[CockpitPanelId.COPILOT])
        assertEquals(CockpitPanelLayout.places(floating, headAt(0f)), CockpitPanelLayout.places(floating.copy(reading = true), headAt(0f)))
    }
}
