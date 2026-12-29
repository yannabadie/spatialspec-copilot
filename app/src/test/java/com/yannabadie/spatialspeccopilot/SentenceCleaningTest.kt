package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRequestSerializer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceCleaningTest {

    private fun contractsDir(): File {
        val candidates = listOf(
            File("../contracts/change-request-v1"),
            File("contracts/change-request-v1")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Missing contracts/change-request-v1 from ${File(".").absolutePath}")
    }

    @Test
    fun everyContractSentenceCaseIsCleanedAndIdempotent() {
        val root = PureKotlinJson.parse(File(contractsDir(), "sentence_cases.json").readText())
            .asObjectOrThrow("sentence cases")
        assertEquals("spatialspec.sentence-cases/1", root.requireString("schema"))
        val cases = root.requireArray("cases")
        assertEquals(11, cases.size)
        for (value in cases) {
            val case = value as JsonObject
            val raw = case.requireString("raw")
            val clean = case.requireString("clean")
            val once = AiRequestSerializer.cleanSentence(raw)
            assertEquals("raw=${raw.escape()}", clean, once)
            assertEquals("idempotent raw=${raw.escape()}", once, AiRequestSerializer.cleanSentence(once))
        }
    }

    @Test
    fun allTwentyFiveUnicodeSpacesBecomeSingleSimpleSpaces() {
        val spaces = buildList {
            (0x0009..0x000D).forEach { add(it) }
            add(0x0020); add(0x0085); add(0x00A0); add(0x1680)
            (0x2000..0x200A).forEach { add(it) }
            add(0x2028); add(0x2029); add(0x202F); add(0x205F); add(0x3000)
        }
        assertEquals(25, spaces.size)
        for (codePoint in spaces) {
            val raw = "a" + String(Character.toChars(codePoint)) + "b"
            assertEquals("U+%04X".format(codePoint), "a b", AiRequestSerializer.cleanSentence(raw))
        }
    }

    @Test
    fun controlAndInvisibleCharactersAreRemovedAfterSpaceConversion() {
        assertEquals("ab", AiRequestSerializer.cleanSentence("a\u0000b"))
        assertEquals("at least 45 mm", AiRequestSerializer.cleanSentence("\ufeffat least\u200b 45 mm"))
        assertEquals("caf\u00e9", AiRequestSerializer.cleanSentence("cafe\u0301"))
        assertEquals("\ud83d\udee0\ufe0f 45 mm", AiRequestSerializer.cleanSentence("\ud83d\udee0\ufe0f\u00a045 mm"))
    }

    @Test
    fun curlyQuotesAndDashesAreKept() {
        val raw = "\u201c30 mm\u201d \u2013 it\u2019s tight"
        assertEquals(raw, AiRequestSerializer.cleanSentence(raw))
    }

    private fun String.escape(): String = replace("\u0009", "\\t").replace("\n", "\\n")
}
