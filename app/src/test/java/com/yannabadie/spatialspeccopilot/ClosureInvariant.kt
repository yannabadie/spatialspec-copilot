package com.yannabadie.spatialspeccopilot
import com.yannabadie.spatialspeccopilot.model.*
import com.yannabadie.spatialspeccopilot.scene.*
import com.yannabadie.spatialspeccopilot.copilot.*
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*
class ClosureInvariant {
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
    fun bedroom()=apply(propose(seat(table(.318f,.318f))))
    @Test fun salonRoute() {
       val l=living()
       val a=apply(propose(l))
       val p=propose(a,name="BETA")
       val b=apply(p)
       // C2 recalibration: collar/radiator boxes changed; requested 62% now fits ALPHA
       // (planned 0.62450004 -> 62%), BETA still 69% after recentring.
       assertEquals(62,a.explodePercent)
       assertEquals(69,b.explodePercent)
       assertTrue(TableFitPlanner.fitsAt(a) && TableFitPlanner.fitsAt(b))
       assertEquals(0f,b.surfaceOffsetXMeters,.0001f)
       assertEquals(0f,b.surfaceOffsetZMeters,.0001f)
       val ex=EngineeringSignOffExporter()
       val before=ex.generateBrief(p)
       val after=ex.generateBrief(b)
       assertEquals(62,before.spatialState.explodePercent)
       assertEquals(69,after.spatialState.explodePercent)
       assertEquals(69,(before.roomPlanPending!!.plannedExplodeFraction*100).roundToInt())
       assertEquals(62,(before.roomPlanApplied!!.plannedExplodeFraction*100).roundToInt())
       assertNull(after.roomPlanPending)
       assertEquals(1,after.appliedMutations.count{it.startsWith("SET_SURFACE_OFFSET(")})
       assertEquals("4/5 PASS (1 WARN)",after.complianceStatus)
       println("A: "+a.liveClearances+" depth="+a.sectionDepth+" B: "+b.liveClearances+" depth="+b.sectionDepth)
    }
    @Test fun bedDirectLock() {
       val iso=bedroom()
       for(a in listOf(SpatialAction.TranslateOnSurface(.2f,0f),SpatialAction.SetSurfaceOffset(.2f,0f))) {
          val s=red(iso,a)
          assertTrue(s.tableFitRefusalMessage.orEmpty().contains("LOCKED"))
          assertEquals(iso.effectivePivotMeters,s.effectivePivotMeters)
          assertEquals(iso.dslCommandLog,s.dslCommandLog)
          assertEquals(iso.activeRoomPlan,s.activeRoomPlan)
       }
    }
    @Test fun lockedAfterReseat() {
       val t=table(.45f,.45f,contour=false).copy(surfaceId="OTHER",anchorUuid="different")
       val r=red(bedroom().copy(surfaceViewerPoseAvailable=true),SpatialAction.SnapToSurface(t))
       val s=red(r, SpatialAction.SetAssemblyScale(1f))
       val actual=TableFitPlanner.projectedOffsetOverflow(t,TableFitPlanner.projectedFootprint(s),s.surfaceOffsetXMeters,s.surfaceOffsetZMeters)
       assertTrue("expected true fit not overflow "+actual, !TableFitPlanner.fitsAt(s) || actual<=.0005f)
    }
    @Test fun sectionDoesNotClaimInvisibleParts() {
       val s=red(bedroom(),SpatialAction.SetSectionCut(true,SectionAxis.X_LATERAL,0f))
       val shown=PartId.entries.any{s.isPartVisible(it) && s.sectionSliceFor(it).visible}
       assertTrue(shown || !SceneVerdictPolicy.evaluate(s).primary.contains("showing"))
    }
    @Test fun activePlanCannotContradictFitAfterYaw() {
       val a=apply(propose(living()))
       val s=red(a, SpatialAction.RotateTurntable(-30f))
       assertTrue(TableFitPlanner.fitsAt(s) || EngineeringSignOffExporter().generateBrief(s).roomPlanApplied?.fits!=true)
    }
    @Test fun pitchProjectsHeightIntoDepth() {
       val s=red(seat(table(.65f,.34f,contour=false)),SpatialAction.SetTurntableYaw(0f))
       val r=red(s, SpatialAction.ManipulateOrbit(0f,8f))
       val k=Math.toRadians(r.turntablePitchDeg.toDouble())
       val far=(-.1*cos(k)-.1825*sin(k)).toFloat()
       assertTrue(far>=-.1205f || !TableFitPlanner.fitsAt(r))
    }
    @Test fun staleFloatingResultOnNewTable() {
       val dst=seat(table(.318f,.318f))
       val s=apply(propose(SpatialSpecState(),dst))
       assertFalse(s.intentLog.any{it.decision=="APPLIED"})
    }
    @Test fun deniedAfterRequest() {
       val src=living().copy(surfacePermissionState=SurfacePermissionState.GRANTED)
       val dst=red(src,SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.DENIED))
       val s=apply(propose(src,dst))
       assertFalse(s.intentLog.any{it.decision=="APPLIED"})
    }
    @Test fun staleAvailablePlanOnDifferentTableIsRejected() {
       val src=living()
       val dst=seat(table(.318f,.318f))
       val s=apply(propose(src,dst))
       assertEquals("REFUSED",s.intentLog.first().decision)
       assertEquals(dst.dslCommandLog,s.dslCommandLog)
       assertEquals(dst.activeGeometryCaseId,s.activeGeometryCaseId)
    }
    @Test fun noFalseCommand() {
       val b=apply(propose(living()))
       val noop=red(b,SpatialAction.SelectSurfaceCandidate("missing"))
       assertEquals(b.dslCommandLog,noop.dslCommandLog)
    }
    @Test fun pendingCaseIdentity() {
       val p=propose(apply(propose(living())),name="BETA")
       val ex=EngineeringSignOffExporter()
       val json=ex.formatPrettyJson(ex.generateBrief(p))
       assertTrue(json.contains("BETA"))
    }
    @Test fun sectionCustomSize() {
       val src=EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
       val c=src.copy(parts=src.parts.map{p->if(p.partId==PartId.AVIONICS_BAY) p.copy(centerMeters=p.centerMeters.copy(x=-.2f),sizeMeters=p.sizeMeters.copy(x=.20f)) else p})
       val slice=living().copy(activeGeometryCase=c,sectionAxis=SectionAxis.X_LATERAL,sectionDepth=.25f,sectionCutEnabled=true)
       assertEquals(.90f,slice.sectionSliceFor(PartId.AVIONICS_BAY).scaleFraction,.001f)
    }
    @Test fun nearPivotUpVectorHasUnitLength() {
       val b=CockpitPanelLayout.basis(0f,1.65f,0f,Vec3(0f,1.64f,0f))
       assertEquals(1f,sqrt(b.uX*b.uX+b.uY*b.uY+b.uZ*b.uZ),.001f)
    }
    @Test fun exceedingBoundsKeepsOffset(){
       val s=seat(table(.70f,.40f,contour=false))
       val v=red(s,SpatialAction.TranslateOnSurface(.2f,0f))
       assertEquals(s.surfaceOffsetXMeters,v.surfaceOffsetXMeters,.0005f)
    }
    @Test fun maxAdviceFits(){
       val s=living().copy(explodeFactor=1f,assemblyScale=1.65f)
       val f=TableFitPlanner.evaluate(s)!!
       val suggested=String.format(java.util.Locale.US,"%.2f",f.maxFittingScale).toFloat()
       println("suggestion="+suggested+" raw="+f.maxFittingScale+" at suggested="+TableFitPlanner.evaluate(s.copy(assemblyScale=suggested)))
       assertTrue(TableFitPlanner.fitsAt(s.copy(assemblyScale=suggested)))
    }
    @Test fun depthIsNotWidth(){
       val s=seat(table(2f,.92f,contour=false)).copy(turntableYawDeg=90f)
       val p=RoomDiagnosisPlanner.plan(EffectiveGeometry.caseForState(s),s,.62f,1.65f)
       assertFalse(p.summaryLine.contains("over usable width"))
    }
    @Test fun liveValuesAndLimits(){
       val l=living()
       var v=l
       repeat(12){v=red(v,AvionicsGrabPolicy.stepAvionicsX(-1))}
       println("twelve steps final offset "+v.manualAvionicsOffsetXMeters+" gap "+v.liveClearances)
       assertEquals(-.012f,v.manualAvionicsOffsetXMeters,.0001f)
       repeat(140){ v=red(v, SpatialAction.SelectPart(if (it % 2 == 0) PartId.AVIONICS_BAY else PartId.CORE_MANIFOLD)) }
       val e=EngineeringSignOffExporter().generateBrief(v)
       assertEquals(128,e.appliedMutations.size)
       val p=apply(propose(l,name="CUSTOM avn_dx_mm=-120 opt_y_mm=190"))
       println("Custom="+p.activeGeometryCaseId+" "+p.liveClearances+" depth="+p.sectionDepth+" request="+p.activeRoomPlan?.requestedExplodeFraction)
       var intents=l
       repeat(8){intents=apply(propose(intents))}
       assertEquals(6,EngineeringSignOffExporter().generateBrief(intents).copilotIntentLog.size)
    }
}
