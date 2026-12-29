package com.yannabadie.spatialspeccopilot

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.yannabadie.spatialspeccopilot.content.sceneGapFill
import com.yannabadie.spatialspeccopilot.content.sceneToneFill
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCases
import com.yannabadie.spatialspeccopilot.model.AvionicsGrabPolicy
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SceneGapLine
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SceneVerdictTone
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The two live clearances printed under the title of the in-scene sign. */
class SceneGapLinesTest {

    private val short = Color(0xFF5F1D08)
    private val emerald = Color(0xFF047857)

    private fun nudgeOutboard(state: SpatialSpecState, millimetres: Int): SpatialSpecState =
        (1..millimetres).fold(state) { current, _ ->
            SpatialSpecReducer.reduce(current, AvionicsGrabPolicy.stepAvionicsX(-1))
        }

    private fun propose(state: SpatialSpecState, id: String): SpatialSpecState =
        SpatialSpecReducer.reduce(state, AiTestFixtures.recorded(id).replay(state)!!)

    private fun assertFitSign(
        state: SpatialSpecState,
        title: String,
        cable: Pair<String, Color>,
        optics: Pair<String, Color>
    ) {
        val verdict = SceneVerdictPolicy.evaluate(state)
        assertTrue(verdict.visible)
        assertEquals(title, verdict.primary)
        val bothPass = cable.second == emerald && optics.second == emerald
        assertEquals("green only when both gaps pass", if (bothPass) SceneVerdictTone.GREEN else SceneVerdictTone.AMBER, verdict.tone)
        assertNull(verdict.secondary)
        assertEquals(listOf(cable, optics), verdict.gaps.map { it.text to sceneGapFill(it) })
    }

    @Test
    fun openingStateFitsTheTableButStaysAmberWithTwoShortGaps() {
        assertFitSign(
            AiTestFixtures.seatedState(),
            title = "FITS THE TABLE · 2 gaps too small",
            cable = "cable gap 19.5 mm · needs 30" to short,
            optics = "LiDAR gap 5.0 mm · needs 25" to short
        )
    }

    @Test
    fun elevenMillimetresOutboardTurnsOnlyTheCableGapGreen() {
        val opening = AiTestFixtures.seatedState()
        assertFitSign(
            nudgeOutboard(opening, 10),
            title = "FITS THE TABLE · 2 gaps too small",
            cable = "cable gap 29.5 mm · needs 30" to short,
            optics = "LiDAR gap 5.0 mm · needs 25" to short
        )
        assertFitSign(
            nudgeOutboard(opening, 11),
            title = "FITS THE TABLE · 1 gap too small",
            cable = "cable gap 30.5 mm · OK" to emerald,
            optics = "LiDAR gap 5.0 mm · needs 25" to short
        )
    }

    @Test
    fun applyingTheFirstRecordedProposalTurnsBothGapsAndTheSignGreen() {
        val opening = AiTestFixtures.seatedState()
        listOf(opening, nudgeOutboard(opening, 11)).forEach { start ->
            assertFitSign(
                SpatialSpecReducer.reduce(propose(start, "REC-1"), SpatialAction.ConfirmCopilotProposal),
                title = "FITS THE TABLE · true size",
                cable = "cable gap 45.0 mm · OK" to emerald,
                optics = "LiDAR gap 30.0 mm · OK" to emerald
            )
        }
    }

    @Test
    fun explodedViewHidesTheGapsUntilThePartsComeBack() {
        val opening = AiTestFixtures.seatedState()
        val exploded = SpatialSpecReducer.reduce(opening, SpatialAction.SetExplodeFactor(0.18f))
        val verdict = SceneVerdictPolicy.evaluate(exploded)
        assertEquals("an amber sign says why, even without the gap lines", "FITS THE TABLE · 2 gaps too small", verdict.primary)
        assertEquals("exploded view 18% fits inside the measured table edge", verdict.secondary)
        assertEquals(SceneVerdictTone.AMBER, verdict.tone)
        assertEquals(emptyList<SceneGapLine>(), verdict.gaps)

        assertFitSign(
            SpatialSpecReducer.reduce(exploded, SpatialAction.SetExplodeFactor(0f)),
            title = "FITS THE TABLE · 2 gaps too small",
            cable = "cable gap 19.5 mm · needs 30" to short,
            optics = "LiDAR gap 5.0 mm · needs 25" to short
        )
    }

    @Test
    fun explodedViewOfAnApprovedLayoutIsGreen() {
        val approved = SpatialSpecReducer.reduce(propose(AiTestFixtures.seatedState(), "REC-1"), SpatialAction.ConfirmCopilotProposal)
        val verdict = SceneVerdictPolicy.evaluate(SpatialSpecReducer.reduce(approved, SpatialAction.SetExplodeFactor(0.18f)))
        assertEquals("FITS THE TABLE · true size", verdict.primary)
        assertEquals("exploded view 18% fits inside the measured table edge", verdict.secondary)
        assertEquals(SceneVerdictTone.GREEN, verdict.tone)
    }

    /** The lines are white; a short one must also stand out from the amber sign around it. */
    @Test
    fun gapLinesStayReadableOnEverySign() {
        fun contrast(a: Color, b: Color): Float {
            val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
            return (light + 0.05f) / (dark + 0.05f)
        }
        listOf(true, false).forEach { ok ->
            val line = sceneGapFill(SceneGapLine("cable gap", ok))
            assertTrue("white on ok=$ok", contrast(Color.White, line) >= 4.5f)
        }
        assertTrue(contrast(sceneGapFill(SceneGapLine("cable gap", ok = false)), sceneToneFill(SceneVerdictTone.AMBER)) >= 2f)
    }

    @Test
    fun scaledAssemblyKeepsTheDesignGapsAndItsScaleOnTheSign() {
        val scaled = AiTestFixtures.seatedState(scale = 0.8f)
        assertFitSign(
            scaled,
            title = "FITS THE TABLE · 0.80x · 2 gaps too small",
            cable = "cable gap 19.5 mm · needs 30" to short,
            optics = "LiDAR gap 5.0 mm · needs 25" to short
        )
        assertFitSign(
            SpatialSpecReducer.reduce(propose(scaled, "REC-1"), SpatialAction.ConfirmCopilotProposal),
            title = "FITS THE TABLE · 0.80x",
            cable = "cable gap 45.0 mm · OK" to emerald,
            optics = "LiDAR gap 30.0 mm · OK" to emerald
        )
    }

    @Test
    fun otherSignsCarryNoGapLine() {
        val opening = AiTestFixtures.seatedState()
        val bedside = AiTestFixtures.roundTable(0.318f, "PICO-MESH-BEDSIDE")
        val others = mapOf(
            "floating stage" to SpatialSpecState(),
            "rejected proposal" to propose(opening, "REC-3"),
            "isolated part" to opening.copy(isolatedPartIds = listOf(PartId.AVIONICS_BAY)),
            "table too small" to AiTestFixtures.seatedState(bedside)
        )
        others.forEach { (name, state) ->
            val verdict = SceneVerdictPolicy.evaluate(state)
            assertFalse(name, verdict.primary.startsWith("FITS"))
            assertEquals(name, emptyList<SceneGapLine>(), verdict.gaps)
        }
    }

    @Test
    fun fractionalRequirementKeepsItsDecimal() {
        val spec = OfflineGeometryCases.forCaseName(
            OfflineGeometryCases.CASE_CUSTOM,
            mapOf(
                OfflineGeometryCases.KEY_AVN_CENTER_X_MM to -172.8f,
                OfflineGeometryCases.KEY_REQUIRED_R1_MM to 32.4f
            )
        )
        val state = AiTestFixtures.seatedState().copy(
            activeGeometryCaseId = spec.caseId,
            activeGeometryCase = spec
        )
        assertEquals(
            "cable gap 32.3 mm · needs 32.4",
            SceneVerdictPolicy.evaluate(state).gaps.first().text
        )
    }
}
