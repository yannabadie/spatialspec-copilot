package com.yannabadie.spatialspeccopilot.model

/** Visual feedback channels available for each mesh implementation. */
data class PartHighlightFeedback(
    val usesMaterialEmissive: Boolean,
    val usesSelectionReticle: Boolean,
    val usesHoverHalo: Boolean
)

/**
 * Selects the selection/hover feedback channels without changing render scale.
 * USDZ PBR assets do not expose the single procedural material, so their selection is carried
 * by the 3D selection reticle and their hover by the gaze/hover halo; the procedural fallback
 * additionally tints its shared material through emissive colour.
 */
object PartHighlightPolicy {
    fun evaluate(
        mode: PartMeshMode,
        isSelected: Boolean,
        isHovered: Boolean
    ): PartHighlightFeedback = when (mode) {
        PartMeshMode.USDZ_PBR -> PartHighlightFeedback(
            usesMaterialEmissive = false,
            usesSelectionReticle = isSelected,
            usesHoverHalo = isHovered
        )
        PartMeshMode.PROCEDURAL_FALLBACK -> PartHighlightFeedback(
            usesMaterialEmissive = isSelected || isHovered,
            usesSelectionReticle = isSelected,
            usesHoverHalo = isHovered
        )
    }
}
