package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.PartRenderScalePolicy
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Test

class PartRenderScalePolicyTest {

    @Test
    fun selectedAndHoveredPartKeepThePlannedScale() {
        val selections = listOf(
            PartId.AVIONICS_BAY to null,
            null to PartId.AVIONICS_BAY,
            PartId.AVIONICS_BAY to PartId.AVIONICS_BAY
        )
        selections.forEach { (selected, hovered) ->
            val state = SpatialSpecState(
                selectedPartId = selected ?: PartId.CORE_MANIFOLD,
                hoveredPartId = hovered,
                assemblyScale = 0.65f,
                explodeFactor = 0f,
                sectionCutEnabled = false
            )
            val local = PartRenderScalePolicy.localScale(state, PartId.AVIONICS_BAY)
            assertEquals("selected=$selected hovered=$hovered local X", 1f, local.x, 0.0001f)
            assertEquals("selected=$selected hovered=$hovered local Y", 1f, local.y, 0.0001f)
            assertEquals("selected=$selected hovered=$hovered local Z", 1f, local.z, 0.0001f)
            assertEquals(
                "effective world scale must remain the planned 0.65x",
                0.65f,
                local.x * state.assemblyScale,
                0.0001f
            )
        }
    }
}
