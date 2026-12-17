package com.yannabadie.spatialspeccopilot.model

enum class PartMeshMode {
    USDZ_PBR,
    PROCEDURAL_FALLBACK
}

data class UsdzPartAssetSpec(
    val partId: PartId,
    val partCode: String,
    val assetRelativePath: String,
    val assetUri: String = "asset://$assetRelativePath",
    val scaleMultiplier: Vec3 = Vec3(1.0f, 1.0f, 1.0f),
    val localPivotOffset: Vec3 = Vec3(0.0f, 0.0f, 0.0f),
    val localEulerDeg: Vec3 = Vec3(0.0f, 0.0f, 0.0f)
)

fun interface AssetProbe {
    fun isReadableUsdz(relativePath: String): Boolean
}

data class PartMeshLoadOutcome<T>(
    val partId: PartId,
    val spec: UsdzPartAssetSpec,
    val mode: PartMeshMode,
    val node: T,
    val diagnostic: String
)

object UsdzAssetCatalog {

    val specs: List<UsdzPartAssetSpec> = listOf(
        UsdzPartAssetSpec(
            partId = PartId.BASE_RING,
            partCode = "M4-STR-010",
            assetRelativePath = "models/m4_str_010_collar.usdz"
        ),
        UsdzPartAssetSpec(
            partId = PartId.CORE_MANIFOLD,
            partCode = "M4-FLD-104",
            assetRelativePath = "models/m4_fld_104_core.usdz"
        ),
        UsdzPartAssetSpec(
            partId = PartId.AVIONICS_BAY,
            partCode = "M4-AVN-210",
            assetRelativePath = "models/m4_avn_210_avionics.usdz"
        ),
        UsdzPartAssetSpec(
            partId = PartId.THERMAL_RADIATOR,
            partCode = "M4-THM-305",
            assetRelativePath = "models/m4_thm_305_radiator.usdz",
            localPivotOffset = Vec3(-0.038f, 0.0f, 0.0f)
        ),
        UsdzPartAssetSpec(
            partId = PartId.LIDAR_DOME,
            partCode = "M4-OPT-402",
            assetRelativePath = "models/m4_opt_402_lidar.usdz"
        )
    )

    private val specsByPart: Map<PartId, UsdzPartAssetSpec> = specs.associateBy { it.partId }

    fun specFor(partId: PartId): UsdzPartAssetSpec =
        specsByPart[partId] ?: error("No USDZ asset spec configured for $partId")

    fun isValidUsdzHeader(bytes: ByteArray, length: Int = bytes.size): Boolean {
        if (length < 4 || bytes.size < 4) return false
        return bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
    }

    suspend fun <T> resolveAndLoadPart(
        partId: PartId,
        probe: AssetProbe,
        usdzLoader: suspend (UsdzPartAssetSpec) -> T?,
        proceduralBuilder: (UsdzPartAssetSpec) -> T
    ): PartMeshLoadOutcome<T> {
        val spec = specFor(partId)
        if (!probe.isReadableUsdz(spec.assetRelativePath)) {
            val fallbackNode = proceduralBuilder(spec)
            return PartMeshLoadOutcome(
                partId = partId,
                spec = spec,
                mode = PartMeshMode.PROCEDURAL_FALLBACK,
                node = fallbackNode,
                diagnostic = "${spec.partCode}: missing/unreadable ${spec.assetRelativePath} -> procedural fallback"
            )
        }

        val loaded = try {
            usdzLoader(spec)
        } catch (err: Throwable) {
            val fallbackNode = proceduralBuilder(spec)
            return PartMeshLoadOutcome(
                partId = partId,
                spec = spec,
                mode = PartMeshMode.PROCEDURAL_FALLBACK,
                node = fallbackNode,
                diagnostic = "${spec.partCode}: USDZ load error (${err.javaClass.simpleName}: ${err.message}) -> procedural fallback"
            )
        }

        if (loaded == null) {
            val fallbackNode = proceduralBuilder(spec)
            return PartMeshLoadOutcome(
                partId = partId,
                spec = spec,
                mode = PartMeshMode.PROCEDURAL_FALLBACK,
                node = fallbackNode,
                diagnostic = "${spec.partCode}: USDZ loader returned null -> procedural fallback"
            )
        }

        return PartMeshLoadOutcome(
            partId = partId,
            spec = spec,
            mode = PartMeshMode.USDZ_PBR,
            node = loaded,
            diagnostic = "${spec.partCode}: loaded native ${spec.assetRelativePath}"
        )
    }

    fun formatMeshBadge(
        usdzCount: Int,
        totalParts: Int = PartId.entries.size
    ): String {
        val clamped = usdzCount.coerceIn(0, totalParts)
        return if (clamped > 0) {
            "USDZ PBR $clamped/$totalParts"
        } else {
            "PROCEDURAL $totalParts/$totalParts"
        }
    }
}
