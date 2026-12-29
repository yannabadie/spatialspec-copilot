package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractFilesTest {

    private fun contractsDir(): File {
        val candidates = listOf(
            File("../contracts/change-request-v1"),
            File("contracts/change-request-v1")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Missing contracts/change-request-v1 from ${File(".").absolutePath}")
    }

    private fun contractFile(name: String): File = File(contractsDir(), name)

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun assertFingerprint(name: String, expectedBytes: Int, expectedSha: String) {
        val file = contractFile(name)
        assertTrue("Missing contract file $name", file.isFile)
        val bytes = file.readBytes()
        assertEquals("byte size of $name", expectedBytes, bytes.size)
        assertEquals("SHA-256 of $name", expectedSha, sha256(bytes))
    }

    @Test
    fun promptFilesMatchSpecFingerprints() {
        assertFingerprint(
            "system_v1.txt",
            2673,
            "637f4993b574c1a59e4872deecf757aaacb690583ae120252cebb7344447f370"
        )
        assertFingerprint(
            "user_v1.txt",
            160,
            "bac29bc42d0d4fa4ac667d38751e1b0ebced974ffee356488cbfb30a1a142715"
        )
        assertFingerprint(
            "response_schema_v1.json",
            1740,
            "386bf36c235d612e04d7cfe210cb37205893e0e18cdff1cf3757d3e750723d81"
        )
    }

    @Test
    fun promptIdIsTheFirst16HexOfTheThreeFilesJoinedBy0x1E() {
        val joined = buildList {
            add(contractFile("system_v1.txt").readBytes())
            add(byteArrayOf(0x1E))
            add(contractFile("user_v1.txt").readBytes())
            add(byteArrayOf(0x1E))
            add(contractFile("response_schema_v1.json").readBytes())
        }.fold(ByteArray(0)) { acc, chunk -> acc + chunk }
        assertEquals("eafd01b1923c39c5", sha256(joined).take(16))
    }

    @Test
    fun annexFilesMatchSpecFingerprints() {
        assertFingerprint(
            "catalog.json",
            929,
            "7f86dd2626a998d65680d51b8cfe84a338e90fbfbfb455c17c913829cc8d51ae"
        )
        assertFingerprint(
            "canary_v1.json",
            290,
            "cd992314b07d34b2d2679b0f8b282edd88c1a8cf7efb34d0f28f4b6e496d0ce2"
        )
        assertFingerprint(
            "length_cases.json",
            4332,
            "8368964ab5711efb0e30b89e04c195345f4035a64cda8d820abe32d8cf0ccd98"
        )
        assertFingerprint(
            "verifier_cases.json",
            8242,
            "e01d893f845e82ff29a9fc5c4b88e8b24b08818755251f41f642bc31f370fdda"
        )
        assertFingerprint(
            "sentence_cases.json",
            756,
            "e81ea48ba98e25ea210569db0ef21592687e1652996a19632cd3bd888957d3b0"
        )
        assertFingerprint(
            "user_example_l2.txt",
            879,
            "7cc104397b34347ca20a46e5a9a7889df3c1844247746aef35f53a772c52de4a"
        )
        assertFingerprint(
            "user_example_l1_no_table.txt",
            783,
            "0eec726df174ba2f6742915f135103bbad5e2b87b554aafc1f203cefb644efbe"
        )
    }

    @Test
    fun allContractFilesArePresent() {
        val expected = setOf(
            "change_request_v1.schema.json",
            "propose_request_v1.schema.json",
            "system_v1.txt",
            "user_v1.txt",
            "response_schema_v1.json",
            "catalog.json",
            "canary_v1.json",
            "verifier_cases.json",
            "length_cases.json",
            "sentence_cases.json",
            "user_example_l2.txt",
            "user_example_l1_no_table.txt"
        )
        val actual = contractsDir().listFiles { file -> file.isFile }!!.map { it.name }.toSet()
        assertEquals(expected, actual)
        val changeSchema = PureKotlinJson.parse(contractFile("change_request_v1.schema.json").readText())
            .asObjectOrThrow("change schema must be an object")
        assertEquals("spatialspec.change-request/1", changeSchema.requireString("\$id"))
        val proposeSchema = PureKotlinJson.parse(contractFile("propose_request_v1.schema.json").readText())
            .asObjectOrThrow("propose schema must be an object")
        assertEquals("spatialspec.propose.request/1", proposeSchema.requireString("\$id"))
    }

    @Test
    fun catalogMatchesGeometryBaseCatalog() {
        val catalog = PureKotlinJson.parse(contractFile("catalog.json").readText())
            .asObjectOrThrow("catalog must be an object")
        assertEquals("spatialspec.catalog/1", catalog.requireString("schema"))
        assertEquals(0.001, catalog.requireFiniteFloat("match_tolerance_mm").toDouble(), 1e-9)

        val parts = catalog.requireArray("parts")
        assertEquals(GeometryBaseCatalog.baseParts.size, parts.size)
        for (index in GeometryBaseCatalog.baseParts.indices) {
            val expected = GeometryBaseCatalog.baseParts[index]
            val actual = parts[index].asObjectOrThrow("part $index must be an object")
            assertEquals(expected.partId.name, actual.requireString("id"))
            val center = actual.requireArray("center_mm").map { (it as PureKotlinJson.JsonNumber).value }
            val size = actual.requireArray("size_mm").map { (it as PureKotlinJson.JsonNumber).value }
            assertEquals(expected.centerMeters.x * 1000.0, center[0], 0.001)
            assertEquals(expected.centerMeters.y * 1000.0, center[1], 0.001)
            assertEquals(expected.centerMeters.z * 1000.0, center[2], 0.001)
            assertEquals(expected.sizeMeters.x * 1000.0, size[0], 0.001)
            assertEquals(expected.sizeMeters.y * 1000.0, size[1], 0.001)
            assertEquals(expected.sizeMeters.z * 1000.0, size[2], 0.001)
        }

        val rules = catalog.requireArray("rules")
        assertEquals(GeometryBaseCatalog.baseRules.size, rules.size)
        for (index in GeometryBaseCatalog.baseRules.indices) {
            val expected = GeometryBaseCatalog.baseRules[index]
            val actual = rules[index].asObjectOrThrow("rule $index must be an object")
            assertEquals(expected.id, actual.requireString("id"))
            assertEquals(expected.partA.name, actual.requireString("part_a"))
            assertEquals(expected.partB.name, actual.requireString("part_b"))
            val axis = when (actual.requireString("axis")) {
                "X" -> SectionAxis.X_LATERAL
                "Y" -> SectionAxis.Y_AXIAL
                "Z" -> SectionAxis.Z_FORE_AFT
                else -> error("Unknown catalog axis")
            }
            assertEquals(expected.axis, axis)
            assertEquals(expected.requiredMm.toDouble(), actual.requireFiniteFloat("min_gap_mm").toDouble(), 0.001)
        }

        val levels = catalog.requireObject("levels")
        assertEquals(setOf("1", "2"), levels.fields.keys)
        val l1 = levels.requireObject("1")
        val l1Bay = l1.requireObject("AVIONICS_BAY")
        val l1Dx = l1Bay.requireArray("dx_mm").map { (it as PureKotlinJson.JsonNumber).value }
        assertEquals(listOf(-12.0, 0.0), l1Dx)
        assertTrue(!l1Bay.containsKey("dy_mm"))
        val l1Dome = l1.requireObject("LIDAR_DOME")
        val l1Dy = l1Dome.requireArray("dy_mm").map { (it as PureKotlinJson.JsonNumber).value }
        assertEquals(listOf(0.0, 8.0), l1Dy)
    }
}
