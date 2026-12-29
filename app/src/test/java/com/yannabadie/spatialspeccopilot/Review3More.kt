package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.*
import com.yannabadie.spatialspeccopilot.copilot.*
import com.yannabadie.spatialspeccopilot.scene.*
import org.junit.Test
import org.junit.Assert.*

class Review3More {
    private fun red(s:SpatialSpecState,a:SpatialAction)=SpatialSpecReducer.reduce(s,a)
    private fun ask(s:SpatialSpecState,p:String)=OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(s,p))
    private val living get()=G4Fixtures.livingSeated()
    private val bedroom get()=G4Fixtures.bedroomSeated()
    @Test fun anEmptyResetCannotBeAnAppliedMutation() {
        val once=red(living,SpatialAction.ResetWorkspace)
        val twice=red(once,SpatialAction.ResetWorkspace)
        assertTrue(G4Fixtures.sameGeometry(once,twice))
        println("RESET "+once.dslCommandLog+" -> "+twice.dslCommandLog+" events="+twice.dslEventLog)
        assertEquals(once.dslCommandLog,twice.dslCommandLog)
    }
    @Test fun resetPreservesRequestsAndEvents() {
        val p=G3Fixtures.proposeAlpha(living)
        val f=red(p,SpatialAction.ResetWorkspace)
        println("RESET requests "+p.dslRequestLog+" -> "+f.dslRequestLog+" events="+p.dslEventLog+" -> "+f.dslEventLog)
        assertTrue(f.dslRequestLog.containsAll(p.dslRequestLog) && f.dslEventLog.containsAll(p.dslEventLog))
    }
    @Test fun jurorExportCannotIncreaseTheMutationCount() {
        val a=G3Fixtures.confirmProposal(living)
        val b=G3Fixtures.confirmProposal(a,"diagnose case BETA")
        val i=G3Fixtures.proposeAlpha(b,"diagnose case ALPHA target +5 mm")
        println("SCREEN 09 status="+i.pendingProposal!!.status+" roomRefused="+i.pendingProposal!!.roomPlan?.refused+" plan="+i.pendingProposal!!.roomPlan?.summaryLine)
        val c=red(i,SpatialAction.DismissCopilotProposal)
        val e=red(c,SpatialAction.RequestSignOffExport)
        println("EXPORT "+c.dslCommandLog.size+" -> "+e.lastSignOffBrief!!.appliedMutations.size+" tail="+e.dslCommandLog.last()+" event="+e.dslEventLog.last())
        assertEquals(c.dslCommandLog,e.lastSignOffBrief!!.appliedMutations)
    }
    @Test fun staleExportCannotEraseMoreRecentEdits() {
        val s=living
        val brief=EngineeringSignOffExporter().generateBrief(s)
        val moved=red(s,SpatialAction.SetTurntableYaw(-26f))
        val e=red(moved,SpatialAction.CompleteSignOffExport(brief))
        println("OLD BRIEF "+moved.dslCommandLog+" -> "+e.dslCommandLog+" yaw="+e.turntableYawDeg)
        assertEquals(moved.dslCommandLog,e.dslCommandLog)
    }
    @Test fun invalidReplacementCannotEraseExistingProposalWithoutTrace() {
        val old=ask(living,"diagnose case BETA").toProposalAction()!!
        val a=G3Fixtures.proposeAlpha(red(living,SpatialAction.SetTurntableYaw(-22f)))
        val n=red(a,old)
        println("STALE REPLACE "+a.pendingProposal!!.caseId+" pending="+n.pendingProposal?.caseId+" traces="+n.intentLog.map{it.intentId to it.decision})
        assertTrue(n.pendingProposal==a.pendingProposal || n.intentLog.any {it.intentId==a.pendingProposal!!.intentId})
    }
    @Test fun sameSurfaceReselectionMustLogAnOffsetChange() {
        val s=red(living,SpatialAction.SetSurfaceOffset(0f,0f))
        val n=red(s,SpatialAction.SelectSurfaceCandidate(s.detectedSurface.surfaceId))
        println("RESEAT "+s.surfaceOffsetXMeters+" -> "+n.surfaceOffsetXMeters+" delta="+n.dslCommandLog.drop(s.dslCommandLog.size))
        assertTrue(s.surfaceOffsetXMeters!=n.surfaceOffsetXMeters)
        assertTrue(n.dslCommandLog.size>s.dslCommandLog.size)
    }
    @Test fun seatingMessageAfterRejectedGestureAndViewerUpdate() {
        val s=red(bedroom,SpatialAction.SetAssemblyScale(1.65f))
        val n=red(s,SpatialAction.UpdateViewerPose(0.01f,-0.256f,true))
        println("REJECT+VIEWER "+G4Fixtures.describe(n))
        assertFalse(TableFitPlanner.fitsAt(n))
        assertEquals("SURFACE FIT REFUSED · the displayed view overflows the detected TABLE.",n.tableFitRefusalMessage)
    }
    @Test fun planMustNotBypassRawDestinationGuard() {
        val table=G3Fixtures.table(0.65f,0.50f, cx=0f,cz=0f,contour=false)
        val s=red(G3Fixtures.seated(table).copy(surfaceViewerPoseAvailable=false),SpatialAction.SnapToSurface(table))
        val step=SpatialAction.SetSurfaceOffset(0.2f,0f)
        val d=red(s,step)
        val p=ask(s,"snap to surface").toExecutableAction().copy(steps=listOf(step),userPrompt="move",headline="move")
        val n=red(s,p)
        println("SLIDE raw=0.2 direct="+d.surfaceOffsetXMeters+" refusal="+d.tableFitRefusalMessage+" plan="+n.surfaceOffsetXMeters+" decision="+n.intentLog.first().decision)
        assertNotNull(d.tableFitRefusalMessage)
        assertEquals("REFUSED",n.intentLog.first().decision)
    }
    @Test fun accumulatedFineMotionCannotDisappear() {
        val s=living
        var n=s
        repeat(10){ n=red(n,SpatialAction.ManuallyMoveAvionics(0.0004f,0f)) }
        println("SMALL MOVE x="+n.manualAvionicsOffsetXMeters+" delta="+n.dslCommandLog.drop(s.dslCommandLog.size))
        assertEquals(0.004f,n.manualAvionicsOffsetXMeters,0.00001f)
        assertTrue(n.dslCommandLog.size>s.dslCommandLog.size)
    }
    @Test fun noSilentLossForJInputs() {
        val errors=mutableListOf<String>()
        for((label,s) in G4Fixtures.propertyStates()){
            for(prompt in listOf("diagnose case ALPHA","diagnose case BETA","diagnose case ALPHA target +5 mm")){
                val a=G3Fixtures.proposeAlpha(s,prompt)
                val p=a.pendingProposal!!
                val seq=a.intentLog.firstOrNull()?.sequence?:0
                for(spec in G4Fixtures.representativeActions(a)){
                    val n=red(a,spec.action)
                    if(n.pendingProposal!==p && !n.intentLog.any{it.sequence>seq && it.intentId==p.intentId && it.decision in listOf("APPLIED","REFUSED","INFEASIBLE","DISMISSED")}) {
                        errors += "$label $prompt "+spec.action.javaClass.simpleName
                    }
                }
            }
        }
        println("J 1344 invalid="+errors.size+" groups="+errors.groupingBy{it.substringAfterLast(" ")}.eachCount())
        assertTrue(errors.toString(),errors.isEmpty())
    }
    @Test fun reductionsAreAcceptedAndWorseningIsRefused() {
        var decreases=0;var increases=0
        val errors=mutableListOf<String>()
        for(s in listOf(bedroom,G4Fixtures.propertyStates().last().second)) {
            val old=G4Fixtures.overflow(s)
            for(i in 0..50) {
                val x=0.65f+i*0.02f
                val raw=s.copy(assemblyScale=x)
                val n=red(s,SpatialAction.SetAssemblyScale(x))
                if(G4Fixtures.overflow(raw)<old-0.00001f) {
                    decreases++
                    if(kotlin.math.abs(n.assemblyScale-x)>0.00001f) errors+="refused decrease "+x
                } else if(G4Fixtures.overflow(raw)>old+0.00001f) {
                    increases++
                    if (!G4Fixtures.sameGeometry(s,n) || n.tableFitRefusalMessage.isNullOrBlank()) errors+="accepted increase "+x
                }
            }
        }
        println("D5 scale reductions=$decreases increases=$increases errors=$errors")
        assertTrue(errors.isEmpty())
    }

    @Test fun failedWriteCannotClaimExport() {
        val s=living
        val file=java.io.File.createTempFile("proof","regular")
        try {
            val exporter=EngineeringSignOffExporter()
            val engine=object:com.yannabadie.spatialspeccopilot.audio.SpatialSoundEngine {
                override val activeBackendName="TEST"
                var cues=0
                override fun startAmbientLoop(gain:Float){}
                override fun pauseAmbientLoop(){}
                override fun stopAmbientLoop(){}
                override fun playSpatialSfx(cue:com.yannabadie.spatialspeccopilot.audio.SpatialAudioCue,worldPosition:Vec3,gain:Float){cues++}
                override fun stopAllSfx(){}
                override fun release(){}
            }
            val audio=com.yannabadie.spatialspeccopilot.audio.SpatialAudioController(engine=engine)
            val before=red(s,SpatialAction.RequestSignOffExport)
            val requestCue=audio.onActionApplied(s,before,SpatialAction.RequestSignOffExport)
            println("REQUEST cue="+requestCue+" cues="+engine.cues)
            assertNull("E8: RequestSignOffExport must not play any cue before disk write",requestCue)
            assertEquals("E8: RequestSignOffExport must not reach the audio engine",0,engine.cues)
            val validBrief=before.lastSignOffBrief!!
            // Production handler with the real exporter: the regular file is deliberately not a directory.
            val dispatch=SignOffExportDispatchHandler.handle(before){ st -> exporter.exportToFilesDir(st,file) }
            assertFalse("failed write must not produce a success dispatch",dispatch.succeeded)
            assertTrue(dispatch.action is SpatialAction.FailSignOffExport)
            val n=red(before,dispatch.action)
            val cue=audio.onActionApplied(before,n,dispatch.action)
            println("WRITE action="+dispatch.action.toDslString()+" headline="+n.copilotHeadline+" event="+n.dslEventLog.last()+" cue="+cue)
            assertFalse(n.copilotHeadline.contains("Exported"))
            assertEquals(before.dslCommandLog,n.dslCommandLog)
            assertTrue(n.dslCommandLog.none{it.contains("EXPORT_SIGNOFF")})
            assertEquals(validBrief,n.lastSignOffBrief)
            assertTrue(n.dslEventLog.last().startsWith("EXPORT_SIGNOFF_FAILED"))
            assertEquals(null,cue)
            assertEquals(0,engine.cues)
        } finally {file.delete()}
    }
    @Test fun selectionCountAndOneRealRecenter() {
        var s=living
        repeat(12){s=red(s,AvionicsGrabPolicy.stepAvionicsX(-1))}
        var count=0
        repeat(140){
            val n=red(s, SpatialAction.SelectPart(if(it%2==0) PartId.AVIONICS_BAY else PartId.CORE_MANIFOLD))
            if(s.selectedPartId!=n.selectedPartId)++count
            s=n
        }
        println("ALTERNATE changes=$count size="+s.dslCommandLog.size)
        assertEquals(128,s.dslCommandLog.size)
        val a=G3Fixtures.confirmProposal(living)
        val b=G3Fixtures.confirmProposal(a,"diagnose case BETA")
        assertEquals(-24f,a.turntableYawDeg,0.001f)
        assertEquals(-32f,b.turntableYawDeg,0.001f)
        assertEquals(1,b.dslCommandLog.count{it.startsWith("SET_SURFACE_OFFSET(")})
    }
}
