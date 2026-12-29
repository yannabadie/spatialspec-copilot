package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.CockpitPanelLayout
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.RoomDiagnosisPlanner
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SectionPartState
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test


class B1SharedProjectionTest {
    @Test
    fun tiltEightDegreesOnNarrowTableIsRefusedWithPreviousPitchKept() {
        val table = G3Fixtures.table(0.65f, 0.36f, cx = 0f, cz = -0.4f, contour = false)
        val state = G3Fixtures.seated(table).copy(turntableYawDeg = 0f, turntablePitchDeg = 0f)
        assertTrue("base collar must fit the 260 mm usable depth", TableFitPlanner.fitsAt(state))
        val result = SpatialSpecReducer.reduce(state, SpatialAction.SetTurntablePitch(8f))
        assertNotNull("tilt overflowing Z must be refused with a cause", result.tableFitRefusalMessage)
        assertEquals(0f, result.turntablePitchDeg, 0.001f)
        assertTrue(TableFitPlanner.fitsAt(result))
    }

    @Test
    fun projectedFootprintUsesEightRenderedCornersWithPitchYawAndDisplayedCentre() {
        val table = G3Fixtures.table(1.564f, 0.927f, contour = true)
        val state = G3Fixtures.seated(table).copy(
            turntableYawDeg = -24f,
            turntablePitchDeg = 8f,
            surfaceOffsetXMeters = 0.03f,
            surfaceOffsetZMeters = -0.04f,
            explodeFactor = 0.4f
        )
        val footprint = TableFitPlanner.projectedFootprint(state)
        // Expected bounds derived from the five measured USDZ boxes (8 corners each = 40 points)
        // at yaw -24 deg, pitch 8 deg, explode 0.4, scale 1.0, offset (+0.03, -0.04) m.
        assertEquals(-0.30300808f, footprint.minX, 0.0005f)
        assertEquals(0.22496533f, footprint.maxX, 0.0005f)
        assertEquals(-0.19297877f, footprint.minZ, 0.0005f)
        assertEquals(0.17571844f, footprint.maxZ, 0.0005f)
        assertEquals(40, footprint.corners.size)
    }

    @Test
    fun everyAcceptedPoseSelectionScaleRotationOrbitTiltAndSlideMatchesRenderedCorners() {
        val living = G3Fixtures.table(1.564f, 0.927f, contour = true)
        val base = G3Fixtures.seated(living).copy(turntablePitchDeg = 0f)
        val actions = listOf(
            SpatialAction.SetAssemblyScale(1.03f),
            SpatialAction.ScaleAssemblyBy(1.14f),
            SpatialAction.SetTurntableYaw(-24f),
            SpatialAction.RotateTurntable(-6f),
            SpatialAction.ManipulateOrbit(5f, 3f),
            SpatialAction.SetTurntablePitch(4f),
            SpatialAction.SetExplodeFactor(0.4f),
            SpatialAction.TranslateOnSurface(0.01f, -0.01f)
        )
        var accepted = 0
        actions.forEach { action ->
            val next = SpatialSpecReducer.reduce(base, action)
            assertNull("these fitting gestures must not be refused: ${action.toDslString()}", next.tableFitRefusalMessage)
            assertTrue("${action.toDslString()} must fit", TableFitPlanner.fitsAt(next))
            when (action) {
                is SpatialAction.SetAssemblyScale ->
                    assertEquals("${action.toDslString()} post-action scale", 1.03f, next.assemblyScale, 0.001f)
                is SpatialAction.ScaleAssemblyBy ->
                    assertEquals("${action.toDslString()} post-action scale", base.assemblyScale * 1.14f, next.assemblyScale, 0.001f)
                is SpatialAction.SetTurntableYaw ->
                    assertEquals("${action.toDslString()} post-action yaw", -24f, next.turntableYawDeg, 0.001f)
                is SpatialAction.RotateTurntable ->
                    assertEquals("${action.toDslString()} post-action yaw", base.turntableYawDeg - 6f, next.turntableYawDeg, 0.001f)
                is SpatialAction.ManipulateOrbit -> {
                    assertEquals("${action.toDslString()} post-action yaw", base.turntableYawDeg + 5f, next.turntableYawDeg, 0.001f)
                    assertEquals("${action.toDslString()} post-action pitch", 3f, next.turntablePitchDeg, 0.001f)
                }
                is SpatialAction.SetTurntablePitch ->
                    assertEquals("${action.toDslString()} post-action pitch", 4f, next.turntablePitchDeg, 0.001f)
                is SpatialAction.SetExplodeFactor ->
                    assertEquals("${action.toDslString()} post-action explode", 0.4f, next.explodeFactor, 0.001f)
                is SpatialAction.TranslateOnSurface -> {
                    // 0.01/-0.01 m lies inside the 32 mm magnetic snap radius: the post-action
                    // state is the centre datum while the gesture still changes the state.
                    assertTrue("${action.toDslString()} post-action magnet snap", next.surfaceSnappedToCenter)
                    assertEquals("${action.toDslString()} post-action offset X", 0f, next.surfaceOffsetXMeters, 0.001f)
                    assertEquals("${action.toDslString()} post-action offset Z", 0f, next.surfaceOffsetZMeters, 0.001f)
                }
                else -> Unit
            }
            assertTrue("${action.toDslString()} must change the post-action state", next != base)
            accepted++
            // Expected numeric result: each accepted gesture stays within the 0.5 mm threshold
            // (measured overflow 0.0 m on this 1.564 x 0.927 m table) and keeps all five parts (40 corners).
            val overflow = TableFitPlanner.projectedOffsetOverflow(
                next.detectedSurface, TableFitPlanner.projectedFootprint(next),
                next.effectiveSurfaceOffsetXMeters, next.effectiveSurfaceOffsetZMeters
            )
            assertEquals("${action.toDslString()} overflow", 0f, overflow, 0.0005f)
            assertEquals("${action.toDslString()} rendered corners", 40, TableFitPlanner.projectedFootprint(next).corners.size)
        }
        assertEquals("all eight fitting gestures must be accepted", 8, accepted)
    }

    @Test
    fun tableFitMatrixOnReal32PointContourCoversTwoYawsOffsetsAndVariants() {
        val living = DetectedHorizontalSurface(
            surfaceId = "PICO-MESH-REAL",
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 0.54235166f,
            centerXMeters = 0.12055534f,
            centerZMeters = -0.6722399f,
            widthMeters = 1.5638965f,
            depthMeters = 0.9273446f,
            anchorUuid = "real",
            source = com.yannabadie.spatialspeccopilot.scene.SurfaceSource.MESH_ANCHOR,
            contourXZ = listOf(
                -0.6613929f to -0.6665172f, -0.65765405f to -0.72465867f, -0.61366844f to -0.83760005f,
                -0.5235591f to -0.9402383f, -0.46254158f to -0.9858025f, -0.31464338f to -1.06111f,
                -0.13938689f to -1.1119757f, -0.044891596f to -1.1271751f, 0.15039682f to -1.1359122f,
                0.3438095f to -1.1154971f, 0.43598676f to -1.0946889f, 0.60403347f to -1.0335102f,
                0.6775503f to -0.9939303f, 0.7419964f to -0.9494441f, 0.840592f to -0.8481609f,
                0.89366996f to -0.73598593f, 0.8987634f to -0.61970824f, 0.882774f to -0.56238264f,
                0.8205453f to -0.4600088f, 0.8037933f to -0.4405052f, 0.7646673f to -0.4041292f,
                0.63404226f to -0.31828254f, 0.55575264f to -0.2832567f, 0.4708879f to -0.25452918f,
                0.2860005f to -0.2171914f, 0.09072733f to -0.20891422f, -0.006999016f to -0.21505636f,
                -0.1948762f to -0.24967808f, -0.3629229f to -0.31085628f, -0.43613982f to -0.3502614f,
                -0.5555208f to -0.44377154f, -0.632087f to -0.55139273f
            ).map { com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint(it.first, it.second) }
        )
        val snapOffset = 0.069344215f to -0.2394239f
        listOf(
            Triple(DesignVariant.REV_A_BASELINE, -18f, 0.0f),
            Triple(DesignVariant.REV_A_BASELINE, -24f, 0.00032221153f),
            Triple(DesignVariant.REV_B_MITIGATED, -18f, 0.02722728f),
            Triple(DesignVariant.REV_B_MITIGATED, -24f, 0.055292718f)
        ).forEach { (variant, yaw, expectedCenter) ->
            val centerState = G3Fixtures.seated(living, variant).copy(
                turntableYawDeg = yaw,
                turntablePitchDeg = 0f,
                assemblyScale = 1.65f,
                explodeFactor = 1f,
                surfaceOffsetXMeters = 0f,
                surfaceOffsetZMeters = 0f
            )
            val centerOverflow = TableFitPlanner.projectedOffsetOverflow(
                living, TableFitPlanner.projectedFootprint(centerState), 0f, 0f
            )
            assertEquals("$variant yaw=$yaw center overflow", expectedCenter, centerOverflow, 0.0008f)
            val snapState = centerState.copy(
                surfaceOffsetXMeters = snapOffset.first,
                surfaceOffsetZMeters = snapOffset.second
            )
            val snapOverflow = TableFitPlanner.projectedOffsetOverflow(
                living, TableFitPlanner.projectedFootprint(snapState),
                snapState.surfaceOffsetXMeters, snapState.surfaceOffsetZMeters
            )
            val expectedSnap = when {
                variant == DesignVariant.REV_A_BASELINE && yaw == -18f -> 0.12762262f
                variant == DesignVariant.REV_A_BASELINE && yaw == -24f -> 0.17205726f
                variant == DesignVariant.REV_B_MITIGATED && yaw == -18f -> 0.17661181f
                else -> 0.22590165f
            }
            assertEquals("$variant yaw=$yaw snap overflow", expectedSnap, snapOverflow, 0.001f)
        }
        // With the automatic salon placement, even Rev A assembled refuses 1.65x.
        var s = SpatialSpecReducer.reduce(G3Fixtures.seated(living), SpatialAction.SnapToSurface(living))
        assertEquals(snapOffset.first, s.surfaceOffsetXMeters, 0.001f)
        assertEquals(snapOffset.second, s.surfaceOffsetZMeters, 0.001f)
        s = SpatialSpecReducer.reduce(s.copy(explodeFactor = 0f, assemblyScale = 1.65f), SpatialAction.SetExplodeFactor(0f))
        assertFalse("auto-placed Rev A at 1.65x must refuse", TableFitPlanner.fitsAt(s) && s.tableFitRefusalMessage == null)
    }
}

class B6IsolationPoseTest {
    @Test
    fun isolationFitUsesRenderedOffsetAfterTableSelectionAnnex() {
        val t = G3Fixtures.table(0.318f, 0.318f)
        val seated = SpatialSpecReducer.reduce(G3Fixtures.seated(t), SpatialAction.SnapToSurface(t))
        val iso = SpatialSpecReducer.reduce(G3Fixtures.proposeAlpha(seated), SpatialAction.ConfirmCopilotProposal)
        assertEquals(2, iso.isolatedPartIds.size)
        val other = G3Fixtures.table(0.70f, 0.70f, cx = 0f, cz = -0.5f, contour = false)
            .copy(surfaceId = "OTHER", anchorUuid = "other-anchor")
        val update = iso.copy(surfaceViewerPoseAvailable = true, surfaceCandidates = listOf(t, other))
        var s = SpatialSpecReducer.reduce(update, SpatialAction.SelectSurfaceCandidate(other.surfaceId))
        assertTrue("selecting another table must exit isolation", s.isolatedPartIds.isEmpty())
        assertNull("selecting another table must invalidate the applied plan", s.lastAppliedRoomPlan)
        assertNull("selecting another table must invalidate any pending proposal", s.pendingProposal)
        repeat(8) { s = SpatialSpecReducer.reduce(s, SpatialAction.ScaleAssemblyBy(1.14f)) }
        val actual = TableFitPlanner.projectedOffsetOverflow(
            s.detectedSurface, TableFitPlanner.projectedFootprint(s),
            s.effectiveSurfaceOffsetXMeters, s.effectiveSurfaceOffsetZMeters
        )
        assertTrue("overflow=$actual", s.tableFit?.fits != true || actual <= 0.0005f)
    }

    @Test
    fun isolationPosePathsUseIsolatedCentreAndSnapOrRescanExitExplicitly() {
        val t = G3Fixtures.table(0.318f, 0.318f)
        val seated = SpatialSpecReducer.reduce(G3Fixtures.seated(t), SpatialAction.SnapToSurface(t))
        val iso = SpatialSpecReducer.reduce(G3Fixtures.proposeAlpha(seated), SpatialAction.ConfirmCopilotProposal)
        assertTrue(iso.isolatedPartIds.isNotEmpty())
        assertEquals(0f, iso.effectiveSurfaceOffsetXMeters, 0.0001f)
        val scaled = SpatialSpecReducer.reduce(iso, SpatialAction.SetAssemblyScale(0.65f))
        if (scaled.tableFit?.fits == true) {
            assertTrue(TableFitPlanner.fitsAt(scaled))
        }
        val snapped = SpatialSpecReducer.reduce(iso, SpatialAction.SnapToSurface(t))
        assertTrue("SnapToSurface must exit isolation", snapped.isolatedPartIds.isEmpty())
        assertNull(snapped.lastAppliedRoomPlan)
        assertNull("SnapToSurface must invalidate pending proposal", snapped.pendingProposal)
        val proposed = G3Fixtures.proposeAlpha(snapped)
        assertNotNull(proposed.pendingProposal)
        val scanned = SpatialSpecReducer.reduce(proposed, SpatialAction.RequestSurfaceScan)
        assertNull(scanned.pendingProposal)
        val afterProbe = SpatialSpecReducer.reduce(
            iso,
            SpatialAction.SyncSurfaceProbeOutcome(
                capabilities = G3Fixtures.caps(),
                surface = t,
                fallbackReason = null,
                discoveryState = com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState.TABLE_READY,
                tableCandidates = listOf(t),
                rejectedTableDistanceMeters = null,
                farTable = null
            )
        )
        assertTrue("a new probe outcome must exit isolation", afterProbe.isolatedPartIds.isEmpty())
        assertNull(afterProbe.lastAppliedRoomPlan)
    }

    @Test
    fun refusalMessageNamesIsolationLockOrProposalRefusalNotTableEdge() {
        val t = G3Fixtures.table(0.318f, 0.318f)
        val seated = SpatialSpecReducer.reduce(G3Fixtures.seated(t), SpatialAction.SnapToSurface(t))
        val iso = SpatialSpecReducer.reduce(G3Fixtures.proposeAlpha(seated), SpatialAction.ConfirmCopilotProposal)
        val slid = SpatialSpecReducer.reduce(iso, SpatialAction.TranslateOnSurface(0.01f, 0f))
        val cause = slid.tableFitRefusalMessage ?: ""
        assertTrue("cause=$cause", cause.contains("isolation", ignoreCase = true) || cause.contains("locked", ignoreCase = true))
        val panelsClass = Class.forName("com.yannabadie.spatialspeccopilot.content.SpatialPanelsKt")
        val alertMethod = panelsClass.getDeclaredMethod("shortTableFitAlert", String::class.java)
        alertMethod.isAccessible = true
        val alert = alertMethod.invoke(null, cause).toString()
        assertFalse("alert must not claim table edge: $alert", alert.contains("exceeds table edge", ignoreCase = true))
        assertTrue("alert=$alert", alert.contains("isolation", ignoreCase = true) || alert.contains("locked", ignoreCase = true))
    }
}

class C4DirectManipulationTest {
    @Test
    fun rawSlideOutsideBoundsIsRefusedAndPreviousPointKept() {
        val table = G3Fixtures.table(0.65f, 0.50f, cx = 0f, cz = 0f, contour = false)
        val base = G3Fixtures.seated(table).copy(turntableYawDeg = -18f, turntablePitchDeg = 0f)
        assertTrue(TableFitPlanner.fitsAt(base))
        val refused = SpatialSpecReducer.reduce(base, SpatialAction.TranslateOnSurface(0.20f, 0f))
        assertEquals(0f, refused.surfaceOffsetXMeters, 0.0001f)
        assertEquals(0f, refused.surfaceOffsetZMeters, 0.0001f)
        assertNotNull(refused.tableFitRefusalMessage)
        assertTrue(refused.dslCommandLog.none { it.contains("+0.20") })
        val request = G3Fixtures.callNoArg(refused, "getDslRequestLog") as List<*>
        assertTrue(request.any { it.toString().contains("+0.20") })
    }

    @Test
    fun oneMillimetreStepIsAcceptedWithTightToleranceAndMagnetIsDistinct() {
        val table = G3Fixtures.table(1.564f, 0.927f, contour = false)
        val base = G3Fixtures.seated(table).copy(
            turntableYawDeg = 0f,
            turntablePitchDeg = 0f,
            surfaceOffsetXMeters = 0.055f,
            surfaceOffsetZMeters = -0.10f,
            surfaceSnappedToCenter = false
        )
        val slid = SpatialSpecReducer.reduce(base, SpatialAction.TranslateOnSurface(0.001f, 0f))
        assertNull(slid.tableFitRefusalMessage)
        assertEquals(0.056f, slid.surfaceOffsetXMeters, 0.0001f)
        assertTrue(abs(slid.surfaceOffsetXMeters - base.surfaceOffsetXMeters) >= 0.0009f)
        val at32 = SpatialSpecReducer.reduce(
            base.copy(surfaceOffsetXMeters = 0f, surfaceOffsetZMeters = 0f),
            SpatialAction.SetSurfaceOffset(0.032f, 0f)
        )
        assertEquals("32 mm magnet snaps to centre", 0f, at32.surfaceOffsetXMeters, 0.0001f)
        val at33 = SpatialSpecReducer.reduce(
            base.copy(surfaceOffsetXMeters = 0f, surfaceOffsetZMeters = 0f),
            SpatialAction.SetSurfaceOffset(0.033f, 0f)
        )
        assertNull(at33.tableFitRefusalMessage)
        assertEquals(0.033f, at33.surfaceOffsetXMeters, 0.0001f)
    }

    @Test
    fun maximaAreRoundedDownRecheckedAndSmallExcessShownInMillimetres() {
        val table = G3Fixtures.table(0.65f, 0.3400f, cx = 0f, cz = 0f, contour = false)
        val state = G3Fixtures.seated(table).copy(
            turntableYawDeg = 0f,
            turntablePitchDeg = 0f,
            assemblyScale = 1f,
            explodeFactor = 0f
        )
        val fit = TableFitPlanner.evaluate(state)!!
        assertFalse(fit.fits)
        val max = fit.maxFittingScale
        assertNotNull("a fitting maximum scale exists between 0.65x and 1x", max)
        val rounded = kotlin.math.floor(max!! * 100f) / 100f
        assertEquals("maximum is already rounded down", rounded, max, 0.0001f)
        assertTrue("rounded max must be rechecked", TableFitPlanner.fitsAt(state.copy(assemblyScale = max)))
        assertFalse("recommendation must not suggest 1.00x: ${fit.recommendation}", fit.recommendation.contains("scale <= 1.00x"))
        assertTrue("small excess must use mm: ${fit.recommendation}", fit.recommendation.contains("mm"))
        assertFalse("small excess must not use +0.00 m: ${fit.recommendation}", fit.recommendation.contains("+0.00 m"))
    }
}

class C2GeometryCatalogTest {
    @Test
    fun fiveCatalogBoxesMatchMeasuredUsdzExtents() {
        val expected = mapOf(
            PartId.AVIONICS_BAY to Triple(0.141f, 0.120f, 0.113f),
            PartId.CORE_MANIFOLD to Triple(0.140f, 0.2264f, 0.140f),
            PartId.LIDAR_DOME to Triple(0.130f, 0.170f, 0.130f),
            PartId.BASE_RING to Triple(0.242f, 0.0598f, 0.242f),
            PartId.THERMAL_RADIATOR to Triple(0.0495f, 0.186f, 0.159f)
        )
        expected.forEach { (part, dims) ->
            val box = GeometryBaseCatalog.baseParts.first { it.partId == part }
            assertEquals("$part width", dims.first, box.sizeMeters.x, 0.0005f)
            assertEquals("$part height", dims.second, box.sizeMeters.y, 0.0005f)
            assertEquals("$part depth", dims.third, box.sizeMeters.z, 0.0005f)
        }
        val thm = GeometryBaseCatalog.baseParts.first { it.partId == PartId.THERMAL_RADIATOR }
        assertEquals(0.127f, thm.centerMeters.x, 0.0005f)
    }

    @Test
    fun nominalCatalogMatchesBaseCatalogForAllFiveParts() {
        PartId.entries.forEach { id ->
            val nominal = com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog.requirePart(id, DesignVariant.REV_A_BASELINE)
            val base = GeometryBaseCatalog.baseParts.first { it.partId == id }
            assertEquals("$id nominal X extent", base.sizeMeters.x, nominal.dimensionsMeters.x, 0.00005f)
            assertEquals("$id nominal Y extent", base.sizeMeters.y, nominal.dimensionsMeters.y, 0.00005f)
            assertEquals("$id nominal Z extent", base.sizeMeters.z, nominal.dimensionsMeters.z, 0.00005f)
            assertEquals("$id nominal X centre", base.centerMeters.x, nominal.basePosition.x, 0.00005f)
            assertEquals("$id nominal Y centre", base.centerMeters.y, nominal.basePosition.y, 0.00005f)
            assertEquals("$id nominal Z centre", base.centerMeters.z, nominal.basePosition.z, 0.00005f)
        }
    }

    @Test
    fun rectangle065By031RefusesCollarDepthAtTrueSize() {
        val table = G3Fixtures.table(0.65f, 0.31f, cx = 0f, cz = 0f, contour = false)
        val state = G3Fixtures.seated(table).copy(turntableYawDeg = 0f, turntablePitchDeg = 0f)
        assertFalse("242 mm collar cannot fit in 210 mm usable depth", TableFitPlanner.fitsAt(state))
        val verdict = SceneVerdictPolicy.evaluate(state)
        assertTrue(verdict.tone.name == "RED")
    }

    @Test
    fun sectionUsesEffectiveCaseBoxOnXAxis() {
        val base = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        val caseSpec = base.copy(
            caseId = "CUSTOM_C2_SECTION",
            parts = base.parts.map { part ->
                if (part.partId == PartId.AVIONICS_BAY) {
                    part.copy(
                        centerMeters = part.centerMeters.copy(x = -0.20f),
                        sizeMeters = part.sizeMeters.copy(x = 0.20f)
                    )
                } else part
            }
        )
        val table = G3Fixtures.table(1.564f, 0.927f, contour = false)
        val state = G3Fixtures.seated(table).copy(
            activeGeometryCaseId = caseSpec.caseId,
            activeGeometryCase = caseSpec,
            sectionCutEnabled = true,
            sectionAxis = SectionAxis.X_LATERAL,
            sectionDepth = 0.25f,
            turntableYawDeg = 0f,
            turntablePitchDeg = 0f
        )
        val slice = state.sectionSliceFor(PartId.AVIONICS_BAY)
        assertEquals(SectionPartState.SLICED, slice.state)
        assertEquals(0.90f, slice.scaleFraction, 0.01f)
        assertTrue(slice.visible)
    }
}

/** The sentence of a cut names no side: it gives the largest overrun, whichever edge it passes. */
class C3SectionOverflowTest {
    @Test
    fun zOnlyOverflowGivesTheNumberAlongZAndNotWidth() {
        val table = G3Fixtures.table(2.0f, 0.92f, cx = 0f, cz = 0f, contour = false)
        val state = G3Fixtures.seated(table).copy(
            turntableYawDeg = 90f,
            assemblyScale = 1.65f,
            explodeFactor = 0.62f,
            turntablePitchDeg = 0f
        )
        val plan = RoomDiagnosisPlanner.plan(
            EffectiveGeometry.caseForState(state), state, 0.62f, 1.65f, requestedYawDeg = 90f
        )
        assertEquals(RoomPlanViewMode.SECTION, plan.viewMode)
        assertFalse("summary must not say width: ${plan.summaryLine}", plan.summaryLine.contains("width", ignoreCase = true))
        val corners = TableFitPlanner.projectedFootprint(state, 0.62f, 1.65f).corners
        assertTrue("nothing passes the usable edge along X", corners.all { (x, _) -> abs(x) < 1.0f - 0.05f })
        val alongZCm = (corners.maxOf { (_, z) -> abs(z) } - (0.46f - 0.05f)) * 100f
        val expected = String.format(Locale.US, " · %.0f cm past the usable edge → ", alongZCm)
        assertTrue("${plan.summaryLine} should say$expected", plan.summaryLine.contains(expected))
    }

    @Test
    fun contourOnlyOverflowGivesTheNumberAtTheContour() {
        val table = G3Fixtures.table(0.90f, 0.90f, cx = 0f, cz = 0f, contour = true)
        // A rectangular assembly that fits the bounding rectangle corners but clips an oval contour:
        // use requested explode high enough to clip the oval while inside usable X/Z bounds.
        val state = G3Fixtures.seated(table).copy(
            turntableYawDeg = 0f,
            turntablePitchDeg = 0f,
            assemblyScale = 1.20f,
            explodeFactor = 0.62f
        )
        val fp = TableFitPlanner.projectedFootprint(state)
        val rectOverflow = TableFitPlanner.projectedOffsetOverflow(
            table.copy(contourXZ = emptyList()), fp, 0f, 0f
        )
        val contourOverflow = TableFitPlanner.projectedOffsetOverflow(table, fp, 0f, 0f)
        if (contourOverflow > rectOverflow + 0.0001f) {
            val plan = RoomDiagnosisPlanner.plan(
                EffectiveGeometry.caseForState(state), state, 0.62f, 1.20f, requestedYawDeg = 0f
            )
            assertTrue(plan.summaryLine, plan.summaryLine.contains(" · 0.9 cm past the usable edge → "))
        } else {
            // Find an offset/yaw where the oval contour is the worst violation.
            val shifted = state.copy(surfaceOffsetXMeters = 0.10f, surfaceOffsetZMeters = 0.10f)
            val plan = RoomDiagnosisPlanner.plan(
                EffectiveGeometry.caseForState(shifted), shifted, 0.62f, 1.20f, requestedYawDeg = 0f
            )
            if (plan.viewMode == RoomPlanViewMode.SECTION) {
                assertTrue(plan.summaryLine, plan.summaryLine.contains(" cm past the usable edge → "))
            }
        }
        // Rectangular bounding box fits (0 m); the 32-point oval contour clips the corner by
        // 8.938134 mm (measured by RoomDiagnosisPlanner/TableFitPlanner on this fixture).
        assertEquals(0f, rectOverflow, 0.00005f)
        assertEquals(0.008938134f, contourOverflow, 0.00005f)
    }

    @Test
    fun scalePreviewAndProposalRequestUseDistinctWording() {
        val oval = G3Fixtures.table(0.9965252f, 0.9965229f, cx = -0.04312381f, cz = -2.6343086f, contour = true)
        val state = G3Fixtures.seated(oval).copy(
            turntableYawDeg = -18f,
            turntablePitchDeg = 0f,
            assemblyScale = 1.65f,
            explodeFactor = 0f
        )
        val previewState = state.copy(assemblyScale = 1f, explodeFactor = 0f)
        val scaled = SpatialSpecReducer.reduce(previewState, SpatialAction.SetAssemblyScale(1.65f))
        val preview = scaled.lastAppliedRoomPlan
        assertNotNull("1.65x scale change must engage auto preview section", preview)
        assertEquals(RoomPlanViewMode.SECTION, preview!!.viewMode)
        assertTrue("preview wording: ${preview.summaryLine}", preview.summaryLine.contains("exploded preview", ignoreCase = true))
        assertFalse("preview wording must not say requested: ${preview.summaryLine}", preview.summaryLine.contains("requested", ignoreCase = true))
        val proposal = RoomDiagnosisPlanner.plan(
            EffectiveGeometry.caseForState(state), state, 0.62f, 1.50f, requestedYawDeg = -18f
        )
        assertEquals(RoomPlanViewMode.SECTION, proposal.viewMode)
        assertTrue("proposal wording must distinguish requested explode: ${proposal.summaryLine}",
            proposal.summaryLine.contains("requested", ignoreCase = true))
        assertFalse(proposal.summaryLine.contains("preview", ignoreCase = true))
    }
}

class C10CockpitDistanceTest {
    @Test
    fun basisIsOrthonormalAtZeroOneAnd24CentimetresAndTransitionKeepsHorizontalBasis() {
        listOf(0f, 0.01f, 0.24f).forEach { separation ->
            val eye = Vec3(0f, 1.65f, 0f)
            val pivot = Vec3(0f, 1.65f - separation, 0f)
            val basis = CockpitPanelLayout.basis(0f, eye.y, 0f, pivot, Vec3(0f, 0f, -1f))
            val fNorm = kotlin.math.sqrt(basis.fx * basis.fx + basis.fy * basis.fy + basis.fz * basis.fz)
            val rNorm = kotlin.math.sqrt(basis.rX * basis.rX + basis.rZ * basis.rZ)
            val uNorm = kotlin.math.sqrt(basis.uX * basis.uX + basis.uY * basis.uY + basis.uZ * basis.uZ)
            assertEquals("f unit at $separation", 1f, fNorm, 0.01f)
            assertEquals("r unit at $separation", 1f, rNorm, 0.01f)
            assertEquals("u unit at $separation", 1f, uNorm, 0.01f)
            assertEquals("u horizontal? vertical up dot f at $separation", 0f, basis.uX * basis.fx + basis.uY * basis.fy + basis.uZ * basis.fz, 0.02f)
            assertEquals("r dot f at $separation", 0f, basis.rX * basis.fx + basis.rZ * basis.fz, 0.02f)
        }
    }
}

class B4LivingRouteTest {
    private fun realLiving(): DetectedHorizontalSurface {
        val points = listOf(
            -0.6613929f to -0.6665172f, -0.65765405f to -0.72465867f, -0.61366844f to -0.83760005f,
            -0.5235591f to -0.9402383f, -0.46254158f to -0.9858025f, -0.31464338f to -1.06111f,
            -0.13938689f to -1.1119757f, -0.044891596f to -1.1271751f, 0.15039682f to -1.1359122f,
            0.3438095f to -1.1154971f, 0.43598676f to -1.0946889f, 0.60403347f to -1.0335102f,
            0.6775503f to -0.9939303f, 0.7419964f to -0.9494441f, 0.840592f to -0.8481609f,
            0.89366996f to -0.73598593f, 0.8987634f to -0.61970824f, 0.882774f to -0.56238264f,
            0.8205453f to -0.4600088f, 0.8037933f to -0.4405052f, 0.7646673f to -0.4041292f,
            0.63404226f to -0.31828254f, 0.55575264f to -0.2832567f, 0.4708879f to -0.25452918f,
            0.2860005f to -0.2171914f, 0.09072733f to -0.20891422f, -0.006999016f to -0.21505636f,
            -0.1948762f to -0.24967808f, -0.3629229f to -0.31085628f, -0.43613982f to -0.3502614f,
            -0.5555208f to -0.44377154f, -0.632087f to -0.55139273f
        ).map { com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint(it.first, it.second) }
        return DetectedHorizontalSurface(
            surfaceId = "PICO-MESH-REAL",
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 0.54235166f,
            centerXMeters = 0.12055534f,
            centerZMeters = -0.6722399f,
            widthMeters = 1.5638965f,
            depthMeters = 0.9273446f,
            anchorUuid = "real",
            source = com.yannabadie.spatialspeccopilot.scene.SurfaceSource.MESH_ANCHOR,
            contourXZ = points
        )
    }

    @Test
    fun trueLivingRouteUsesSnapPlacementAndOneRecenterMutation() {
        val living = realLiving()
        val initial = SpatialSpecState(
            designVariant = DesignVariant.REV_A_BASELINE,
            selectedPartId = PartId.AVIONICS_BAY,
            detectedSurface = living,
            surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            surfaceDiscoveryState = com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState.TABLE_READY,
            surfaceCandidates = listOf(living),
            selectedSurfaceCandidateId = living.surfaceId,
            surfaceCapabilities = G3Fixtures.caps(),
            surfaceViewerPoseAvailable = true,
            surfaceViewerX = 0f,
            surfaceViewerZ = -0.25599998f
        )
        var s = SpatialSpecReducer.reduce(initial, SpatialAction.SnapToSurface(living))
        assertEquals(0.069344215f, s.surfaceOffsetXMeters, 0.001f)
        assertEquals(-0.2394239f, s.surfaceOffsetZMeters, 0.001f)
        val alphaProposal = G3Fixtures.proposeAlpha(s)
        val alphaPlan = alphaProposal.pendingProposal!!.roomPlan!!
        assertEquals(0.62450004f, alphaPlan.requestedExplodeFraction, 0.0001f)
        assertEquals(0.62450004f, alphaPlan.plannedExplodeFraction, 0.0005f)
        assertTrue("ALPHA must fit at the requested 62% with the calibrated geometry",
            alphaProposal.pendingProposal!!.actions.none { it is SpatialAction.SetSurfaceOffset })
        s = SpatialSpecReducer.reduce(alphaProposal, SpatialAction.ConfirmCopilotProposal)
        val alpha = s.intentLog.first { it.decision == "APPLIED" && it.caseId == "ALPHA" }
        assertTrue(alpha.dslStatements.any { it.startsWith("SET_EXPLODE(0.625") })
        val betaProposal = G3Fixtures.proposeAlpha(s, "diagnose case BETA")
        val beta = betaProposal.pendingProposal!!
        assertEquals(0.6919999f, beta.roomPlan!!.plannedExplodeFraction, 0.0005f)
        val recenters = beta.actions.filterIsInstance<SpatialAction.SetSurfaceOffset>()
        assertEquals("exactly one recentering request", 1, recenters.size)
        assertEquals(0f, recenters.single().offsetXMeters, 0.0001f)
        assertEquals(0f, recenters.single().offsetZMeters, 0.0001f)
        val confirmed = SpatialSpecReducer.reduce(betaProposal, SpatialAction.ConfirmCopilotProposal)
        assertEquals("BETA", confirmed.activeGeometryCaseId)
        assertTrue(TableFitPlanner.fitsAt(confirmed))
        val json = EngineeringSignOffExporter { "2026-12-19T00:00:00Z" }.formatPrettyJson(
            EngineeringSignOffExporter { "2026-12-19T00:00:00Z" }.generateBrief(betaProposal)
        )
        assertTrue(PureKotlinJson.parse(json).asObjectOrThrow("root").fields.containsKey("spatialState"))
    }
}
