package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.AssetProbe
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.PartMeshMode
import com.yannabadie.spatialspeccopilot.model.UsdzAssetCatalog
import java.io.File
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsdzAssetCatalogTest {

    @Test
    fun catalog_mapsAllFivePartsToExpectedAssetPathsAndRealFilesHaveValidUsdzHeaders() {
        val expected = mapOf(
            PartId.BASE_RING to ("M4-STR-010" to "models/m4_str_010_collar.usdz"),
            PartId.CORE_MANIFOLD to ("M4-FLD-104" to "models/m4_fld_104_core.usdz"),
            PartId.AVIONICS_BAY to ("M4-AVN-210" to "models/m4_avn_210_avionics.usdz"),
            PartId.THERMAL_RADIATOR to ("M4-THM-305" to "models/m4_thm_305_radiator.usdz"),
            PartId.LIDAR_DOME to ("M4-OPT-402" to "models/m4_opt_402_lidar.usdz")
        )

        assertEquals(5, UsdzAssetCatalog.specs.size)
        val assetsRoot = locateAssetsRoot()
        expected.forEach { (partId, codeAndPath) ->
            val spec = UsdzAssetCatalog.specFor(partId)
            assertEquals(codeAndPath.first, spec.partCode)
            assertEquals(codeAndPath.second, spec.assetRelativePath)
            assertEquals("asset://${codeAndPath.second}", spec.assetUri)

            val file = File(assetsRoot, codeAndPath.second)
            assertTrue("Expected USDZ asset file at ${file.absolutePath}", file.isFile)
            val header = file.inputStream().use { stream ->
                val buf = ByteArray(4)
                val read = stream.read(buf)
                buf to read
            }
            assertTrue(
                "Expected valid USDZ ZIP signature for ${file.name}",
                UsdzAssetCatalog.isValidUsdzHeader(header.first, header.second)
            )
        }
    }

    @Test
    fun resolveAndLoadPart_fallsBackCleanlyWhenAssetsMissing() {
        var loaderCalls = 0
        val missingProbe = AssetProbe { false }

        val outcomes = PartId.entries.map { partId ->
            runSuspend {
                UsdzAssetCatalog.resolveAndLoadPart(
                    partId = partId,
                    probe = missingProbe,
                    usdzLoader = {
                        loaderCalls++
                        "USDZ:$partId"
                    },
                    proceduralBuilder = { "PROC:${it.partCode}" }
                )
            }
        }

        assertEquals(0, loaderCalls)
        assertTrue(outcomes.all { it.mode == PartMeshMode.PROCEDURAL_FALLBACK })
        assertTrue(outcomes.all { it.node.startsWith("PROC:M4-") })
        assertEquals("PROCEDURAL 5/5", UsdzAssetCatalog.formatMeshBadge(0, outcomes.size))
    }

    @Test
    fun resolveAndLoadPart_usesUsdzWhenPresentAndFallsBackPerPartOnLoaderErrorOrNull() {
        val presentProbe = AssetProbe { true }

        val outcomes = PartId.entries.map { partId ->
            runSuspend {
                UsdzAssetCatalog.resolveAndLoadPart(
                    partId = partId,
                    probe = presentProbe,
                    usdzLoader = { spec ->
                        when (spec.partId) {
                            PartId.THERMAL_RADIATOR -> error("Simulated SDK decode failure")
                            PartId.BASE_RING -> null
                            else -> "USDZ:${spec.partCode}"
                        }
                    },
                    proceduralBuilder = { "PROC:${it.partCode}" }
                )
            }
        }

        val usdzParts = outcomes.filter { it.mode == PartMeshMode.USDZ_PBR }.map { it.partId }.toSet()
        val fallbackParts = outcomes.filter { it.mode == PartMeshMode.PROCEDURAL_FALLBACK }.map { it.partId }.toSet()

        assertEquals(setOf(PartId.CORE_MANIFOLD, PartId.AVIONICS_BAY, PartId.LIDAR_DOME), usdzParts)
        assertEquals(setOf(PartId.BASE_RING, PartId.THERMAL_RADIATOR), fallbackParts)
        assertEquals("USDZ PBR 3/5", UsdzAssetCatalog.formatMeshBadge(usdzParts.size, 5))
        assertEquals("USDZ PBR 5/5", UsdzAssetCatalog.formatMeshBadge(5, 5))
        assertFalse(UsdzAssetCatalog.isValidUsdzHeader(byteArrayOf(0x00, 0x01, 0x02, 0x03)))
    }

    private fun locateAssetsRoot(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Unable to locate app/src/main/assets from ${File(".").absolutePath}")
    }

    private fun <T> runSuspend(block: suspend () -> T): T {
        var outcome: Result<T>? = null
        block.startCoroutine(object : Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<T>) {
                outcome = result
            }
        })
        return outcome!!.getOrThrow()
    }
}
