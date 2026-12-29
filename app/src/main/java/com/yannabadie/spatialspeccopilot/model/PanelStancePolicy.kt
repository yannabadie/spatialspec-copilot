package com.yannabadie.spatialspeccopilot.model

import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * The head pose from which the panels around a module on a table are placed. They are placed from [eye], which goes to [goal]: the two are
 * the same at rest. While [following], the goal is the head itself.
 */
data class PanelStance(
    val eye: HeadPose,
    val goal: HeadPose = eye,
    val speed: Vec3 = Vec3(0f, 0f, 0f),
    val following: Boolean = false
) {
    val resting: Boolean get() = !following && eye == goal
}

/**
 * A head on a headset never stops moving. Panels that went with it fled the hand that aimed at them, and drew back from whoever leaned
 * closer to read them. They rest until the head is [REST_METERS] away, or sees the module [REST_DEGREES] from there. They then glide for
 * about half a second to their places for the head, and rest again.
 */
object PanelStancePolicy {
    const val REST_METERS = 0.15f
    const val REST_DEGREES = 12f

    /** This close to the head, the goal stays where it is: the panels slow down and rest even if the head drifts on. */
    private const val LANDING_METERS = 0.03f

    /** Pace of the glide. It starts and ends without a jolt, and covers 15 cm in half a second. */
    private const val PACE_PER_SECOND = 14f
    private const val ARRIVED_METERS = 0.001f
    private const val ARRIVED_METERS_PER_SECOND = 0.03f

    /** Whether panels at rest must leave their places. Nothing moves under a hand that presses or pulls. */
    fun mustMove(stance: PanelStance, head: HeadPose, pivot: Vec3, handBusy: Boolean): Boolean =
        !handBusy && isFar(stance.goal.position, head.position, pivot)

    /** The stance [seconds] later. */
    fun next(stance: PanelStance, head: HeadPose, pivot: Vec3, seconds: Float, handBusy: Boolean): PanelStance {
        if (handBusy) return if (stance.resting) stance else PanelStance(stance.eye)
        val following = if (stance.following) {
            length(head.position - stance.eye.position) > LANDING_METERS
        } else {
            isFar(stance.goal.position, head.position, pivot)
        }
        val goal = if (following || stance.following) head else stance.goal
        if (!following && stance.eye == goal) return PanelStance(goal)
        // A spring without a rebound, solved for the whole step: the same glide at any number of frames per second.
        val gap = stance.eye.position - goal.position
        val pull = stance.speed + gap * PACE_PER_SECOND
        val fade = exp(-PACE_PER_SECOND * seconds)
        val left = (gap + pull * seconds) * fade
        val speed = (stance.speed - pull * (PACE_PER_SECOND * seconds)) * fade
        val arrived = !following && length(left) < ARRIVED_METERS && length(speed) < ARRIVED_METERS_PER_SECOND
        return if (arrived) PanelStance(goal) else PanelStance(HeadPose(goal.position + left, goal.forward), goal, speed, following)
    }

    private fun isFar(from: Vec3, head: Vec3, pivot: Vec3): Boolean =
        length(head - from) > REST_METERS || degreesBetween(pivot - from, pivot - head) > REST_DEGREES

    private fun degreesBetween(a: Vec3, b: Vec3): Float {
        val lengths = length(a) * length(b)
        if (lengths < 0.0001f) return 0f
        val cosine = (a.x * b.x + a.y * b.y + a.z * b.z) / lengths
        return Math.toDegrees(acos(cosine.coerceIn(-1f, 1f)).toDouble()).toFloat()
    }

    private fun length(v: Vec3): Float = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
}

/** Whether a hand presses a panel or pulls the model. A press whose end is never heard stops counting after [FORGOTTEN_MS]. */
class BusyHand {
    private var untilMs = 0L

    /** To call at each event of the press or of the pull. */
    fun presses(nowMs: Long) {
        untilMs = nowMs + FORGOTTEN_MS
    }

    fun lets(nowMs: Long) {
        untilMs = nowMs
    }

    fun isBusy(nowMs: Long): Boolean = nowMs < untilMs

    private companion object {
        const val FORGOTTEN_MS = 2_000L
    }
}
