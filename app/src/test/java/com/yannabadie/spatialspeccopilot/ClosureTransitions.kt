package com.yannabadie.spatialspeccopilot
import com.yannabadie.spatialspeccopilot.model.*
import com.yannabadie.spatialspeccopilot.scene.*
import com.yannabadie.spatialspeccopilot.copilot.*
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*
class ClosureTransitions {
    private fun contourFor(cx: Float, cz: Float, rx: Float, rz: Float): List<SurfaceContourPoint> =
        (0 until 32).map { index ->
            val angle = (index.toDouble() / 32.0) * Math.PI * 2.0
            SurfaceContourPoint(
                cx + (kotlin.math.cos(angle) * rx).toFloat(),
                cz + (kotlin.math.sin(angle) * rz).toFloat()
            )
        }

    private fun table(
        width: Float = 1.564f,
        depth: Float = 0.927f,
        cx: Float = 0.12f,
        cz: Float = -0.416f,
        contour: Boolean = true
    ) = DetectedHorizontalSurface(
        surfaceId = "PICO-MESH-REGRESSION",
        mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        semanticLabel = "TABLE",
        elevationYMeters = 0.542f,
        centerXMeters = cx,
        centerZMeters = cz,
        widthMeters = width,
        depthMeters = depth,
        anchorUuid = "regression-table-anchor",
        source = SurfaceSource.MESH_ANCHOR,
        contourXZ = if (contour) contourFor(cx, cz, width * 0.5f, depth * 0.5f) else emptyList()
    )

    private fun caps(emulator: Boolean = true) = SceneRuntimeCapabilities(
        isSpatialPlatform = true,
        isSpatialEmulator = emulator,
        hasSpatialDataPermission = true,
        planeTrackingState = "RUNNING",
        meshTrackingState = "RUNNING",
        eyeTrackingSupport = "WITHOUT_PERMISSION",
        handTrackingSupport = "WITHOUT_PERMISSION",
        hmdTrackingSupport = "SUPPORTED",
        detectedNativePlanes = 97,
        detectedNativeMeshes = 69,
        discoveryState = SurfaceDiscoveryState.TABLE_READY,
        tableAnchorsDetected = 1,
        nearestTableDistanceMeters = 0.43f
    )

    private fun seatedState(
        table: DetectedHorizontalSurface = table(),
        variant: DesignVariant = DesignVariant.REV_A_BASELINE
    ) = SpatialSpecState(
        designVariant = variant,
        detectedSurface = table,
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
        surfaceCandidates = listOf(table),
        selectedSurfaceCandidateId = table.surfaceId,
        surfaceCapabilities = caps()
    )
    fun living():SpatialSpecState {
        val realContour = listOf(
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
        ).map { (x, z) -> SurfaceContourPoint(x, z) }
        val living = table(width = 1.5638965f, depth = 0.9273446f, cx = 0.12055534f, cz = -0.6722399f, contour = false)
            .copy(
                surfaceId = "PICO-MESH-LIVING-REAL",
                contourXZ = realContour
            )
        val state = seatedState(table = living).copy(
            surfaceOffsetXMeters = 0.071f,
            surfaceOffsetZMeters = -0.245f,
            surfaceSnappedToCenter = false,
            surfaceAutoPlaced = true,
            surfaceViewerPoseAvailable = true,
            surfaceViewerX = 0f,
            surfaceViewerZ = -0.256f
        )
        return red(state.copy(surfaceViewerZ=-0.25599998f), SpatialAction.SnapToSurface(living))
    }
    fun red(st: SpatialSpecState, action: SpatialAction) = SpatialSpecReducer.reduce(st,action)
    fun propose(src: SpatialSpecState, dst: SpatialSpecState = src, name: String="ALPHA"): SpatialSpecState {
        val res = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(src,"diagnose case " + name))
        return red(dst,SpatialAction.ProposeCopilotPlan(res.computedProposal!!, res.caseSpec!!, res.caseOverrides))
    }
    fun apply(s: SpatialSpecState) = red(s, SpatialAction.ConfirmCopilotProposal)
    fun snap(s: SpatialSpecState) = "yaw="+s.turntableYawDeg+" pitch="+s.turntablePitchDeg+" offset="+s.surfaceOffsetXMeters+","+s.surfaceOffsetZMeters+" scale="+s.assemblyScale+" expl="+s.explodeFactor+" fit="+ TableFitPlanner.fitsAt(s)+" plan="+s.activeRoomPlan?.summaryLine+" dec="+s.intentLog.firstOrNull()?.decision+" verdict="+SceneVerdictPolicy.evaluate(s).primary
    fun isolated() = apply(propose(seatedState(table(0.318f,0.318f))))
    fun seat(t: DetectedHorizontalSurface) = red(SpatialSpecState(surfacePermissionState=SurfacePermissionState.GRANTED),SpatialAction.SnapToSurface(t))
    @Test fun noRace() {
       val t=table(.318f,.318f,0.106350854f,-1.6289785f)
       val seated=red(seatedState(t).copy(surfaceViewerPoseAvailable=true, surfaceViewerZ=-.25599998f,surfacePermissionState=SurfacePermissionState.GRANTED),SpatialAction.SnapToSurface(t))
       val f=red(seated, SpatialAction.FloatInStage)
       val p=propose(f)
       val r=red(p,SpatialAction.SelectSurfaceCandidate(t.surfaceId))
       val c=apply(r)
       println("f="+snap(f)+" proposed="+p.pendingProposal?.roomPlan)
       println("selected="+snap(r)+" preservedPending="+(r.pendingProposal==p.pendingProposal))
       println("confirmed="+snap(c)+" activeCase="+c.activeGeometryCaseId+" dsl="+c.dslCommandLog+" intent="+c.intentLog.first().dslStatements)
       assertTrue(!r.isSurfaceLocked || r.pendingProposal==null)
    }
    @Test fun pendingForWrongTable() {
       val s=living()
       val t=table(.318f,.318f)
       val p=propose(s)
       val updated=red(p,SpatialAction.SyncDetectedSurface(t))
       val cancel=apply(updated)
       println("pending invalidated "+(updated.pendingProposal==null)+" confirm ignored="+(cancel==updated)+" intent="+cancel.intentLog.size)
       assertEquals(updated,cancel)
    }
    @Test fun unseenAppliedMutations() {
       val st=seat(table(.70f,.40f,contour=false))
       val offset=red(st,SpatialAction.TranslateOnSurface(.055f,0f))
       val r=red(offset,SpatialAction.TranslateOnSurface(.001f,0f))
       val ex=EngineeringSignOffExporter()
       val out=ex.generateBrief(r)
       println("offset actual="+out.spatialState.surfaceOffsetXMeters+" dsl="+out.appliedMutations)
       assertFalse(out.appliedMutations.last().startsWith("SLIDE_SURFACE(+0.00, +0.00)"))
    }
    @Test fun noToggleAtNewLimit() {
       val t=table(.318f,.318f)
       val iso=apply(propose(seat(t)))
       val candidate=table(.60f,.60f,0f,-.5f,false).copy(surfaceId="OTHER",anchorUuid="different")
       val s=iso.copy(surfaceViewerPoseAvailable=true,surfaceCandidates=listOf(t,candidate))
       var r=red(s, SpatialAction.SelectSurfaceCandidate(candidate.surfaceId))
       repeat(6) {r=red(r, SpatialAction.ScaleAssemblyBy(1.14f))}
       val fp=TableFitPlanner.projectedFootprint(r)
       println("new table "+snap(r)+" minZ="+fp.minZ+" world offset "+(r.surfaceOffsetZMeters+fp.minZ))
       assertTrue(!r.tableFit!!.fits || r.surfaceOffsetZMeters + fp.minZ >= -.30f)
    }
}
