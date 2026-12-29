package com.yannabadie.spatialspeccopilot.scene

import com.yannabadie.spatialspeccopilot.model.Vec3
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlinx.coroutines.delay

enum class SurfaceSource {
    PLANE_ANCHOR,
    MESH_ANCHOR,
    REFERENCE_FALLBACK
}

enum class SurfaceProbeConfig {
    PLANES_ONLY,
    MESH_ONLY,
    BOTH;

    val displayName: String
        get() = when (this) {
            PLANES_ONLY -> "planes"
            MESH_ONLY -> "mesh"
            BOTH -> "both"
        }

    companion object {
        fun parse(raw: String?): SurfaceProbeConfig? = when (raw?.trim()?.lowercase()) {
            "planes", "plane", "planes_only", "plane_anchor", "planeanchor" -> PLANES_ONLY
            "mesh", "meshes", "mesh_only", "mesh_anchor", "meshanchor" -> MESH_ONLY
            "both", "all", "planes+mesh", "plane+mesh" -> BOTH
            else -> null
        }
    }
}

enum class SurfacePermissionState {
    NOT_REQUESTED,
    GRANTED,
    DENIED
}

/** Access to the room given outside of the app's own request, for instance in the system settings. */
object SceneAccessWatch {
    const val LOOK_EVERY_MS = 1_000L

    /**
     * Returns true once access that was missing is there, false as soon as the app knows about it by another way. PICO OS keeps the app
     * active behind the settings window, so no event tells the way back: the app looks by itself. It does not look while it is paused, as it
     * is while the system window asks: the answer of that window arrives before the app is active again, and starts the search itself.
     */
    suspend fun awaitGranted(
        known: () -> SurfacePermissionState,
        active: () -> Boolean,
        access: () -> Boolean,
        lookEveryMs: Long = LOOK_EVERY_MS
    ): Boolean {
        var missing = false
        while (known() != SurfacePermissionState.GRANTED) {
            if (active()) {
                if (!access()) missing = true else if (missing) return true
            }
            delay(lookEveryMs)
        }
        return false
    }
}

data class MeshTableFit(
    val topY: Float,
    val centerX: Float,
    val centerZ: Float,
    val widthMeters: Float,
    val depthMeters: Float,
    val areaM2: Float,
    val residualMeters: Float,
    val retainedTriangles: Int,
    val heightMethod: String = HEIGHT_METHOD,
    val contourXZ: List<SurfaceContourPoint> = emptyList()
) {
    companion object {
        const val HEIGHT_METHOD: String = "MESH_GEOMETRY_FIT"
    }
}

/** Stage-space tabletop outline point (X/Z plane), ordered around the actual vertex hull. */
data class SurfaceContourPoint(val x: Float, val z: Float)

/**
 * Pure-Kotlin geometry helpers for PICO scene anchors. No Android/SDK imports so the
 * selection, coordinate conversion and conservative table fit can be unit tested on the JVM.
 */
object SurfaceAnchorAnalyzer {
    const val MIN_TABLE_Y_M: Float = 0.45f
    const val MAX_TABLE_Y_M: Float = 1.35f
    const val MIN_HORIZONTAL_NORMAL_Y: Float = 0.85f
    const val MIN_CLUSTER_AREA_M2: Float = 0.04f
    const val MIN_TABLE_WIDTH_M: Float = 0.30f
    const val MIN_TABLE_DEPTH_M: Float = 0.22f
    const val MAX_RESIDUAL_M: Float = 0.015f
    const val CLUSTER_Y_TOLERANCE_M: Float = 0.020f
    /** Only vertices within this height band of the tabletop belong to the tabletop outline. */
    const val TABLETOP_VERTEX_TOLERANCE_M: Float = 0.020f

    fun rotateByQuaternion(
        vector: Vec3,
        qx: Float,
        qy: Float,
        qz: Float,
        qw: Float
    ): Vec3 {
        val len = sqrt(qx * qx + qy * qy + qz * qz + qw * qw)
        if (!len.isFinite() || len <= 1e-6f) return vector
        val x = qx / len
        val y = qy / len
        val z = qz / len
        val w = qw / len
        // q * v * q^-1 via t = 2 * cross(q.xyz, v); v' = v + w*t + cross(q.xyz, t)
        val tx = 2f * (y * vector.z - z * vector.y)
        val ty = 2f * (z * vector.x - x * vector.z)
        val tz = 2f * (x * vector.y - y * vector.x)
        return Vec3(
            vector.x + w * tx + (y * tz - z * ty),
            vector.y + w * ty + (z * tx - x * tz),
            vector.z + w * tz + (x * ty - y * tx)
        )
    }

    /**
     * Transforms an anchor-local vertex into tracking/world space. The caller then applies
     * the Stage root `convertPositionFrom(..., null)` conversion on the produced point.
     */
    fun transformAnchorVertexToWorld(
        localVertex: Vec3,
        anchorPosition: Vec3,
        anchorRotationXyzw: FloatArray,
        anchorScale: Vec3 = Vec3(1f, 1f, 1f)
    ): Vec3 {
        require(anchorRotationXyzw.size == 4) { "anchorRotationXyzw must contain [x, y, z, w]" }
        val scaled = Vec3(
            localVertex.x * anchorScale.x,
            localVertex.y * anchorScale.y,
            localVertex.z * anchorScale.z
        )
        val rotated = rotateByQuaternion(
            scaled,
            anchorRotationXyzw[0],
            anchorRotationXyzw[1],
            anchorRotationXyzw[2],
            anchorRotationXyzw[3]
        )
        return Vec3(
            anchorPosition.x + rotated.x,
            anchorPosition.y + rotated.y,
            anchorPosition.z + rotated.z
        )
    }

    fun decideFallbackReason(
        isSpatialPlatform: Boolean,
        hasSpatialDataPermission: Boolean,
        detectedPlanes: Int,
        detectedMeshes: Int
    ): String = when {
        !isSpatialPlatform -> "NOT_SPATIAL_PLATFORM"
        !hasSpatialDataPermission -> "PERMISSION_DENIED"
        else -> "NO_ANCHORS_FROM_RUNTIME (planes=$detectedPlanes, meshes=$detectedMeshes)"
    }

    // Only the explicit TABLE label qualifies as a table; FLOOR/sofa/chair/bed never do.
    fun semanticRank(semanticLabel: String): Int = if (semanticLabel.trim().equals("TABLE", ignoreCase = true)) 3 else 0

    private data class TriangleSample(
        val centroidY: Float,
        val area: Float,
        val minX: Float,
        val maxX: Float,
        val minZ: Float,
        val maxZ: Float,
        val vertexYs: List<Float>,
        val vertices: List<Vec3>
    )

    /** Convex hull of Stage-space vertices projected onto the horizontal X/Z plane. */
    fun contourFromVertices(vertices: List<Vec3>, maxVertices: Int = 32): List<SurfaceContourPoint> {
        val points = vertices
            .filter { isFinite(it) }
            .map { SurfaceContourPoint(it.x, it.z) }
            .distinctBy { (it.x * 2000f).toInt() to (it.z * 2000f).toInt() }
            .sortedWith(compareBy<SurfaceContourPoint> { it.x }.thenBy { it.z })
        if (points.size < 3) return emptyList()
        val lower = ArrayList<SurfaceContourPoint>()
        for (p in points) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0f) {
                lower.removeAt(lower.size - 1)
            }
            lower += p
        }
        val upper = ArrayList<SurfaceContourPoint>()
        for (p in points.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0f) {
                upper.removeAt(upper.size - 1)
            }
            upper += p
        }
        val hull = (lower.dropLast(1) + upper.dropLast(1))
        if (hull.size < 3) return emptyList()
        if (hull.size <= maxVertices) return hull
        // Uniformly subsample large hulls while preserving the outline order.
        return List(maxVertices) { index ->
            hull[(index.toLong() * hull.size / maxVertices).toInt()]
        }
    }

    /**
     * Keeps only vertices within ±2 cm of the detected tabletop height. A labeled TABLE mesh can
     * include legs, aprons or underside geometry; those must never stretch the tabletop contour
     * (which also drives table-fit overflow refusal).
     */
    fun tabletopVertices(
        vertices: List<Vec3>,
        topY: Float,
        toleranceM: Float = TABLETOP_VERTEX_TOLERANCE_M
    ): List<Vec3> = vertices.filter { isFinite(it) && abs(it.y - topY) <= toleranceM }

    fun contourFromTabletopVertices(
        vertices: List<Vec3>,
        topY: Float,
        toleranceM: Float = TABLETOP_VERTEX_TOLERANCE_M,
        maxVertices: Int = 32
    ): List<SurfaceContourPoint> =
        contourFromVertices(tabletopVertices(vertices, topY, toleranceM), maxVertices)


    private fun cross(
        o: SurfaceContourPoint,
        a: SurfaceContourPoint,
        b: SurfaceContourPoint
    ): Float = (a.x - o.x) * (b.z - o.z) - (a.z - o.z) * (b.x - o.x)

    /**
     * Conservative horizontal table-top fit from stage-space vertices/indices.
     * Rejects vertical walls (normal.y < 0.85) and floors outside the table height band.
     * Only meaningful when the mesh anchor is exposed without a semantic label.
     */
    fun fitHorizontalTable(
        vertices: List<Vec3>,
        indices: List<Int>
    ): MeshTableFit? {
        if (vertices.size < 3 || indices.size < 3 || indices.size % 3 != 0) return null
        val triangles = ArrayList<TriangleSample>()
        var index = 0
        while (index + 2 < indices.size) {
            val i0 = indices[index]
            val i1 = indices[index + 1]
            val i2 = indices[index + 2]
            index += 3
            if (i0 !in vertices.indices || i1 !in vertices.indices || i2 !in vertices.indices) continue
            val a = vertices[i0]
            val b = vertices[i1]
            val c = vertices[i2]
            if (!isFinite(a) || !isFinite(b) || !isFinite(c)) continue
            val ab = b - a
            val ac = c - a
            val nx = ab.y * ac.z - ab.z * ac.y
            val ny = ab.z * ac.x - ab.x * ac.z
            val nz = ab.x * ac.y - ab.y * ac.x
            val nLen = sqrt(nx * nx + ny * ny + nz * nz)
            if (!nLen.isFinite() || nLen <= 1e-7f) continue
            val normalY = ny / nLen
            if (normalY < MIN_HORIZONTAL_NORMAL_Y) continue
            val area = nLen * 0.5f
            if (!area.isFinite() || area <= 1e-6f) continue
            triangles += TriangleSample(
                centroidY = (a.y + b.y + c.y) / 3f,
                area = area,
                minX = minOf(a.x, b.x, c.x),
                maxX = maxOf(a.x, b.x, c.x),
                minZ = minOf(a.z, b.z, c.z),
                maxZ = maxOf(a.z, b.z, c.z),
                vertexYs = listOf(a.y, b.y, c.y),
                vertices = listOf(a, b, c)
            )
        }
        if (triangles.isEmpty()) return null

        val sorted = triangles.sortedBy { it.centroidY }
        val clusters = ArrayList<MutableList<TriangleSample>>()
        var current = ArrayList<TriangleSample>()
        var weightedY = 0f
        var totalArea = 0f
        for (triangle in sorted) {
            if (current.isEmpty()) {
                current.add(triangle)
                weightedY = triangle.centroidY * triangle.area
                totalArea = triangle.area
                continue
            }
            val currentCenter = if (totalArea > 0f) weightedY / totalArea else 0f
            if (abs(triangle.centroidY - currentCenter) <= CLUSTER_Y_TOLERANCE_M) {
                current.add(triangle)
                weightedY += triangle.centroidY * triangle.area
                totalArea += triangle.area
            } else {
                clusters += current
                current = arrayListOf(triangle)
                weightedY = triangle.centroidY * triangle.area
                totalArea = triangle.area
            }
        }
        if (current.isNotEmpty()) clusters += current

        var best: MeshTableFit? = null
        var bestScore: Pair<Float, Float>? = null
        clusters.forEach { cluster ->
            val clusterArea = cluster.sumOf { it.area.toDouble() }.toFloat()
            if (clusterArea < MIN_CLUSTER_AREA_M2) return@forEach
            if (cluster.size < 2) return@forEach
            val meanY = cluster.sumOf { (it.centroidY * it.area).toDouble() }.toFloat() / clusterArea
            if (meanY !in MIN_TABLE_Y_M..MAX_TABLE_Y_M) return@forEach
            // Planarity residual is computed from the actual vertex heights, not only triangle
            // centroids, so a folded/noisy quad with a matching centroid cannot pass as a table.
            val allVertexYs = cluster.flatMap { it.vertexYs }
            val vertexMeanY = allVertexYs.sumOf { it.toDouble() }.toFloat() / allVertexYs.size
            val residual = sqrt(
                (allVertexYs.sumOf { y ->
                    val dy = y - vertexMeanY
                    (dy * dy).toDouble()
                }.toFloat() / allVertexYs.size).coerceAtLeast(0f)
            )
            if (residual > MAX_RESIDUAL_M) return@forEach
            // Area-weighted median Y is robust to a few noisy triangle centroids.
            val medianY = weightedMedianY(cluster, clusterArea)
            // Keep only vertices near the tabletop plane before deriving footprint + contour.
            val tabletopVerts = tabletopVertices(cluster.flatMap { it.vertices }, medianY)
            if (tabletopVerts.size < 3) return@forEach
            val minX = tabletopVerts.minOf { it.x }
            val maxX = tabletopVerts.maxOf { it.x }
            val minZ = tabletopVerts.minOf { it.z }
            val maxZ = tabletopVerts.maxOf { it.z }
            val width = maxX - minX
            val depth = maxZ - minZ
            if (width < MIN_TABLE_WIDTH_M || depth < MIN_TABLE_DEPTH_M) return@forEach
            val centerX = (minX + maxX) * 0.5f
            val centerZ = (minZ + maxZ) * 0.5f
            val contour = contourFromVertices(tabletopVerts)
            if (contour.size < 3) return@forEach
            val distanceToInspect = hypot(
                (centerX - SceneSurfaceCatalog.FLOATING_PIVOT_X).toDouble(),
                (centerZ - SceneSurfaceCatalog.FLOATING_PIVOT_Z).toDouble()
            ).toFloat()
            val score = clusterArea to -distanceToInspect
            val currentBest = bestScore
            val isBetter = currentBest == null ||
                score.first > currentBest.first + 1e-5f ||
                (abs(score.first - currentBest.first) <= 1e-5f && score.second > currentBest.second)
            if (isBetter) {
                bestScore = score
                best = MeshTableFit(
                    topY = medianY,
                    centerX = centerX,
                    centerZ = centerZ,
                    widthMeters = width,
                    depthMeters = depth,
                    areaM2 = clusterArea,
                    residualMeters = residual,
                    retainedTriangles = cluster.size,
                    contourXZ = contour
                )
            }
        }
        return best
    }

    private fun weightedMedianY(cluster: List<TriangleSample>, totalArea: Float): Float {
        val sorted = cluster.sortedBy { it.centroidY }
        val half = totalArea * 0.5f
        var cumulative = 0f
        for (triangle in sorted) {
            cumulative += triangle.area
            if (cumulative >= half) return triangle.centroidY
        }
        return sorted.lastOrNull()?.centroidY ?: 0f
    }

    private fun isFinite(v: Vec3): Boolean =
        v.x.isFinite() && v.y.isFinite() && v.z.isFinite()
}
