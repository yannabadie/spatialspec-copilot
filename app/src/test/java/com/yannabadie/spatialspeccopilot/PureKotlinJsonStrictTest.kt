package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PureKotlinJsonStrictTest {

    @Test
    fun defaultParseKeepsLastWinsForDuplicateKeys() {
        val parsed = PureKotlinJson.parse("{\"a\":1,\"a\":2}").asObjectOrThrow("object")
        assertEquals(2.0, (parsed.fields["a"] as PureKotlinJson.JsonNumber).value, 0.0)
    }

    @Test
    fun strictParseRejectsDuplicateKeys() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            PureKotlinJson.parse("{\"a\":1,\"a\":2}", strict = true)
        }
        assertTrue(error.message.orEmpty(), error.message.orEmpty().contains("Duplicate"))
    }

    @Test
    fun strictParseAcceptsUniqueKeysAndNormalJson() {
        val parsed = PureKotlinJson.parse(
            "{\"a\":1,\"b\":[true,null,\"x\"],\"c\":{\"d\":-2.5}}",
            strict = true
        ).asObjectOrThrow("object")
        assertEquals(1.0, (parsed.fields["a"] as PureKotlinJson.JsonNumber).value, 0.0)
    }

    @Test
    fun strictParseRejectsMoreThan16LevelsOfNesting() {
        val sixteen = "[".repeat(16) + "]".repeat(16)
        PureKotlinJson.parse(sixteen, strict = true)
        val seventeen = "[".repeat(17) + "]".repeat(17)
        val error = assertThrows(IllegalArgumentException::class.java) {
            PureKotlinJson.parse(seventeen, strict = true)
        }
        assertTrue(error.message.orEmpty(), error.message.orEmpty().contains("nesting"))
    }

    @Test
    fun defaultParseStillAllowsDeepNesting() {
        val deep = "[".repeat(40) + "]".repeat(40)
        org.junit.Assert.assertNotNull(PureKotlinJson.parse(deep))
    }

    @Test
    fun strictParseDetectsDuplicateKeysAfterUnicodeEscapeDecoding() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            PureKotlinJson.parse("{\"a\":1,\"\\u0061\":2}", strict = true)
        }
        assertTrue(error.message.orEmpty(), error.message.orEmpty().contains("Duplicate"))
    }

    @Test
    fun strictParseRejectsNonFiniteNumber() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            PureKotlinJson.parse("1e309", strict = true)
        }
        assertTrue(error.message.orEmpty(), error.message.orEmpty().contains("Non-finite"))
        val objectError = assertThrows(IllegalArgumentException::class.java) {
            PureKotlinJson.parse("{\"a\":1e999}", strict = true)
        }
        assertTrue(objectError.message.orEmpty(), objectError.message.orEmpty().contains("Non-finite"))
    }

    @Test
    fun defaultParseKeepsExistingNonFiniteBehaviour() {
        val parsed = PureKotlinJson.parse("{\"a\":1e309}").asObjectOrThrow("object")
        assertTrue((parsed.fields["a"] as PureKotlinJson.JsonNumber).value.isInfinite())
    }
}
