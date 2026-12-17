package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.hypot

data class TableFitResult(
    val tableWidthMeters: Float,
    val tableDepthMeters: Float,
    val footprintWidthMeters: Float,
    val footprintDepthMeters: Float,
    val paddingMeters: Float,
    val fits: Boolean,
    val overflowXMeters: Float,
    val overflowZMeters: Float,
    val contourOverflowMeters: Float = 0f,
    val maxFittingScale: Float?,
    val maxFittingExplodeFraction: Float?,
    val recommendation: String
)

/**
 * Checks whether the current assembly scale/separation fits on the detected TABLE surface.
 * A margin is kept at the table edge; anything larger is refused (no visual overflow).
 */
object TableFitPlanner {
    const val EDGE_PADDING_METERS: Float = 0.05f

    fun evaluate(state: SpatialSpecState): TableFitResult? {
        if (!state.detectedSurface.isDetected || !state.isSurfaceLocked) return null
        return evaluate(
            tableWidthMeters = state.detectedSurface.widthMeters,
            tableDepthMeters = state.detectedSurface.depthMeters,
            state = state
        )
    }

    fun evaluate(
        tableWidthMeters: Float,
        tableDepthMeters: Float,
        state: SpatialSpecState
    ): TableFitResult {
        val usableWidth = max(0.05f, tableWidthMeters - 2f * EDGE_PADDING_METERS)
        val usableDepth = max(0.05f, tableDepthMeters - 2f * EDGE_PADDING_METERS)
        val scale = SceneSurfaceCatalog.clampScale(state.assemblyScale)
        val explode = state.explodeFactor.coerceIn(0f, 1f)
        val (rawW, rawD) = footprintAt(state, explodeFraction = explode, scale = 1f)
        val footprintW = rawW * scale
        val footprintD = rawD * scale
        val overflowX = max(0f, footprintW - usableWidth)
        val overflowZ = max(0f, footprintD - usableDepth)
        val contourOverflow = contourOverflowMeters(state, rawW * scale, rawD * scale)
        val fits = overflowX <= 0.0005f && overflowZ <= 0.0005f && contourOverflow <= 0.0005f

        // Maxima include the real contour and the current footprint offset (no impossible advice).
        val maxFittingScale: Float? = when {
            fitsCandidate(state, explode, SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE, usableWidth, usableDepth) ->
                SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE
            !fitsCandidate(state, explode, SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE, usableWidth, usableDepth) ->
                null
            else -> {
                var low = SceneSurfaceCatalog.MIN_ASSEMBLY_SCALE
                var high = SceneSurfaceCatalog.MAX_ASSEMBLY_SCALE
                repeat(18) {
                    val mid = (low + high) * 0.5f
                    if (fitsCandidate(state, explode, mid, usableWidth, usableDepth)) {
                        low = mid
                    } else {
                        high = mid
                    }
                }
                low
            }
        }
        val maxExplode: Float? = when {
            fitsCandidate(state, 1f, scale, usableWidth, usableDepth) -> 1f
            !fitsCandidate(state, 0f, scale, usableWidth, usableDepth) -> null
            else -> {
                var low = 0f
                var high = 1f
                repeat(18) {
                    val mid = (low + high) * 0.5f
                    if (fitsCandidate(state, mid, scale, usableWidth, usableDepth)) {
                        low = mid
                    } else {
                        high = mid
                    }
                }
                low
            }
        }
        fun limitText(): String = buildString {
            val parts = mutableListOf<String>()
            if (maxFittingScale != null) {
                parts += String.format(Locale.US, "scale <= %.2fx", maxFittingScale)
            }
            if (maxExplode != null) {
                parts += String.format(Locale.US, "explode <= %d%%", (maxExplode * 100f).toInt())
            }
            if (parts.isEmpty()) {
                append("re-center on TABLE / enlarge table (no fitting scale or explode at this offset)")
            } else {
                append("reduce to ")
                append(parts.joinToString(" or "))
            }
        }

        val recommendation = if (fits) {
            String.format(
                Locale.US,
                "FITS: %.2f x %.2f m footprint at %.2fx / %d%% on %.2f x %.2f m TABLE " +
                    "(usable %.2f x %.2f m; max scale %.2fx, max explode %d%%).",
                footprintW,
                footprintD,
                scale,
                (explode * 100f).toInt(),
                tableWidthMeters,
                tableDepthMeters,
                usableWidth,
                usableDepth,
                maxFittingScale ?: 0f,
                ((maxExplode ?: 0f) * 100f).toInt()
            )
        } else {
            if (overflowX > 0.0005f || overflowZ > 0.0005f) {
                String.format(
                    Locale.US,
                    "OVERFLOW REFUSED: %.2f x %.2f m footprint exceeds usable %.2f x %.2f m TABLE by " +
                        "+%.2f m X / +%.2f m Z; at current offset +%.2f X / +%.2f Z m. %s.",
                    footprintW,
                    footprintD,
                    usableWidth,
                    usableDepth,
                    overflowX,
                    overflowZ,
                    state.surfaceOffsetXMeters,
                    state.surfaceOffsetZMeters,
                    limitText()
                )
            } else {
                String.format(
                    Locale.US,
                    "OVERFLOW REFUSED: %.2f x %.2f m footprint corners exceed the real TABLE contour " +
                        "inset by %.0f mm (overrun +%.2f m). %s.",
                    footprintW,
                    footprintD,
                    EDGE_PADDING_METERS * 1000f,
                    contourOverflow,
                    limitText()
                )
            }
        }
        return TableFitResult(
            tableWidthMeters = tableWidthMeters,
            tableDepthMeters = tableDepthMeters,
            footprintWidthMeters = footprintW,
            footprintDepthMeters = footprintD,
            paddingMeters = EDGE_PADDING_METERS,
            fits = fits,
            overflowXMeters = overflowX,
            overflowZMeters = overflowZ,
            contourOverflowMeters = contourOverflow,
            maxFittingScale = maxFittingScale,
            maxFittingExplodeFraction = maxExplode,
            recommendation = recommendation
        )
    }

    fun fitsAt(
        state: SpatialSpecState,
        explodeFraction: Float = state.explodeFactor,
        scale: Float = state.assemblyScale
    ): Boolean {
        if (!state.detectedSurface.isDetected || !state.isSurfaceLocked) return true
        val usableWidth = max(0.05f, state.detectedSurface.widthMeters - 2f * EDGE_PADDING_METERS)
        val usableDepth = max(0.05f, state.detectedSurface.depthMeters - 2f * EDGE_PADDING_METERS)
        return fitsCandidate(state, explodeFraction, scale, usableWidth, usableDepth)
    }

    private fun fitsCandidate(
        state: SpatialSpecState,
        explodeFraction: Float,
        scale: Float,
        usableWidth: Float,
        usableDepth: Float
    ): Boolean {
        val (rawW, rawD) = footprintAt(state, explodeFraction, scale)
        return rawW <= usableWidth + 0.0005f &&
            rawD <= usableDepth + 0.0005f &&
            contourOverflowMeters(state, rawW, rawD) <= 0.0005f
    }

    /**
     * Signed distance by which the scaled footprint corners exceed the actual vertex-derived
     * tabletop contour inset by [EDGE_PADDING_METERS]. Returns 0 when there is no contour.
     */
    fun contourOverflowMeters(
        state: SpatialSpecState,
        footprintWidthMeters: Float,
        footprintDepthMeters: Float
    ): Float {
        val surface = state.detectedSurface
        if (!surface.isDetected || surface.contourXZ.size < 3) return 0f
        val contour = surface.contourXZ
        val local = contour.map {
            SurfaceContourPoint(
                it.x - surface.centerXMeters,
                it.z - surface.centerZMeters
            )
        }
        val signedArea = (0 until local.size).sumOf { index ->
            val a = local[index]
            val b = local[(index + 1) % local.size]
            (a.x * b.z - b.x * a.z).toDouble()
        }
        if (kotlin.math.abs(signedArea) < 1e-7) return 0f
        val orientation = if (signedArea > 0.0) 1f else -1f
        val halfW = footprintWidthMeters * 0.5f
        val halfD = footprintDepthMeters * 0.5f
        val offsetX = if (state.isSurfaceLocked) state.surfaceOffsetXMeters else 0f
        val offsetZ = if (state.isSurfaceLocked) state.surfaceOffsetZMeters else 0f
        val corners = listOf(
            offsetX - halfW to offsetZ - halfD,
            offsetX + halfW to offsetZ - halfD,
            offsetX + halfW to offsetZ + halfD,
            offsetX - halfW to offsetZ + halfD
        )
        var worstViolation = 0f
        corners.forEach { (px, pz) ->
            var cornerViolation = 0f
            for (index in local.indices) {
                val a = local[index]
                val b = local[(index + 1) % local.size]
                val dx = b.x - a.x
                val dz = b.z - a.z
                val length = hypot(dx.toDouble(), dz.toDouble()).toFloat()
                if (length < 1e-5f) continue
                val cross = (dx * (pz - a.z) - dz * (px - a.x)) * orientation / length
                val insideSigned = cross - EDGE_PADDING_METERS
                if (insideSigned < -cornerViolation) {
                    cornerViolation = -insideSigned
                }
            }
            worstViolation = max(worstViolation, cornerViolation)
        }
        return worstViolation
    }

    private fun fitsExplode(
        state: SpatialSpecState,
        explodeFraction: Float,
        scale: Float,
        usableWidth: Float,
        usableDepth: Float
    ): Boolean {
        val (w, d) = footprintAt(state, explodeFraction, scale)
        return w <= usableWidth + 0.0005f && d <= usableDepth + 0.0005f
    }

    /** Width (X) and depth (Z) in metres at 1.0x scale for the requested separation. */
    fun footprintAt(
        state: SpatialSpecState,
        explodeFraction: Float,
        scale: Float
    ): Pair<Float, Float> {
        val explode = explodeFraction.coerceIn(0f, 1f)
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        state.activeParts.forEach { part ->
            val caseCenter = state.activeGeometryCase?.parts
                ?.firstOrNull { it.partId == part.id }
                ?.centerMeters
            val base = if (caseCenter != null) {
                caseCenter + (part.explosionVector * explode)
            } else {
                part.basePosition + (part.explosionVector * explode)
            }
            val manual = if (part.id == PartId.AVIONICS_BAY) {
                Vec3(state.manualAvionicsOffsetXMeters, state.manualAvionicsOffsetYMeters, 0f)
            } else {
                Vec3(0f, 0f, 0f)
            }
            val center = base + manual
            val half = part.dimensionsMeters * 0.5f
            minX = min(minX, center.x - half.x)
            maxX = max(maxX, center.x + half.x)
            minZ = min(minZ, center.z - half.z)
            maxZ = max(maxZ, center.z + half.z)
        }
        if (!minX.isFinite() || !maxX.isFinite()) return 0f to 0f
        return ((maxX - minX) * scale) to ((maxZ - minZ) * scale)
    }
}
