package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.LookDownGuidePolicy
import com.yannabadie.spatialspeccopilot.model.LookDownGuideState
import com.yannabadie.spatialspeccopilot.model.PartHighlightPolicy
import com.yannabadie.spatialspeccopilot.model.PartMeshMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class G3M1B2RegressionTest {
    @Test
    fun losePoseSuspendsGuideThenRestoresOnlyAfterDwell() {
        var guide = LookDownGuidePolicy.update(LookDownGuideState(), 0L, true, true, true, 0f)
        guide = LookDownGuidePolicy.update(guide, 1000L, true, true, true, 0f)
        assertTrue("guide visible while seated with pose", guide.visible)
        val poseLost = LookDownGuidePolicy.update(guide, 1500L, true, true, false, 0f)
        assertFalse("pose loss must suspend the guide", poseLost.visible)
        val afterReturn = LookDownGuidePolicy.update(poseLost, 2000L, true, true, true, 0f)
        assertFalse("dwell restarts after pose return", afterReturn.visible)
        val restored = LookDownGuidePolicy.update(afterReturn, 3000L, true, true, true, 0f)
        assertTrue(restored.visible)
        val floating = LookDownGuidePolicy.update(restored, 3500L, false, true, true, 0f)
        assertFalse("floating view must suppress the seated guide", floating.visible)
    }

    @Test
    fun usdzAndProceduralSelectionHoverUseDistinctFeedbackWithoutScaleChange() {
        val usdzSelected = PartHighlightPolicy.evaluate(PartMeshMode.USDZ_PBR, isSelected = true, isHovered = false)
        assertFalse("USDZ has no single procedural material to tint", usdzSelected.usesMaterialEmissive)
        assertTrue(usdzSelected.usesSelectionReticle)
        assertFalse(usdzSelected.usesHoverHalo)
        val usdzHover = PartHighlightPolicy.evaluate(PartMeshMode.USDZ_PBR, isSelected = false, isHovered = true)
        assertFalse(usdzHover.usesMaterialEmissive)
        assertTrue(usdzHover.usesHoverHalo)
        val procSelected = PartHighlightPolicy.evaluate(PartMeshMode.PROCEDURAL_FALLBACK, isSelected = true, isHovered = false)
        assertTrue(procSelected.usesMaterialEmissive)
        assertTrue(procSelected.usesSelectionReticle)
        val procHover = PartHighlightPolicy.evaluate(PartMeshMode.PROCEDURAL_FALLBACK, isSelected = false, isHovered = true)
        assertTrue(procHover.usesMaterialEmissive)
        assertTrue(procHover.usesHoverHalo)
    }
}
