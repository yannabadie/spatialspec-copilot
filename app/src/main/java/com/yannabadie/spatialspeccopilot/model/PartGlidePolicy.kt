package com.yannabadie.spatialspeccopilot.model

import kotlin.math.abs

/**
 * A move that a person has just approved, on its way in the drawing. The state and the measures are already those of the new plan: only the
 * drawing of the part still goes from where it was, [gap] away, to its place [to]. The sign of the answer stays until then ([SignOnTheWay]).
 */
data class PartGlide(val to: Vec3, val gap: Vec3, val seconds: Float = 0f) {
    /** What is left of the way: all of it at first, nothing after [PartGlidePolicy.SECONDS], without a jolt at either end. */
    val left: Vec3
        get() {
            val way = (seconds / PartGlidePolicy.SECONDS).coerceIn(0f, 1f)
            return gap * (1f - way * way * (3f - 2f * way))
        }

    /** Where the part is drawn now. */
    val place: Vec3 get() = to + left
    val landed: Boolean get() = seconds >= PartGlidePolicy.SECONDS
}

/**
 * The sign of the answer, [before] `Apply`, kept over the parts while they go to their places, and the one that comes [after] it. From the press
 * on, every number is the approved plan's, on the panel as on the pins, and so are those of this sign: « Proposed » leaves when the parts are
 * there.
 */
data class SignOnTheWay(val before: SceneVerdict, val after: SceneVerdict) {
    companion object {
        /**
         * What is left of [kept] once the stage went from [before] to [now], with the parts of [glides] on their way. Nothing when the open answer
         * had no sign of its own: the sign was still that of the plan it replaces, with the old numbers. Nothing as soon as another change has
         * touched the sign: it says what the stage is, and the old one does not come back. Nothing either when parts leave the table with the
         * plan, since they go at once.
         */
        fun next(kept: SignOnTheWay?, before: SpatialSpecState, now: SpatialSpecState, glides: Map<PartId, PartGlide>): SignOnTheWay? {
            if (glides.isEmpty()) return kept?.takeIf { it.after == SceneVerdictPolicy.evaluate(now) }
            val ofTheAnswer = SceneVerdictPolicy.evaluate(before) != SceneVerdictPolicy.evaluate(before.copy(pendingProposal = null))
            return SignOnTheWay(SceneVerdictPolicy.evaluate(before), SceneVerdictPolicy.evaluate(now))
                .takeIf { ofTheAnswer && it.before.visible && before.isolatedPartIds == now.isolatedPartIds }
        }
    }
}

object PartGlidePolicy {
    const val SECONDS = 0.5f

    /** The parts to draw on their way from [before] to [after]: those that a plan just approved has moved. Any other change is drawn at once. */
    fun starts(before: SpatialSpecState, after: SpatialSpecState): Map<PartId, PartGlide> {
        if (SpatialSpecReducer.diagnosisDecision(before, after, SpatialAction.ConfirmCopilotProposal) != "APPLIED") return emptyMap()
        return PartId.entries.filter { isDrawn(it, before) && isDrawn(it, after) }.associateWith { part ->
            val to = after.drawnOffsetFor(part)
            PartGlide(to, before.drawnOffsetFor(part) - to)
        }.filterValues { maxOf(abs(it.gap.x), abs(it.gap.y), abs(it.gap.z)) > SMALLEST_METERS }
    }

    /**
     * The [glide] of a [part] once the stage is [now]. Null when something has sent the part elsewhere, or hidden it, meanwhile: the rest of the
     * old way would take it past its new place, so it is drawn there at once.
     */
    fun onItsWay(glide: PartGlide, part: PartId, now: SpatialSpecState): PartGlide? =
        glide.takeIf { isDrawn(part, now) && now.drawnOffsetFor(part) == it.to }

    /** Where a [pin] is drawn: with its part, while the part is on its way. */
    fun drawn(pin: MeasurementPinSpec, glides: Map<PartId, PartGlide>): MeasurementPinSpec {
        val left = glides[pin.partId]?.left ?: return pin
        return pin.copy(worldAnchorOffset = pin.worldAnchorOffset + left, worldCalloutOffset = pin.worldCalloutOffset + left)
    }

    private fun isDrawn(part: PartId, state: SpatialSpecState) = state.isPartVisible(part) && state.sectionSliceFor(part).visible

    /** Nobody sees a shorter way. */
    private const val SMALLEST_METERS = 0.0005f
}
