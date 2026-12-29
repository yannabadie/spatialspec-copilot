package com.yannabadie.spatialspeccopilot.model

/** Sizes of the in-scene sign and of its texts, in dp and sp. */
object SceneSignLayout {
    const val WIDTH_DP: Float = 660f
    const val SIDE_PADDING_DP: Float = 18f
    const val EDGE_PADDING_DP: Float = 10f

    /** The panel that carries the sign keeps one size, and the sign grows around the middle of it: nothing else in the scene moves. */
    const val PANEL_HEIGHT_DP: Float = 172f
    private const val USUAL_HEIGHT_DP = 150f
    private const val SHORTEST_TITLE = 12

    const val SOURCE_SP: Float = 22f
    const val SOURCE_SPACE_DP: Float = 4f
    const val GAP_SP: Float = 24f
    const val GAP_SPACE_DP: Float = 3f

    /** Up to 34 characters, the title takes one line in large letters. Two words, as « NOT HERE », take larger ones. */
    fun titleSp(sign: SceneVerdict): Float = if (hasLongTitle(sign)) 23f else if (sign.primary.length <= SHORTEST_TITLE) 50f else 36f

    fun titleLineSp(sign: SceneVerdict): Float = if (hasLongTitle(sign)) 27f else if (sign.primary.length <= SHORTEST_TITLE) 56f else 41f

    private fun hasLongTitle(sign: SceneVerdict): Boolean = sign.primary.length > 34

    /** An accepted answer has its source and both gaps under its title, and a module that the table stops says so there: one line more than the other signs. */
    fun heightDp(sign: SceneVerdict): Float = if (sign.secondary != null && sign.gaps.isNotEmpty()) PANEL_HEIGHT_DP else USUAL_HEIGHT_DP
}
