package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Test

class AiCardRoundingTest {

    @Test
    fun p10BestGapFloorsToTenthAndDisplayedNumbersAddUp() {
        val fixture = AiTestFixtures.case("P10")
        val proposal = AiProposalBuilder.build(
            SpatialSpecState(),
            fixture.exchange,
            fixture.request,
            AiTestFixtures.verified(fixture)
        ).proposal
        val lines = AiCardText.refusalLines(proposal).map { it.text }
        assertEquals(
            listOf(
                "Refused: best possible 32.2 mm, you asked for 60.0 mm (27.8 mm short)."
            ),
            lines
        )
        // The displayed numbers must add up: best 32.2 + shortfall 27.8 = request 60.0.
        val line = lines.single()
        val best = Regex("best possible ([0-9.]+) mm").find(line)!!.groupValues[1].toDouble()
        val asked = Regex("asked for ([0-9.]+) mm").find(line)!!.groupValues[1].toDouble()
        val short = Regex("\\(([0-9.]+) mm short\\)").find(line)!!.groupValues[1].toDouble()
        assertEquals(asked, best + short, 0.0001)
    }
}
