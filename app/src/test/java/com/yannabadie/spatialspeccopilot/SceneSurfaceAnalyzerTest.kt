package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.NativeAnchorEvidence
import com.yannabadie.spatialspeccopilot.scene.NativePlaneCandidate
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceAnchorAnalyzer
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceProbeConfig
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SceneRuntimeCapabilities
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneSurfaceAnalyzerTest {

    @Test
    fun fitHorizontalTable_selectsTablePlateAndRejectsFloorWallAndNoisyMesh() {
        val tableVertices = listOf(
            Vec3(-0.45f, 0.78f, -1.72f),
            Vec3(-0.45f, 0.78f, -1.08f),
            Vec3(0.45f, 0.78f, -1.08f),
            Vec3(0.45f, 0.78f, -1.72f)
        )
        val tableIndices = listOf(0, 1, 2, 0, 2, 3)
        val floorVertices = listOf(
            Vec3(-1.5f, 0.04f, -2.5f),
            Vec3(-1.5f, 0.04f, -0.5f),
            Vec3(1.5f, 0.04f, -0.5f),
            Vec3(1.5f, 0.04f, -2.5f)
        )
        val wallVertices = listOf(
            Vec3(1.8f, 0.2f, -1.8f),
            Vec3(1.8f, 1.8f, -1.8f),
            Vec3(1.8f, 1.8f, -1.0f),
            Vec3(1.8f, 0.2f, -1.0f)
        )
        val combinedVertices = tableVertices + floorVertices + wallVertices
        val combinedIndices = tableIndices +
            listOf(4, 5, 6, 4, 6, 7) +
            listOf(8, 9, 10, 8, 10, 11)

        val fit = SurfaceAnchorAnalyzer.fitHorizontalTable(combinedVertices, combinedIndices)
        assertNotNull("Expected the horizontal table plate to be fitted", fit)
        assertEquals(0.78f, fit!!.topY, 0.005f)
        assertEquals(0.90f, fit.widthMeters, 0.01f)
        assertEquals(0.64f, fit.depthMeters, 0.01f)
        assertEquals(0.0f, fit.centerX, 0.005f)
        assertEquals(-1.40f, fit.centerZ, 0.005f)
        assertTrue(fit.areaM2 >= 0.57f)
        assertTrue(fit.residualMeters <= 0.001f)
        assertEquals(2, fit.retainedTriangles)
        assertEquals("MESH_GEOMETRY_FIT", fit.heightMethod)

        // A vertical wall alone has normal.y < 0.85 and must never be interpreted as a table.
        val wallOnly = SurfaceAnchorAnalyzer.fitHorizontalTable(wallVertices, listOf(0, 1, 2, 0, 2, 3))
        assertNull("Vertical wall must be rejected", wallOnly)

        // A floor outside the table height band must not be promoted to a table.
        val floorOnly = SurfaceAnchorAnalyzer.fitHorizontalTable(floorVertices, listOf(0, 1, 2, 0, 2, 3))
        assertNull("Floor outside table band must be rejected", floorOnly)

        // Heavy vertex noise produces residual > 15 mm and must be rejected conservatively.
        val noisyVertices = listOf(
            Vec3(-0.45f, 0.70f, -1.72f),
            Vec3(-0.45f, 0.86f, -1.08f),
            Vec3(0.45f, 0.70f, -1.08f),
            Vec3(0.45f, 0.86f, -1.72f)
        )
        val noisy = SurfaceAnchorAnalyzer.fitHorizontalTable(noisyVertices, tableIndices)
        assertNull("Noisy mesh above 15 mm residual must be rejected", noisy)
    }

    @Test
    fun rotateAndTransformAnchorVertexToWorld_matchesRightHandedYaw90() {
        val halfSqrt2 = kotlin.math.sqrt(0.5f)
        val rotated = SurfaceAnchorAnalyzer.rotateByQuaternion(
            Vec3(1f, 0f, 0f),
            qx = 0f,
            qy = halfSqrt2,
            qz = 0f,
            qw = halfSqrt2
        )
        assertEquals(0f, rotated.x, 0.001f)
        assertEquals(0f, rotated.y, 0.001f)
        assertEquals(-1f, rotated.z, 0.001f)

        val world = SurfaceAnchorAnalyzer.transformAnchorVertexToWorld(
            localVertex = Vec3(1f, 2f, 0f),
            anchorPosition = Vec3(0.5f, 0.8f, -1.4f),
            anchorRotationXyzw = floatArrayOf(0f, halfSqrt2, 0f, halfSqrt2),
            anchorScale = Vec3(1f, 1f, 1f)
        )
        assertEquals(0.5f, world.x, 0.001f)
        assertEquals(2.8f, world.y, 0.001f)
        assertEquals(-2.4f, world.z, 0.001f)
    }

    @Test
    fun selection_prefersSemanticTablePreservesCoordinatesAndRejectsWall() {
        val evidence = NativeAnchorEvidence(
            source = SurfaceSource.PLANE_ANCHOR,
            anchorUuid = "33333333-aaaa-bbbb-cccc-000000000003",
            semanticLabels = listOf("TABLE"),
            rawAnchorPositionMeters = Vec3(0.05f, 0.78f, -1.42f),
            stageAnchorPositionMeters = Vec3(0.05f, 0.78f, -1.42f),
            tableTopYMeters = 0.78f,
            widthMeters = 0.92f,
            depthMeters = 0.64f,
            heightMethod = "PLANE_TRANSFORM_Y"
        )
        val selected = SceneSurfaceCatalog.selectBestNativeHorizontalPlane(
            listOf(
                NativePlaneCandidate(
                    anchorUuid = "wall",
                    semanticLabel = "WALL",
                    isHorizontalUpward = false,
                    positionX = 0f,
                    positionY = 1.2f,
                    positionZ = -1.4f,
                    widthMeters = 2f,
                    depthMeters = 2.2f,
                    source = SurfaceSource.PLANE_ANCHOR
                ),
                NativePlaneCandidate(
                    anchorUuid = "floor",
                    semanticLabel = "FLOOR",
                    isHorizontalUpward = true,
                    positionX = 0f,
                    positionY = 0.72f,
                    positionZ = -1.4f,
                    widthMeters = 3f,
                    depthMeters = 3f,
                    source = SurfaceSource.MESH_ANCHOR
                ),
                NativePlaneCandidate(
                    anchorUuid = "sofa",
                    semanticLabel = "SOFA",
                    isHorizontalUpward = true,
                    positionX = 0.0f,
                    positionY = 0.55f,
                    positionZ = -0.5f,
                    widthMeters = 1.8f,
                    depthMeters = 0.9f,
                    source = SurfaceSource.MESH_ANCHOR
                ),
                NativePlaneCandidate(
                    anchorUuid = "chair",
                    semanticLabel = "CHAIR",
                    isHorizontalUpward = true,
                    positionX = 0.1f,
                    positionY = 0.5f,
                    positionZ = -0.6f,
                    widthMeters = 0.5f,
                    depthMeters = 0.5f,
                    source = SurfaceSource.MESH_ANCHOR
                ),
                NativePlaneCandidate(
                    anchorUuid = "bed",
                    semanticLabel = "BED",
                    isHorizontalUpward = true,
                    positionX = 0.0f,
                    positionY = 0.5f,
                    positionZ = -0.7f,
                    widthMeters = 2.0f,
                    depthMeters = 2.0f,
                    source = SurfaceSource.MESH_ANCHOR
                ),
                NativePlaneCandidate(
                    anchorUuid = "33333333-aaaa-bbbb-cccc-000000000003",
                    semanticLabel = "TABLE",
                    isHorizontalUpward = true,
                    positionX = 0.05f,
                    positionY = 0.78f,
                    positionZ = -1.42f,
                    widthMeters = 0.92f,
                    depthMeters = 0.64f,
                    source = SurfaceSource.PLANE_ANCHOR,
                    heightMethod = "PLANE_TRANSFORM_Y",
                    evidence = evidence
                )
            )
        )
        assertNotNull(selected)
        assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, selected!!.mode)
        assertEquals(SurfaceSource.PLANE_ANCHOR, selected.source)
        assertTrue(selected.isDetected)
        assertEquals("TABLE", selected.semanticLabel)
        assertEquals("PICO-PLANE-33333333", selected.surfaceId)
        assertEquals(0.05f, selected.centerXMeters, 0.0001f)
        assertEquals(-1.42f, selected.centerZMeters, 0.0001f)
        assertEquals(0.92f, selected.widthMeters, 0.0001f)
        assertEquals(0.64f, selected.depthMeters, 0.0001f)
        assertEquals(0.78f, selected.elevationYMeters, 0.0001f)
        assertEquals(evidence, selected.evidence)
        assertTrue(selected.badgeLabel.contains("PICO PLANE"))

        val meshSelected = SceneSurfaceCatalog.selectBestNativeHorizontalPlane(
            listOf(
                NativePlaneCandidate(
                    anchorUuid = "mesh-table-12345678",
                    semanticLabel = "TABLE",
                    isHorizontalUpward = true,
                    positionX = 0.02f,
                    positionY = 0.80f,
                    positionZ = -1.40f,
                    widthMeters = 0.88f,
                    depthMeters = 0.60f,
                    source = SurfaceSource.MESH_ANCHOR,
                    heightMethod = "MESH_BBOX_TOP"
                )
            )
        )
        assertNotNull(meshSelected)
        assertEquals(SurfaceSource.MESH_ANCHOR, meshSelected!!.source)
        assertEquals("MESH_BBOX_TOP", meshSelected.methodLabel)
        assertTrue(meshSelected.surfaceId.startsWith("PICO-MESH-"))
        assertTrue(meshSelected.badgeLabel.contains("PICO MESH"))

        // Only TABLE qualifies: floor, sofa, chair, bed alone never produce a native surface.
        val floorOnly = SceneSurfaceCatalog.classifyTables(
            listOf(
                NativePlaneCandidate(
                    anchorUuid = "floor",
                    semanticLabel = "FLOOR",
                    isHorizontalUpward = true,
                    positionX = 0f, positionY = 0.1f, positionZ = -1f,
                    widthMeters = 4f, depthMeters = 4f,
                    source = SurfaceSource.MESH_ANCHOR
                )
            )
        )
        assertEquals(SurfaceDiscoveryState.FLOOR_ONLY, floorOnly.discoveryState)
        assertTrue(floorOnly.accepted.isEmpty())

        val otherOnly = SceneSurfaceCatalog.classifyTables(
            listOf(
                NativePlaneCandidate(
                    anchorUuid = "sofa",
                    semanticLabel = "SOFA",
                    isHorizontalUpward = true,
                    positionX = 0.2f, positionY = 0.45f, positionZ = -0.4f,
                    widthMeters = 1.8f, depthMeters = 0.9f,
                    source = SurfaceSource.MESH_ANCHOR
                )
            )
        )
        assertEquals(SurfaceDiscoveryState.OTHER_LABELS, otherOnly.discoveryState)
        assertTrue(otherOnly.accepted.isEmpty())

        // Museum table 15 m away is explicitly rejected (TABLE_TOO_FAR), never clamped.
        val tooFar = SceneSurfaceCatalog.classifyTables(
            listOf(
                NativePlaneCandidate(
                    anchorUuid = "museum-table",
                    semanticLabel = "TABLE",
                    isHorizontalUpward = true,
                    positionX = -8.34f, positionY = 1.565f, positionZ = -11.835f,
                    widthMeters = 0.995f, depthMeters = 0.995f,
                    source = SurfaceSource.MESH_ANCHOR
                )
            )
        )
        assertEquals(SurfaceDiscoveryState.TABLE_TOO_FAR, tooFar.discoveryState)
        assertTrue(tooFar.accepted.isEmpty())
        assertEquals(14.47f, tooFar.rejectedTableDistanceMeters ?: 0f, 0.05f)

        // The living-room coffee table ~0.43 m from the user and 0.54 m high is accepted.
        val coffee = SceneSurfaceCatalog.classifyTables(
            listOf(
                NativePlaneCandidate(
                    anchorUuid = "coffee-table",
                    semanticLabel = "TABLE",
                    isHorizontalUpward = true,
                    positionX = 0.12f, positionY = 0.542f, positionZ = -0.414f,
                    widthMeters = 1.564f, depthMeters = 0.927f,
                    source = SurfaceSource.MESH_ANCHOR
                )
            )
        )
        assertEquals(SurfaceDiscoveryState.TABLE_READY, coffee.discoveryState)
        assertEquals(1, coffee.accepted.size)
        assertEquals(1.564f, coffee.accepted.first().widthMeters, 0.001f)
        assertEquals(0.927f, coffee.accepted.first().depthMeters, 0.001f)

        // Multiple valid tables are kept as selectable candidates.
        val multiple = SceneSurfaceCatalog.classifyTables(
            listOf(
                NativePlaneCandidate(
                    anchorUuid = "near-table",
                    semanticLabel = "TABLE",
                    isHorizontalUpward = true,
                    positionX = 0.2f, positionY = 0.6f, positionZ = -1.1f,
                    widthMeters = 0.8f, depthMeters = 0.6f,
                    source = SurfaceSource.MESH_ANCHOR
                ),
                NativePlaneCandidate(
                    anchorUuid = "far-table",
                    semanticLabel = "TABLE",
                    isHorizontalUpward = true,
                    positionX = -1.1f, positionY = 0.75f, positionZ = -1.8f,
                    widthMeters = 0.9f, depthMeters = 0.7f,
                    source = SurfaceSource.MESH_ANCHOR
                )
            )
        )
        assertEquals(SurfaceDiscoveryState.TABLE_READY, multiple.discoveryState)
        assertEquals(2, multiple.accepted.size)
        assertEquals("PICO-MESH-NEAR-TAB", multiple.accepted[0].surfaceId)
        assertEquals("PICO-MESH-FAR-TABL", multiple.accepted[1].surfaceId)
    }

    @Test
    fun fallbackDecision_distinguishesPermissionPlatformAndZeroAnchors() {
        assertEquals(
            "NOT_SPATIAL_PLATFORM",
            SurfaceAnchorAnalyzer.decideFallbackReason(false, false, 0, 0)
        )
        assertEquals(
            "PERMISSION_DENIED",
            SurfaceAnchorAnalyzer.decideFallbackReason(true, false, 0, 0)
        )
        assertEquals(
            "NO_ANCHORS_FROM_RUNTIME (planes=0, meshes=0)",
            SurfaceAnchorAnalyzer.decideFallbackReason(true, true, 0, 0)
        )
        val fallback = SceneSurfaceCatalog.referenceFallbackTabletop
        assertEquals(SurfaceSource.REFERENCE_FALLBACK, fallback.source)
        assertEquals(SurfacePlacementMode.REFERENCE_FALLBACK, fallback.mode)
        assertFalse(fallback.isDetected)
        assertEquals("REFERENCE-CAD-TABLETOP-01", fallback.surfaceId)
        assertTrue(fallback.badgeLabel.startsWith("SURFACE · REFERENCE ONLY"))
        assertFalse(fallback.badgeLabel.contains("PICO "))
    }

    @Test
    fun discoveryStatesAndBadgesNeverClaimNativeWhenNoTableIsValid() {
        val floorState = SpatialSpecState(
            surfaceDiscoveryState = SurfaceDiscoveryState.FLOOR_ONLY,
            detectedSurface = SceneSurfaceCatalog.referenceFallbackTabletop
        )
        assertTrue(floorState.surfaceBadgeLabel.contains("FLOOR ONLY"))
        assertTrue(floorState.surfaceBadgeLabel.contains("REFERENCE ONLY"))
        assertFalse(floorState.isNativeSurfaceDetected)

        val tooFarState = SpatialSpecState(
            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_TOO_FAR,
            surfaceRejectedTableDistanceMeters = 14.47f,
            detectedSurface = SceneSurfaceCatalog.referenceFallbackTabletop
        )
        assertTrue(tooFarState.surfaceBadgeLabel.contains("TABLE TOO FAR"))
        assertTrue(tooFarState.surfaceBadgeLabel.contains("14.5 m > 2.5 m"))

        val otherState = SpatialSpecState(
            surfaceDiscoveryState = SurfaceDiscoveryState.OTHER_LABELS,
            detectedSurface = SceneSurfaceCatalog.referenceFallbackTabletop
        )
        assertTrue(otherState.surfaceBadgeLabel.contains("NO TABLE LABEL"))

        val deniedState = SpatialSpecState(
            surfaceDiscoveryState = SurfaceDiscoveryState.PERMISSION_REQUIRED,
            detectedSurface = SceneSurfaceCatalog.referenceFallbackTabletop
        )
        assertTrue(deniedState.surfaceBadgeLabel.contains("PERMISSION REQUIRED"))

        val emptyState = SpatialSpecState()
        assertTrue(emptyState.surfaceBadgeLabel.startsWith("SURFACE · REFERENCE ONLY"))
    }

    @Test
    fun meshTableFitExtractsContourHullFromTopVertices() {
        val vertices = listOf(
            Vec3(0f, 1.0f, 0f),
            Vec3(0f, 1.0f, 1f),
            Vec3(1f, 1.0f, 1f),
            Vec3(1f, 1.0f, 0f)
        )
        val fit = SurfaceAnchorAnalyzer.fitHorizontalTable(vertices, listOf(0, 1, 2, 0, 2, 3))
        assertTrue(fit != null)
        val contour = fit!!.contourXZ
        assertTrue(contour.size >= 4)
        assertEquals(0f, contour.minOf { it.x }, 0.001f)
        assertEquals(1f, contour.maxOf { it.x }, 0.001f)
        assertEquals(0f, contour.minOf { it.z }, 0.001f)
        assertEquals(1f, contour.maxOf { it.z }, 0.001f)
        // A concave/extra interior vertex must not leak into the hull outline.
        val withInterior = vertices + Vec3(0.5f, 1.0f, 0.5f)
        val hull = SurfaceAnchorAnalyzer.contourFromVertices(withInterior)
        assertEquals(4, hull.size)
    }

    @Test
    fun meshTableFit_keepsOnlyTabletopHeightBandForContourAndOverflowRefusal() {
        // 1 x 1 m tabletop quad at y=1.0 plus an upward sloped triangle sharing the right edge
        // with a low vertex at y=.965 (3.5 cm below the top) that stretches x to 3 m. The low
        // vertex belongs to the same Y-cluster but must be excluded by the ±2 cm tabletop band.
        val vertices = listOf(
            Vec3(0f, 1f, 0f),
            Vec3(0f, 1f, 1f),
            Vec3(1f, 1f, 1f),
            Vec3(1f, 1f, 0f),
            Vec3(3f, 0.965f, 0.5f)
        )
        val indices = listOf(0, 1, 2, 0, 2, 3, 3, 2, 4)
        val filtered = SurfaceAnchorAnalyzer.tabletopVertices(vertices, topY = 1.0f)
        assertEquals(4, filtered.size)
        val fallbackContour = SurfaceAnchorAnalyzer.contourFromTabletopVertices(vertices, topY = 1.0f)
        assertEquals(4, fallbackContour.size)
        assertEquals(1f, fallbackContour.maxOf { it.x }, 0.001f)
        val fit = SurfaceAnchorAnalyzer.fitHorizontalTable(vertices, indices)
        assertTrue(fit != null)
        fit!!
        assertEquals("clean tabletop footprint", 1f, fit.widthMeters, 0.001f)
        assertEquals(1f, fit.depthMeters, 0.001f)
        assertEquals(1f, fit.contourXZ.maxOf { it.x }, 0.001f)
        assertEquals(0f, fit.contourXZ.minOf { it.x }, 0.001f)
        assertTrue(fit.contourXZ.none { it.x > 1.001f })

        // The same filtered contour drives table-fit overflow refusal: an offset of 0.8 m puts
        // the footprint corner outside the 1 x 1 m contour inset, even though the old low-vertex
        // outlier (x=3 m) would have hidden that overflow.
        val surface = DetectedHorizontalSurface(
            surfaceId = "PICO-MESH-FILTERED",
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 1.0f,
            centerXMeters = 0.5f,
            centerZMeters = 0.5f,
            widthMeters = fit.widthMeters,
            depthMeters = fit.depthMeters,
            anchorUuid = "filtered-table-anchor",
            source = SurfaceSource.MESH_ANCHOR,
            contourXZ = fit.contourXZ
        )
        val state = SpatialSpecState(
            designVariant = DesignVariant.REV_A_BASELINE,
            detectedSurface = surface,
            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
            surfaceOffsetXMeters = 0.8f,
            surfaceOffsetZMeters = 0f,
            assemblyScale = 1.0f,
            explodeFactor = 0f,
            surfaceSnappedToCenter = false
        )
        val (footprintW, footprintD) = TableFitPlanner.footprintAt(state, 0f, 1.0f)
        assertTrue(TableFitPlanner.contourOverflowMeters(state, footprintW, footprintD) > 0.05f)
        assertFalse(TableFitPlanner.fitsAt(state, 0f, 1.0f))
    }

    @Test
    fun inspectorDetailsToggleAndContourDefaultsRemainStable() {
        val collapsed = SpatialSpecReducer.reduce(SpatialSpecState(), SpatialAction.ToggleInspectorDetails)
        assertTrue(collapsed.inspectorDetailsExpanded)
        val expanded = SpatialSpecReducer.reduce(collapsed, SpatialAction.ToggleInspectorDetails)
        assertFalse(expanded.inspectorDetailsExpanded)
        val contour = listOf(
            SurfaceContourPoint(-0.4f, -0.2f),
            SurfaceContourPoint(0.4f, -0.2f),
            SurfaceContourPoint(0.4f, 0.2f),
            SurfaceContourPoint(-0.4f, 0.2f)
        )
        val surface = DetectedHorizontalSurface(
            surfaceId = "PICO-MESH-CONTOUR",
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 0.542f,
            centerXMeters = 0.12f,
            centerZMeters = -0.416f,
            widthMeters = 1.564f,
            depthMeters = 0.927f,
            anchorUuid = "contour-anchor",
            source = SurfaceSource.MESH_ANCHOR,
            contourXZ = contour
        )
        assertEquals(4, surface.contourXZ.size)
        assertEquals(0.4f, surface.distanceFromViewerMeters(0.52f, -0.416f), 0.001f)
    }

    @Test
    fun farDownwardTableIsGuidedByDirectionDistanceAndSeatsWhenApproaching() {
        val plane = NativePlaneCandidate(
            anchorUuid = "bedroom-table-1",
            semanticLabel = "TABLE",
            isHorizontalUpward = true,
            positionX = -3.32f,
            positionY = 0.75f,
            positionZ = -0.70f,
            widthMeters = 0.341f,
            depthMeters = 0.342f,
            source = SurfaceSource.PLANE_ANCHOR,
            planeOrientation = "HORIZONTAL_UPWARD"
        )
        // A downward TABLE is not a valid guidance target.
        val downwardClassification = SceneSurfaceCatalog.classifyTables(
            listOf(plane.copy(isHorizontalUpward = false, planeOrientation = "HORIZONTAL_DOWNWARD"))
        )
        assertFalse(downwardClassification.discoveryState == SurfaceDiscoveryState.TABLE_READY)
        assertEquals(null, downwardClassification.farTable)
        val classification = SceneSurfaceCatalog.classifyTables(listOf(plane))
        assertEquals(SurfaceDiscoveryState.TABLE_TOO_FAR, classification.discoveryState)
        assertTrue(classification.accepted.isEmpty())
        assertEquals(3.395f, classification.rejectedTableDistanceMeters ?: 0f, 0.02f)
        val farSurface = classification.farTable
        assertTrue(farSurface != null)

        val caps = SceneRuntimeCapabilities(
            isSpatialPlatform = true,
            isSpatialEmulator = true,
            hasSpatialDataPermission = true,
            planeTrackingState = "RUNNING",
            meshTrackingState = "RUNNING",
            eyeTrackingSupport = "WITHOUT_PERMISSION",
            handTrackingSupport = "WITHOUT_PERMISSION",
            hmdTrackingSupport = "SUPPORTED",
            detectedNativePlanes = 57,
            detectedNativeMeshes = 48,
            discoveryState = SurfaceDiscoveryState.TABLE_TOO_FAR,
            tableAnchorsDetected = 1,
            nearestTableDistanceMeters = 3.395f
        )
        val guided = SpatialSpecReducer.reduce(
            SpatialSpecState(),
            SpatialAction.SyncSurfaceProbeOutcome(
                capabilities = caps,
                surface = SceneSurfaceCatalog.referenceFallbackTabletop,
                fallbackReason = "TABLE_TOO_FAR",
                discoveryState = SurfaceDiscoveryState.TABLE_TOO_FAR,
                tableCandidates = emptyList(),
                rejectedTableDistanceMeters = 3.395f,
                farTable = farSurface
            )
        )
        val text = guided.surfaceGuidanceText ?: ""
        assertTrue(text, text.contains("Table 3.4 m away"))
        assertTrue(text, text.contains("left"))
        assertTrue(text, text.contains("closer"))
        assertEquals(-78.1f, guided.surfaceGuidanceAzimuthDeg ?: 0f, 1f)
        assertTrue((guided.surfaceGuidanceStepCloserMeters ?: 0f) in 0.9f..1.2f)

        // Once the user has moved within 2.5 m, the reducer seats the assembly on that table.
        val approached = SpatialSpecReducer.reduce(
            guided,
            SpatialAction.UpdateViewerPose(-2.05f, -0.45f, poseAvailable = true)
        )
        assertFalse(approached.isSurfaceLocked == false)
        assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, approached.surfacePlacementMode)
        assertEquals(SurfaceDiscoveryState.TABLE_READY, approached.surfaceDiscoveryState)
        assertTrue(approached.detectedSurface.isDetected)
        assertEquals(SurfaceSource.PLANE_ANCHOR, approached.detectedSurface.source)
        assertEquals(null, approached.surfaceFarTable)
        assertEquals(-2.05f + 0f, approached.surfaceViewerX, 0.0001f)
    }

    @Test
    fun meshTopSuppliesFarTableSurfaceAndNoTableSaysItInOneSentence() {
        val plane = NativePlaneCandidate(
            anchorUuid = "bedroom-plane-table",
            semanticLabel = "TABLE",
            isHorizontalUpward = false,
            positionX = -4.25f,
            positionY = 1.10f,
            positionZ = -3.37f,
            widthMeters = 0.881f,
            depthMeters = 0.863f,
            source = SurfaceSource.PLANE_ANCHOR,
            planeOrientation = "HORIZONTAL_DOWNWARD"
        )
        val meshTop = NativePlaneCandidate(
            anchorUuid = "bedroom-mesh-unknown",
            semanticLabel = "MESH_TABLE_SURFACE",
            isHorizontalUpward = true,
            positionX = -4.36f,
            positionY = 1.128f,
            positionZ = -3.41f,
            widthMeters = 0.408f,
            depthMeters = 0.400f,
            source = SurfaceSource.MESH_ANCHOR,
            heightMethod = "MESH_GEOMETRY_FIT_UNLABELED",
            contourXZ = listOf(
                SurfaceContourPoint(-4.56f, -3.61f),
                SurfaceContourPoint(-4.16f, -3.61f),
                SurfaceContourPoint(-4.16f, -3.21f),
                SurfaceContourPoint(-4.56f, -3.21f)
            )
        )
        val classification = SceneSurfaceCatalog.classifyTables(listOf(plane, meshTop))
        assertEquals(SurfaceDiscoveryState.TABLE_TOO_FAR, classification.discoveryState)
        val far = classification.farTable
        assertTrue(far != null)
        assertEquals(SurfaceSource.MESH_ANCHOR, far!!.source)
        assertEquals(1.128f, far.elevationYMeters, 0.001f)
        assertEquals(0.408f, far.widthMeters, 0.001f)
        assertEquals(4, far.contourXZ.size)

        val noTableCaps = SceneRuntimeCapabilities(
            isSpatialPlatform = true,
            isSpatialEmulator = true,
            hasSpatialDataPermission = true,
            planeTrackingState = "RUNNING",
            meshTrackingState = "RUNNING",
            eyeTrackingSupport = "WITHOUT_PERMISSION",
            handTrackingSupport = "WITHOUT_PERMISSION",
            hmdTrackingSupport = "SUPPORTED",
            detectedNativePlanes = 2,
            detectedNativeMeshes = 3,
            discoveryState = SurfaceDiscoveryState.OTHER_LABELS,
            tableAnchorsDetected = 0
        )
        val emptyRoom = SpatialSpecReducer.reduce(
            SpatialSpecState(),
            SpatialAction.SyncSurfaceProbeOutcome(
                capabilities = noTableCaps,
                surface = SceneSurfaceCatalog.referenceFallbackTabletop,
                discoveryState = SurfaceDiscoveryState.OTHER_LABELS
            )
        )
        val sentence = emptyRoom.surfaceGuidanceText ?: ""
        assertTrue(sentence, sentence.contains("No table found in this room"))
        assertTrue(sentence, sentence.contains("living room"))
    }

    @Test
    fun tableCandidateSelectionSeatsAssemblyOnChosenNativeTableWithRawCoordinates() {
        val near = DetectedSurfaceFixtures.nativePlaneTable().copy(
            surfaceId = "PICO-MESH-AAAAAAAA",
            source = SurfaceSource.MESH_ANCHOR,
            anchorUuid = "aaaaaaaa-0000-0000-0000-000000000001",
            centerXMeters = 0.12f,
            centerZMeters = -0.414f,
            elevationYMeters = 0.542f,
            widthMeters = 1.564f,
            depthMeters = 0.927f
        )
        val other = near.copy(
            surfaceId = "PICO-MESH-BBBBBBBB",
            anchorUuid = "bbbbbbbb-0000-0000-0000-000000000002",
            centerXMeters = 0.75f,
            centerZMeters = -1.10f,
            elevationYMeters = 0.60f,
            widthMeters = 0.90f,
            depthMeters = 0.70f
        )
        val caps = SceneRuntimeCapabilities(
            isSpatialPlatform = true,
            isSpatialEmulator = true,
            hasSpatialDataPermission = true,
            planeTrackingState = "RUNNING",
            meshTrackingState = "RUNNING",
            eyeTrackingSupport = "WITHOUT_PERMISSION",
            handTrackingSupport = "WITHOUT_PERMISSION",
            hmdTrackingSupport = "SUPPORTED",
            detectedNativePlanes = 0,
            detectedNativeMeshes = 2,
            discoveryState = SurfaceDiscoveryState.TABLE_READY,
            tableAnchorsDetected = 2,
            nearestTableDistanceMeters = 0.43f
        )
        val synced = SpatialSpecReducer.reduce(
            SpatialSpecState(),
            SpatialAction.SyncSurfaceProbeOutcome(
                capabilities = caps,
                surface = near,
                discoveryState = SurfaceDiscoveryState.TABLE_READY,
                tableCandidates = listOf(near, other)
            )
        )
        assertEquals(2, synced.surfaceCandidates.size)
        assertEquals(near.surfaceId, synced.selectedSurfaceCandidateId)
        assertEquals(SurfacePlacementMode.FLOATING_STAGE, synced.surfacePlacementMode)

        val chosen = SpatialSpecReducer.reduce(synced, SpatialAction.SelectSurfaceCandidate(other.surfaceId))
        assertEquals(other.surfaceId, chosen.detectedSurface.surfaceId)
        assertEquals(other.surfaceId, chosen.selectedSurfaceCandidateId)
        assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, chosen.surfacePlacementMode)
        assertEquals(0.75f, chosen.effectivePivotMeters.x, 0.0001f)
        assertEquals(-1.10f, chosen.effectivePivotMeters.z, 0.0001f)
        assertEquals(
            0.60f + SceneSurfaceCatalog.BASE_COLLAR_BOTTOM_CLEARANCE_M * chosen.assemblyScale,
            chosen.effectivePivotMeters.y,
            0.0001f
        )

        // Snap on living-room coffee table: base of collar sits on TABLE plane within 10 mm.
        val livingSnapped = SpatialSpecReducer.reduce(
            SpatialSpecState(detectedSurface = near),
            SpatialAction.SnapToSurface()
        )
        val baseBottomY = livingSnapped.effectivePivotMeters.y -
            SceneSurfaceCatalog.BASE_COLLAR_BOTTOM_CLEARANCE_M * livingSnapped.assemblyScale
        assertEquals(0.542f, baseBottomY, 0.010f)
        assertEquals(0.12f, livingSnapped.effectivePivotMeters.x, 0.0001f)
        assertEquals(-0.414f, livingSnapped.effectivePivotMeters.z, 0.0001f)
        assertEquals(1.564f, livingSnapped.detectedSurface.widthMeters, 0.001f)
        assertEquals(0.927f, livingSnapped.detectedSurface.depthMeters, 0.001f)
    }

    @Test
    fun externalCommandsNeverFabricateNativeSurfaceAndNativePivotUsesAnchorHeight() {
        val nativeAction = SpatialSpecReducer.parseExternalCommand(null, surfaceMode = "native")
        assertEquals(SpatialAction.RequestSurfaceScan, nativeAction)
        val afterScan = SpatialSpecReducer.reduce(SpatialSpecState(), nativeAction!!)
        assertEquals(SurfacePlacementMode.FLOATING_STAGE, afterScan.surfacePlacementMode)
        assertEquals(SurfaceSource.REFERENCE_FALLBACK, afterScan.detectedSurface.source)
        assertFalse(afterScan.isNativeSurfaceDetected)

        val nativeSurface = DetectedSurfaceFixtures.nativePlaneTable()
        val nativeState = SpatialSpecState(detectedSurface = nativeSurface)
        val snapped = SpatialSpecReducer.reduce(nativeState, SpatialAction.SnapToSurface())
        assertTrue(snapped.isNativeSurfaceDetected)
        assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, snapped.surfacePlacementMode)
        assertEquals(0.78f, snapped.detectedSurface.elevationYMeters, 0.0001f)
        assertEquals(
            0.78f + SceneSurfaceCatalog.BASE_COLLAR_BOTTOM_CLEARANCE_M * snapped.assemblyScale,
            snapped.effectivePivotMeters.y,
            0.0001f
        )
        assertEquals(0.05f, snapped.effectivePivotMeters.x, 0.0001f)
        assertEquals(-1.42f, snapped.effectivePivotMeters.z, 0.0001f)
        // Far museum table (>2.5 m) is refused: object never teleports / no display clamp.
        val farSurface = DetectedSurfaceFixtures.nativePlaneTable().copy(
            centerXMeters = -8.34f,
            centerZMeters = -11.835f,
            elevationYMeters = 1.565f
        )
        val farSnapped = SpatialSpecReducer.reduce(
            SpatialSpecState(detectedSurface = farSurface),
            SpatialAction.SnapToSurface()
        )
        assertFalse(farSnapped.isNativeSurfaceDetected)
        assertEquals(SurfacePlacementMode.REFERENCE_FALLBACK, farSnapped.surfacePlacementMode)
        assertEquals(SurfaceSource.REFERENCE_FALLBACK, farSnapped.detectedSurface.source)
        assertEquals(-0.02f, farSnapped.effectivePivotMeters.x, 0.001f)
        assertEquals(-1.40f, farSnapped.effectivePivotMeters.z, 0.001f)
        assertEquals(
            1.14f + SceneSurfaceCatalog.BASE_COLLAR_BOTTOM_CLEARANCE_M,
            farSnapped.effectivePivotMeters.y,
            0.001f
        )

        val configured = SpatialSpecReducer.reduce(
            SpatialSpecState(),
            SpatialAction.SetSurfaceProbeConfig(SurfaceProbeConfig.PLANES_ONLY)
        )
        assertEquals(SurfaceProbeConfig.PLANES_ONLY, configured.surfaceProbeConfig)
        assertEquals(1, configured.surfaceScanNonce)
        val denied = SpatialSpecReducer.reduce(
            configured,
            SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.DENIED)
        )
        assertEquals(SurfacePermissionState.DENIED, denied.surfacePermissionState)
        assertEquals(1, denied.surfaceScanNonce)
        val granted = SpatialSpecReducer.reduce(
            denied,
            SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.GRANTED)
        )
        assertEquals(SurfacePermissionState.GRANTED, granted.surfacePermissionState)
        assertEquals(2, granted.surfaceScanNonce)
    }
}

class ViewerDistanceCandidateTest {
    @Test
    fun candidateDistanceUsesRealViewerMeasurementAndFallsBackToOrigin() {
        val measured = NativePlaneCandidate(
            anchorUuid = "55555555-aaaa-bbbb-cccc-000000000005",
            semanticLabel = "TABLE",
            isHorizontalUpward = true,
            positionX = 0.1205f,
            positionY = 0.542f,
            positionZ = -0.672f,
            widthMeters = 1.56f,
            depthMeters = 0.93f,
            viewerDistanceMeters = 0.44f
        )
        assertEquals(0.44f, measured.distanceFromViewerMeters, 0.0001f)
        val noSample = measured.copy(viewerDistanceMeters = null)
        assertEquals(
            kotlin.math.hypot(0.1205, -0.672).toFloat(),
            noSample.distanceFromViewerMeters,
            0.0001f
        )
    }
}

private object DetectedSurfaceFixtures {
    fun nativePlaneTable() = com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface(
        surfaceId = "PICO-PLANE-33333333",
        mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        semanticLabel = "TABLE",
        elevationYMeters = 0.78f,
        centerXMeters = 0.05f,
        centerZMeters = -1.42f,
        widthMeters = 0.92f,
        depthMeters = 0.64f,
        anchorUuid = "33333333-aaaa-bbbb-cccc-000000000003",
        source = SurfaceSource.PLANE_ANCHOR,
        evidence = NativeAnchorEvidence(
            source = SurfaceSource.PLANE_ANCHOR,
            anchorUuid = "33333333-aaaa-bbbb-cccc-000000000003",
            semanticLabels = listOf("TABLE"),
            rawAnchorPositionMeters = Vec3(0.05f, 0.78f, -1.42f),
            stageAnchorPositionMeters = Vec3(0.05f, 0.78f, -1.42f),
            tableTopYMeters = 0.78f,
            widthMeters = 0.92f,
            depthMeters = 0.64f,
            heightMethod = "PLANE_TRANSFORM_Y"
        )
    )
}
