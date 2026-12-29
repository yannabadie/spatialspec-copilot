package com.yannabadie.spatialspeccopilot.model

import kotlin.math.abs

/** One proposed part position drawn as a ghost while a Gemini proposal is pending. */
data class AiGhost(
    val partId: PartId,
    val position: Vec3,
    val sizeMeters: Vec3,
    val verdict: AiVerdict,
    val color: RgbaColor
) {
    /** The verdict word always travels with the colour so colour is never the only signal. */
    val verdictWord: String
        get() = verdict.name
}

/**
 * Pure ghost policy: the avionics bay and the LiDAR turret, each only when the proposal moves it, at their exact
 * displayed position in assembled, exploded or isolated views, whole in a section cut, never
 * for OUT_OF_RANGE.
 */
object AiGhostPolicy {
    val VERIFIED_COLOR: RgbaColor = RgbaColor(0.06f, 0.78f, 0.45f, 0.36f)
    val PARTIAL_COLOR: RgbaColor = RgbaColor(0.96f, 0.62f, 0.06f, 0.40f)
    val REJECTED_COLOR: RgbaColor = RgbaColor(0.86f, 0.15f, 0.15f, 0.42f)

    private val GHOST_PARTS: List<PartId> = listOf(PartId.AVIONICS_BAY, PartId.LIDAR_DOME)

    /** A shorter move is not a move: a box around a part that stays reads as if it went somewhere. */
    private const val SMALLEST_METERS = 0.0005f
    private const val EDGE_METERS = 0.003f

    /** The twelve edges of a ghost as thin bars, centre and size around the middle of its box: tinted glass alone is hard to see on a dark part. */
    fun edges(size: Vec3, width: Float = EDGE_METERS): List<Pair<Vec3, Vec3>> {
        val ends = listOf(-0.5f, 0.5f)
        return ends.flatMap { a ->
            ends.flatMap { b ->
                listOf(
                    Vec3(0f, a * size.y, b * size.z) to Vec3(size.x + width, width, width),
                    Vec3(a * size.x, 0f, b * size.z) to Vec3(width, size.y + width, width),
                    Vec3(a * size.x, b * size.y, 0f) to Vec3(width, width, size.z + width)
                )
            }
        }
    }

    fun colorFor(verdict: AiVerdict): RgbaColor = when (verdict) {
        AiVerdict.VERIFIED -> VERIFIED_COLOR
        AiVerdict.PARTIAL -> PARTIAL_COLOR
        AiVerdict.REJECTED -> REJECTED_COLOR
    }

    fun evaluate(state: SpatialSpecState): List<AiGhost> {
        val proposal = state.pendingProposal ?: return emptyList()
        val ai = proposal.ai ?: return emptyList()
        if (ai.refusals.contains(AiRefusal.OUT_OF_RANGE)) return emptyList()
        val proposedCase = proposal.caseSpec ?: return emptyList()
        val currentCase = EffectiveGeometry.caseForState(state)
        return GHOST_PARTS.mapNotNull { partId ->
            if (!state.isPartVisible(partId)) return@mapNotNull null
            if (!state.sectionSliceFor(partId).visible) return@mapNotNull null
            val displayed = state.displayOffsetFor(partId)
            val proposed = EffectiveGeometry.boxFor(
                caseSpec = proposedCase,
                partId = partId,
                explodeFactor = 0f,
                designVariant = state.designVariant
            )
            val current = EffectiveGeometry.boxFor(
                caseSpec = currentCase,
                partId = partId,
                explodeFactor = 0f,
                designVariant = state.designVariant
            )
            val way = proposed.centerMeters - current.centerMeters
            if (maxOf(abs(way.x), abs(way.y), abs(way.z)) <= SMALLEST_METERS) return@mapNotNull null
            AiGhost(
                partId = partId,
                position = displayed + way,
                sizeMeters = proposed.sizeMeters,
                verdict = ai.verdict,
                // The answer is right and the place is not: the box is green up to the usable line, and what goes past it is drawn in red over it.
                color = if (state.refusedHere && !state.engineerTools) VERIFIED_COLOR else colorFor(ai.verdict)
            )
        }
    }
}
