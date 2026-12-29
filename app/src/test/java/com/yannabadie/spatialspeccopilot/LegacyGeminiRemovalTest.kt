package com.yannabadie.spatialspeccopilot

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyGeminiRemovalTest {

    private fun repoDir(): File {
        val candidates = listOf(File(".."), File("."))
        return candidates.first { File(it, "app/src/main").isDirectory }
    }

    private fun appFiles(repo: File): List<File> {
        val appDir = File(repo, "app")
        val buildDir = File(appDir, "build")
        return appDir.walkTopDown()
            .onEnter { it != buildDir }
            .filter { it.isFile }
            .filter { it.extension in setOf("kt", "java", "kts", "xml", "json", "txt", "py") }
            .toList()
    }

    private val legacyClient = listOf("Gemini", "Spatial", "Copilot", "Client").joinToString("")
    private val legacyCard = listOf("Debug", "Gemini", "Card").joinToString("")
    private val presetTarget = listOf("Preset", "target").joinToString(" ")
    private val legacyCardBase = listOf("Debug", "Gemini").joinToString("")

    @Test
    fun legacyGeminiClientAndScreensAreRemovedFromApp() {
        val repo = repoDir()
        val removed = listOf(
            "app/src/debug/java/com/yannabadie/spatialspeccopilot/copilot/$legacyClient.kt",
            "app/src/debug/java/com/yannabadie/spatialspeccopilot/copilot/CopilotPlannerFactory.kt",
            "app/src/release/java/com/yannabadie/spatialspeccopilot/copilot/CopilotPlannerFactory.kt",
            "app/src/debug/java/com/yannabadie/spatialspeccopilot/content/$legacyCard.kt",
            "app/src/release/java/com/yannabadie/spatialspeccopilot/content/$legacyCard.kt",
            "app/src/testDebug/java/com/yannabadie/spatialspeccopilot/${legacyClient}Test.kt",
            "app/src/testDebug/java/com/yannabadie/spatialspeccopilot/CopilotPlannerFactoryTest.kt",
            "scripts/serve_gemini_demo.py",
            "scripts/verify_gemini_demo.py"
        )
        for (path in removed) {
            assertFalse("still present: $path", File(repo, path).exists())
        }
        val mainFactory = File(
            repo,
            "app/src/main/java/com/yannabadie/spatialspeccopilot/copilot/CopilotPlannerFactory.kt"
        )
        assertTrue("release factory must live in main", mainFactory.isFile)
        val buildScript = File(repo, "app/build.gradle.kts").readText()
        assertFalse(buildScript.contains("GEMINI_API_KEY"))
        assertFalse(buildScript.contains("GEMINI_ENDPOINT"))
    }

    @Test
    fun noLegacyGeminiStringsRemainInApp() {
        val repo = repoDir()
        val forbidden = listOf(presetTarget, legacyClient, legacyCardBase)
        val offenders = mutableListOf<String>()
        for (file in appFiles(repo)) {
            val text = file.readText()
            for (needle in forbidden) {
                if (text.contains(needle)) {
                    offenders += "${file.relativeTo(repo).path}: $needle"
                }
            }
        }
        assertTrue("legacy Gemini strings found: $offenders", offenders.isEmpty())
    }

    @Test
    fun mainManifestRequestsSpatialDataAndInternetOnly() {
        val repo = repoDir()
        val manifest = File(repo, "app/src/main/AndroidManifest.xml").readText()
        val permissions = Regex("""<uses-permission\s+android:name="([^"]+)"\s*/>""")
            .findAll(manifest)
            .map { it.groupValues[1] }
            .toSet()
        assertEquals(
            setOf(
                "com.picovr.permission.SPATIAL_DATA",
                "android.permission.INTERNET"
            ),
            permissions
        )
        assertTrue(manifest.contains("android:usesCleartextTraffic=\"false\""))
    }
}
