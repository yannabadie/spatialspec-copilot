package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRequestSerializer
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRequestSerializerTest {

    private val referenceSentence =
        "Give the avionics bay at least 45 mm of lateral clearance from the core " +
            "and at least 30 mm of vertical clearance below the LiDAR dome."

    @Test
    fun producesTheReferenceRequest() {
        val serialized = AiRequestSerializer.serialize(
            sentence = referenceSentence,
            level = DesignLevel.ALLOW_REDESIGN,
            tableWidthM = 1.56f,
            tableDepthM = 0.93f
        )
        val expected =
            """{"schema":"spatialspec.propose.request/1","design_level":2,"parts":[{"id":"BASE_RING","center_mm":[0,-160,0],"size_mm":[242,59.8,242]},{"id":"CORE_MANIFOLD","center_mm":[0,-10,0],"size_mm":[140,226.4,140]},{"id":"AVIONICS_BAY","center_mm":[-160,10,20],"size_mm":[141,120,113]},{"id":"THERMAL_RADIATOR","center_mm":[127,15,-10],"size_mm":[49.5,186,159]},{"id":"LIDAR_DOME","center_mm":[0,160,0],"size_mm":[130,170,130]}],"rules":[{"id":"R1","part_a":"AVIONICS_BAY","part_b":"CORE_MANIFOLD","axis":"X","min_gap_mm":30},{"id":"R2","part_a":"LIDAR_DOME","part_b":"AVIONICS_BAY","axis":"Y","min_gap_mm":25}],"table_mm":{"width":1560,"depth":930},"sentence":"Give the avionics bay at least 45 mm of lateral clearance from the core and at least 30 mm of vertical clearance below the LiDAR dome."}"""
        assertEquals(expected, serialized)
        assertEquals(789, serialized.toByteArray(Charsets.UTF_8).size)
    }

    @Test
    fun withoutTableSendsNullAndLevelOneSendsWireOne() {
        val serialized = AiRequestSerializer.serialize(
            sentence = "Leave 1.5\" between the bay and the core.",
            level = DesignLevel.BRACKET_ONLY,
            tableWidthM = null,
            tableDepthM = null
        )
        val root = PureKotlinJson.parse(serialized).asObjectOrThrow("request")
        assertEquals("spatialspec.propose.request/1", root.requireString("schema"))
        assertEquals(1, (root.fields["design_level"] as PureKotlinJson.JsonNumber).value.toInt())
        assertEquals(PureKotlinJson.JsonNull, root.fields["table_mm"])
        assertTrue(serialized.contains("\"table_mm\":null"))
        assertTrue(serialized.contains("\"sentence\":\"Leave 1.5\\\" between the bay and the core.\""))
        assertTrue(serialized.toByteArray(Charsets.UTF_8).size <= 2048)
    }

    @Test
    fun cleansTheSentenceBeforeSerializing() {
        val raw = "  Give\u00a0the bay\t45 mm\u200b  "
        val cleaned = AiRequestSerializer.serialize(
            sentence = raw,
            level = DesignLevel.BRACKET_ONLY,
            tableWidthM = 1.564f,
            tableDepthM = 0.927f
        )
        assertTrue(cleaned.contains("\"sentence\":\"Give the bay 45 mm\""))
        assertTrue(cleaned.contains("\"table_mm\":{\"width\":1564,\"depth\":927}"))
    }

    @Test
    fun refusesEmptyOrOver200CodePointsWithoutTruncating() {
        assertThrows(IllegalArgumentException::class.java) {
            AiRequestSerializer.serialize(" \u3000 ", DesignLevel.BRACKET_ONLY, null, null)
        }
        val exactly200 = "a".repeat(200)
        assertTrue(AiRequestSerializer.serialize(exactly200, DesignLevel.BRACKET_ONLY, null, null).contains(exactly200))
        assertThrows(IllegalArgumentException::class.java) {
            AiRequestSerializer.serialize("a".repeat(201), DesignLevel.BRACKET_ONLY, null, null)
        }
        // Code points, not UTF-16 units: 200 emoji are 400 chars but 200 code points.
        val emoji200 = "\ud83d\udee0".repeat(200)
        assertTrue(AiRequestSerializer.serialize(emoji200, DesignLevel.BRACKET_ONLY, null, null).contains(emoji200))
    }

    @Test
    fun nonFiniteTableIsNotSerializedAsInvalidJson() {
        assertThrows(IllegalArgumentException::class.java) {
            AiRequestSerializer.serialize(referenceSentence, DesignLevel.BRACKET_ONLY, Float.NaN, 1f)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AiRequestSerializer.serialize(referenceSentence, DesignLevel.BRACKET_ONLY, 1f, Float.POSITIVE_INFINITY)
        }
    }
}
