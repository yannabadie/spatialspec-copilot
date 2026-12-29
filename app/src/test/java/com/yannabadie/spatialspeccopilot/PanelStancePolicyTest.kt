package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.BusyHand
import com.yannabadie.spatialspeccopilot.model.CockpitLayout
import com.yannabadie.spatialspeccopilot.model.CockpitPanelId
import com.yannabadie.spatialspeccopilot.model.CockpitPanelLayout
import com.yannabadie.spatialspeccopilot.model.HeadPose
import com.yannabadie.spatialspeccopilot.model.PanelStance
import com.yannabadie.spatialspeccopilot.model.PanelStancePolicy
import com.yannabadie.spatialspeccopilot.model.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * On a headset the head moves all the time. The panels went with it: 40 cm to the side moved the Copilot panel by 26 cm and turned it by
 * 34 degrees, so it fled the hand that aimed at it, and leaning closer to read it pushed it away.
 */
class PanelStancePolicyTest {
    private val module = Vec3(0.1899f, 0.7324f, -0.9117f)
    private val start = head(0f, 1.65f, -0.256f)
    private fun head(x: Float, y: Float, z: Float) = HeadPose(Vec3(x, y, z), Vec3(0f, 0f, -1f))
    private fun HeadPose.movedBy(x: Float = 0f, y: Float = 0f, z: Float = 0f) = copy(position = position + Vec3(x, y, z))
    private fun Vec3.length() = sqrt(x * x + y * y + z * z)

    /** One place of the stance for each frame, while the head goes where [headAt] says, as the stage moves them: a glide starts only if it must. */
    private fun play(
        seconds: Float,
        framesPerSecond: Int = 90,
        from: PanelStance = PanelStance(start),
        handBusy: (Float) -> Boolean = { false },
        headAt: (Float) -> HeadPose
    ): List<PanelStance> {
        val step = 1f / framesPerSecond
        val all = mutableListOf(from)
        for (i in 1..(seconds * framesPerSecond).toInt()) {
            val now = i * step
            val last = all.last()
            val moves = !last.resting || PanelStancePolicy.mustMove(last, headAt(now), module, handBusy(now))
            all += if (moves) PanelStancePolicy.next(last, headAt(now), module, step, handBusy(now)) else last
        }
        return all
    }

    private fun List<PanelStance>.steps() = zipWithNext { a, b -> (b.eye.position - a.eye.position).length() }

    @Test
    fun aHeadThatSwaysOrLeansMovesNoPanel() {
        val sway = play(10f) { start.movedBy(x = 0.003f * sin(2 * PI.toFloat() * it)) }
        assertTrue("a seated head sways by 3 mm", sway.all { it.eye == start })
        for (lean in listOf(start.movedBy(z = -0.10f), start.movedBy(x = 0.10f), start.movedBy(y = -0.12f), start.movedBy(-0.08f, -0.08f, -0.08f))) {
            val places = play(2f) { t -> start.copy(position = start.position + (lean.position - start.position) * minOf(1f, t)) }
            assertTrue("to read a panel, ${lean.position - start.position}", places.all { it.eye == start })
        }
    }

    @Test
    fun aPersonWhoStepsAsideFindsThePanelsTurnedInHalfASecond() {
        val there = start.movedBy(x = 0.40f)
        val places = play(1.5f) { there }
        val arrived = places.indexOfFirst { it.resting && it.eye == there } / 90f
        assertTrue("arrived after $arrived s", arrived in 0.4f..0.75f)
        assertTrue("they rest there", places.last().resting && places.last().eye == there)
        val steps = places.steps()
        assertTrue("no jolt at the start: ${steps.first()} m in the first frame", steps.first() < 0.012f)
        assertTrue("no jump: ${steps.max()} m in a frame", steps.max() < 0.030f)
        for ((a, b) in steps.zipWithNext()) assertTrue("the pace changes by ${b - a} m in a frame", kotlin.math.abs(b - a) < 0.012f)
    }

    @Test
    fun goingRoundTheModuleCountsAsMuchAsTheDistance() {
        // 40 cm from the module, 10 cm aside is already another side of it.
        val close = head(module.x, module.y + 0.10f, module.z + 0.40f)
        val aside = close.movedBy(x = 0.10f)
        assertTrue(PanelStancePolicy.mustMove(PanelStance(close), aside, module, handBusy = false))
        assertEquals(aside, play(1.5f, from = PanelStance(close)) { aside }.last().eye)
        // The same 10 cm towards the module are not.
        assertFalse(PanelStancePolicy.mustMove(PanelStance(close), close.movedBy(z = -0.10f), module, handBusy = false))
    }

    @Test
    fun nothingMovesUnderAHandAndThePanelsFollowOnceItLetsGo() {
        val places = play(4f, handBusy = { it < 2f }) { t -> start.movedBy(x = 0.40f * minOf(1f, t)) }
        assertTrue("under the hand", places.take(179).all { it.eye == start })
        assertEquals("afterwards", start.movedBy(x = 0.40f), places.last().eye)
        // A hand that arrives during a glide stops it at once.
        val caught = play(1f, handBusy = { it >= 0.1f }) { start.movedBy(x = 0.40f) }
        val stopped = caught[10].eye
        assertTrue(stopped.position.x in 0.02f..0.38f)
        assertTrue(caught.drop(10).all { it.eye == stopped && it.resting })
    }

    @Test
    fun aSlowDriftMovesThePanelsNowAndThenAndTheyRestInBetween() {
        // 40 cm in 6 s: the panels had moved all along.
        val places = play(8f) { t -> start.movedBy(x = 0.40f * minOf(1f, t / 6f)) }
        val moving = places.steps().count { it > 0f } / 90f
        assertTrue("they moved during $moving s", moving in 0.5f..1.6f)
        assertTrue(places.last().resting)
        assertTrue("never left behind", places.indices.all { i -> (places[i].eye.position.x - 0.40f * minOf(1f, i / 90f / 6f)) > -0.17f })
    }

    @Test
    fun aPersonWhoWalksIsFollowedWithoutStops() {
        val places = play(4f) { t -> start.movedBy(x = 0.8f * minOf(t, 2f)) }
        val walking = places.subList(45, 180)
        assertTrue("no stop", walking.steps().all { it > 0.004f })
        assertTrue("close behind", walking.indices.all { i -> 0.8f * (i + 45) / 90f - walking[i].eye.position.x < 0.20f })
        assertEquals(start.movedBy(x = 1.6f), places.last().eye)
    }

    @Test
    fun thePaceDoesNotDependOnTheNumberOfFrames() {
        val there = start.movedBy(x = 0.30f, z = -0.30f)
        val at = listOf(36, 72, 90, 120).map { fps -> play(0.25f, framesPerSecond = fps) { there }.last().eye.position }
        for (place in at) assertTrue("${(place - at.last()).length()} m apart", (place - at.last()).length() < 0.012f)
    }

    @Test
    fun atRestThePanelsStandWhereTheyStoodForThisHead() {
        // The first places are those of the head at that moment; so are the last ones after each glide.
        val layout = CockpitLayout(module, seated = true)
        for (a in 0 until 360 step 30) {
            val angle = a * PI.toFloat() / 180f
            val there = head(module.x + 0.9f * sin(angle), 1.65f, module.z + 0.9f * cos(angle))
            assertEquals(CockpitPanelLayout.places(layout, there), CockpitPanelLayout.places(layout, PanelStance(there).eye))
            assertEquals(CockpitPanelLayout.places(layout, there), CockpitPanelLayout.places(layout, play(3f) { there }.last().eye))
        }
    }

    @Test
    fun aPanelAimedAtStaysUnderTheRay() {
        // What a hand sees: the Copilot panel during the first 14 cm of a step to the side.
        val layout = CockpitLayout(module, seated = true)
        val places = play(1f) { t -> start.movedBy(x = 0.14f * t) }.map { CockpitPanelLayout.places(layout, it.eye).getValue(CockpitPanelId.COPILOT) }
        assertTrue(places.all { it == places.first() })
    }

    @Test
    fun aPressWhoseEndIsNotHeardIsForgotten() {
        val hand = BusyHand()
        assertFalse(hand.isBusy(1_000L))
        hand.presses(1_000L)
        assertTrue(hand.isBusy(2_900L))
        hand.presses(2_900L)
        assertTrue("it still presses", hand.isBusy(4_800L))
        assertFalse("nothing heard for two seconds", hand.isBusy(5_000L))
        hand.presses(6_000L)
        hand.lets(6_200L)
        assertFalse(hand.isBusy(6_200L))
    }
}
