package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.ai.AiDesignEnvelope
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiDesignEnvelopeTest {

    private fun contractsDir(): File {
        val candidates = listOf(
            File("../contracts/change-request-v1"),
            File("contracts/change-request-v1")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Missing contracts/change-request-v1 from ${File(".").absolutePath}")
    }

    private fun axis(code: String): SectionAxis = when (code) {
        "X" -> SectionAxis.X_LATERAL
        "Y" -> SectionAxis.Y_AXIAL
        "Z" -> SectionAxis.Z_FORE_AFT
        else -> error("Unknown axis $code")
    }

    private fun part(name: String): PartId = PartId.entries.first { it.name == name }

    @Test
    fun rangesMatchEveryCatalogBoundAndDefaultToZero() {
        val catalog = PureKotlinJson.parse(File(contractsDir(), "catalog.json").readText())
            .asObjectOrThrow("catalog")
        val levels = catalog.requireObject("levels")
        for ((levelKey, level) in listOf("1" to DesignLevel.BRACKET_ONLY, "2" to DesignLevel.ALLOW_REDESIGN)) {
            val declared = levels.requireObject(levelKey)
            for (partId in PartId.entries) {
                val partBounds = declared.fields[partId.name] as? PureKotlinJson.JsonObject
                for (axisId in SectionAxis.entries) {
                    val wire = when (axisId) {
                        SectionAxis.X_LATERAL -> "dx_mm"
                        SectionAxis.Y_AXIAL -> "dy_mm"
                        SectionAxis.Z_FORE_AFT -> "dz_mm"
                    }
                    val expected = if (partBounds == null || !partBounds.containsKey(wire)) {
                        0.0..0.0
                    } else {
                        val bounds = partBounds.requireArray(wire)
                            .map { (it as PureKotlinJson.JsonNumber).value }
                        bounds[0]..bounds[1]
                    }
                    val actual = AiDesignEnvelope.range(level, partId, axisId)
                    assertEquals("$levelKey ${partId.name} $axisId start", expected.start, actual.start, 0.0)
                    assertEquals(
                        "$levelKey ${partId.name} $axisId end",
                        expected.endInclusive,
                        actual.endInclusive,
                        0.0
                    )
                }
            }
        }
    }

    @Test
    fun manualAvionicsTravelSaturatesAtTheLevel2BoundsInFourDirections() {
        val maxX = AiDesignEnvelope.range(DesignLevel.ALLOW_REDESIGN, PartId.AVIONICS_BAY, SectionAxis.X_LATERAL)
        val maxY = AiDesignEnvelope.range(DesignLevel.ALLOW_REDESIGN, PartId.AVIONICS_BAY, SectionAxis.Y_AXIAL)
        val right = SpatialSpecReducer.reduce(
            SpatialSpecState(),
            SpatialAction.ManuallyMoveAvionics(1f, 0f)
        )
        assertEquals(maxX.endInclusive / 1000.0, right.manualAvionicsOffsetXMeters.toDouble(), 1e-6)
        assertEquals(0.0, right.manualAvionicsOffsetYMeters.toDouble(), 1e-6)
        val left = SpatialSpecReducer.reduce(
            SpatialSpecState(),
            SpatialAction.ManuallyMoveAvionics(-1f, 0f)
        )
        assertEquals(maxX.start / 1000.0, left.manualAvionicsOffsetXMeters.toDouble(), 1e-6)
        val up = SpatialSpecReducer.reduce(
            SpatialSpecState(),
            SpatialAction.ManuallyMoveAvionics(0f, 1f)
        )
        assertEquals(maxY.endInclusive / 1000.0, up.manualAvionicsOffsetYMeters.toDouble(), 1e-6)
        val down = SpatialSpecReducer.reduce(
            SpatialSpecState(),
            SpatialAction.ManuallyMoveAvionics(0f, -1f)
        )
        assertEquals(maxY.start / 1000.0, down.manualAvionicsOffsetYMeters.toDouble(), 1e-6)
    }

    @Test
    fun containsAcceptsBoundsAndRejectsZeroPointZeroZeroOneMillimetresOutside() {
        for (level in DesignLevel.entries) {
            for (partId in PartId.entries) {
                for (axisId in SectionAxis.entries) {
                    val range = AiDesignEnvelope.range(level, partId, axisId)
                    fun move(value: Double): AiMove = when (axisId) {
                        SectionAxis.X_LATERAL -> AiMove(partId, value, 0.0, 0.0)
                        SectionAxis.Y_AXIAL -> AiMove(partId, 0.0, value, 0.0)
                        SectionAxis.Z_FORE_AFT -> AiMove(partId, 0.0, 0.0, value)
                    }
                    assertTrue("$level $partId $axisId start", AiDesignEnvelope.contains(level, move(range.start)))
                    assertTrue("$level $partId $axisId end", AiDesignEnvelope.contains(level, move(range.endInclusive)))
                    assertFalse(
                        "$level $partId $axisId below",
                        AiDesignEnvelope.contains(level, move(range.start - 0.001))
                    )
                    assertFalse(
                        "$level $partId $axisId above",
                        AiDesignEnvelope.contains(level, move(range.endInclusive + 0.001))
                    )
                }
            }
        }
    }

    @Test
    fun lidarRiserIsTheSameAtBothLevels() {
        for (level in DesignLevel.entries) {
            assertEquals(0.0..8.0, AiDesignEnvelope.range(level, PartId.LIDAR_DOME, SectionAxis.Y_AXIAL))
            assertEquals(0.0..0.0, AiDesignEnvelope.range(level, PartId.LIDAR_DOME, SectionAxis.X_LATERAL))
            assertEquals(0.0..0.0, AiDesignEnvelope.range(level, PartId.LIDAR_DOME, SectionAxis.Z_FORE_AFT))
        }
    }
}
