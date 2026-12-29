package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.PartRenderScalePolicy
import com.yannabadie.spatialspeccopilot.model.RoomDiagnosisPlanner
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryBoxConsistencyRegressionTest {
    private fun table(width: Float, depth: Float) = DetectedHorizontalSurface(
        surfaceId = "PICO-MESH-C2",
        mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        semanticLabel = "TABLE",
        elevationYMeters = 0.542f,
        centerXMeters = 0f,
        centerZMeters = 0f,
        widthMeters = width,
        depthMeters = depth,
        anchorUuid = "c2-anchor",
        source = SurfaceSource.MESH_ANCHOR
    )

    private fun state(surface: DetectedHorizontalSurface, caseSpec: GeometryCaseSpec? = null) =
        SpatialSpecState(
            designVariant = DesignVariant.REV_A_BASELINE,
            detectedSurface = surface,
            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
            surfaceCandidates = listOf(surface),
            selectedSurfaceCandidateId = surface.surfaceId,
            activeGeometryCase = caseSpec,
            activeGeometryCaseId = caseSpec?.caseId,
            turntableYawDeg = 0f,
            turntablePitchDeg = 0f
        )

    private fun customCase(
        avnCenterX: Float = -0.20f,
        avnSizeX: Float = 0.141f,
        lidarSizeX: Float? = null,
        rules: List<com.yannabadie.spatialspeccopilot.model.ClearanceRuleSpec> = GeometryBaseCatalog.baseRules
    ): GeometryCaseSpec {
        val base = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        return base.copy(
            caseId = "CUSTOM_C2",
            parts = base.parts.map { part ->
                when (part.partId) {
                    PartId.AVIONICS_BAY -> part.copy(
                        centerMeters = part.centerMeters.copy(x = avnCenterX),
                        sizeMeters = part.sizeMeters.copy(x = avnSizeX)
                    )
                    PartId.LIDAR_DOME -> if (lidarSizeX != null) {
                        part.copy(sizeMeters = part.sizeMeters.copy(x = lidarSizeX))
                    } else {
                        part
                    }
                    else -> part
                }
            },
            rules = rules
        )
    }

    @Test
    fun plannerUsesCaseBoxesOnBothSidesOfPairIsolationLimit() {
        val avnOnlyRule = GeometryBaseCatalog.baseRules.first { it.id == GeometryBaseCatalog.RULE_AVN_CORE_ID }
        val spec = customCase(avnCenterX = -0.20f, rules = listOf(avnOnlyRule))
        // Usable width = width - 0.10. Case pair width = 0.3405 m, pair at 0.65x = 0.221325 m.
        // Nominal pair at 0.65x would be 0.195325 m, so old code chose the pair too eagerly.
        val narrow = state(table(0.32f, 0.35f), spec)
        val narrowPlan = RoomDiagnosisPlanner.plan(spec, narrow, 0.62f, 1.0f)
        assertEquals(RoomPlanViewMode.ISOLATE, narrowPlan.viewMode)
        assertEquals(listOf(PartId.AVIONICS_BAY), narrowPlan.isolatedPartIds)
        assertEquals(1.0f, narrowPlan.plannedScale, 0.001f)

        val wide = state(table(0.33f, 0.35f), spec)
        val widePlan = RoomDiagnosisPlanner.plan(spec, wide, 0.62f, 1.0f)
        assertEquals(RoomPlanViewMode.ISOLATE, widePlan.viewMode)
        assertEquals(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD), widePlan.isolatedPartIds)
        assertEquals(0.65f, widePlan.plannedScale, 0.001f)
    }

    @Test
    fun renderingAndFinalFitUseTheSameCaseCentersAndDimensions() {
        val spec = customCase(avnCenterX = -0.20f, avnSizeX = 0.20f)
        val s = state(table(1.564f, 0.927f), spec).copy(
            isolatedPartIds = listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD)
        )
        val avnBox = s.activeGeometryCase!!.part(PartId.AVIONICS_BAY)
        assertEquals(-0.20f, avnBox.centerMeters.x, 0.0001f)
        assertEquals(0.20f, avnBox.sizeMeters.x, 0.0001f)
        assertEquals(0.20f / 0.141f, PartRenderScalePolicy.localScale(s, PartId.AVIONICS_BAY).x, 0.001f)

        val isolatedSpec = spec.copy(
            parts = spec.parts.filter {
                it.partId == PartId.AVIONICS_BAY || it.partId == PartId.CORE_MANIFOLD
            }
        )
        val exploded = EffectiveGeometry.explodedParts(isolatedSpec, 0f)
        val minX = exploded.minOf { it.centerMeters.x - it.sizeMeters.x * 0.5f }
        val maxX = exploded.maxOf { it.centerMeters.x + it.sizeMeters.x * 0.5f }
        val minZ = exploded.minOf { it.centerMeters.z - it.sizeMeters.z * 0.5f }
        val maxZ = exploded.maxOf { it.centerMeters.z + it.sizeMeters.z * 0.5f }
        val (width, depth) = TableFitPlanner.footprintAt(s, 0f, 1f)
        assertEquals(maxX - minX, width, 0.0005f)
        assertEquals(maxZ - minZ, depth, 0.0005f)

        // Pair recentring must use the case dimensions: case AVN spans [-0.30, -0.10],
        // CORE spans [-0.07, 0.07], so the group centre is -0.115 and CORE lands at +0.115.
        assertEquals(0.115f, s.displayOffsetFor(PartId.CORE_MANIFOLD).x, 0.001f)
        assertEquals(-0.085f, s.displayOffsetFor(PartId.AVIONICS_BAY).x, 0.001f)
    }

    @Test
    fun eachSingleRuleUsesItsOwnCaseBox() {
        val avnOnlyRule = GeometryBaseCatalog.baseRules.first { it.id == GeometryBaseCatalog.RULE_AVN_CORE_ID }
        val avnCase = customCase(avnCenterX = -0.20f, rules = listOf(avnOnlyRule))
        val narrowAvn = state(table(0.25f, 0.30f), avnCase)
        val avnPlan = RoomDiagnosisPlanner.plan(avnCase, narrowAvn, 0.62f, 1.0f)
        assertEquals(RoomPlanViewMode.ISOLATE, avnPlan.viewMode)
        assertEquals(listOf(PartId.AVIONICS_BAY), avnPlan.isolatedPartIds)
        assertEquals(1.0f, avnPlan.plannedScale, 0.001f)

        val lidarRule = GeometryBaseCatalog.baseRules.first { it.id == GeometryBaseCatalog.RULE_OPT_AVN_ID }
        val lidarCase = customCase(lidarSizeX = 0.18f, rules = listOf(lidarRule))
        val narrowLidar = state(table(0.25f, 0.32f), lidarCase)
        val lidarPlan = RoomDiagnosisPlanner.plan(lidarCase, narrowLidar, 0.62f, 1.0f)
        assertEquals(RoomPlanViewMode.ISOLATE, lidarPlan.viewMode)
        assertEquals(listOf(PartId.LIDAR_DOME), lidarPlan.isolatedPartIds)
        // Case LIDAR width 0.18 does not fit 0.15 m usable width at 1x; at 0.65x it does.
        assertEquals(0.65f, lidarPlan.plannedScale, 0.001f)
        assertTrue(TableFitPlanner.footprintAt(lidarCase.let { narrowLidar }, 0f, 1f).first > 0.15f)
    }
}
