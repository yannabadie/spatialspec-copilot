package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.*
import com.yannabadie.spatialspeccopilot.copilot.*
import com.yannabadie.spatialspeccopilot.scene.*
import org.junit.Test
import org.junit.Assert.*

class Review3 {
    private fun red(s:SpatialSpecState,a:SpatialAction)=SpatialSpecReducer.reduce(s,a)
    private fun ask(s:SpatialSpecState,p:String)=OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(s,p))
    private fun exec(s:SpatialSpecState,p:String)=red(s,ask(s,p).toExecutableAction())
    private val living get()=G4Fixtures.livingSeated()
    private val bedroom get()=G4Fixtures.bedroomSeated()
    private fun museum():SpatialSpecState {
        val t=G3Fixtures.table(0.9965252f,0.9965229f,cx=-0.04312381f,cz=-2.6343086f,contour=true,id="PICO-MESH-MUSEUM")
        return red(G3Fixtures.seated(t).copy(surfaceViewerX=0f,surfaceViewerZ=-0.256f),SpatialAction.SnapToSurface(t))
    }
    @Test fun coverageAndUnannouncedOverflows() {
        val classes=SpatialAction::class.java.declaredClasses.filter{SpatialAction::class.java.isAssignableFrom(it)}.toSet()
        val errors=mutableListOf<String>()
        val states=G4Fixtures.propertyStates()
        for ((key,s) in states) {
            val cases=G4Fixtures.representativeActions(s)
            val actual=cases.map{it.action.javaClass}.toSet()
            println("P $key n="+cases.size+" unique="+actual.size+" classes="+classes.size+" missing="+(classes-actual)+" grouped="+cases.groupingBy{it.placement}.eachCount()+" "+G4Fixtures.describe(s))
            assertEquals(classes,actual)
            for (spec in cases) {
                val a=spec.action
                assertEquals(spec.placement.name,SpatialActionClassifier.placementRule(a).name)
                val n=red(s,a)
                if (n.surfacePlacementMode==SurfacePlacementMode.DEVICE_SPATIAL_SURFACE && n.detectedSurface.isDetected && G4Fixtures.overflow(n)>0.0005f && n.tableFitRefusalMessage==null)
                    errors += "$key "+a.javaClass.simpleName+" "+G4Fixtures.overflow(n)
            }
        }
        println("P errors $errors")
        assertTrue(errors.toString(),errors.isEmpty())
    }
    @Test fun floatingSlidesMustNotSeatOutsideTable() {
        val floating=red(bedroom,SpatialAction.FloatInStage)
        val bad=listOf(SpatialAction.TranslateOnSurface(0.01f,0f),SpatialAction.SetSurfaceOffset(0.01f,0f)).map{
            val after=red(floating,it)
            println("FLOAT "+it.toDslString()+" "+after.surfacePlacementMode+" "+G4Fixtures.describe(after)+" mutations="+after.dslCommandLog.drop(floating.dslCommandLog.size))
            after
        }.filter{it.surfacePlacementMode==SurfacePlacementMode.DEVICE_SPATIAL_SURFACE && !TableFitPlanner.fitsAt(it) && it.tableFitRefusalMessage==null}
        assertEquals(0,bad.size)
    }
    @Test fun replacedProposalGetsItsOwnDecision() {
        val a=G3Fixtures.proposeAlpha(living)
        val b=G3Fixtures.proposeAlpha(a,"diagnose case BETA")
        val n=red(b,SpatialAction.ConfirmCopilotProposal)
        println("REPLACE "+a.pendingProposal!!.intentId+" -> "+b.pendingProposal!!.intentId+" traces="+n.intentLog.map{it.intentId to it.decision})
        assertTrue(n.intentLog.any{it.intentId==a.pendingProposal!!.intentId && it.decision=="REFUSED"})
    }
    @Test fun staleVariantCannotBeInstalledAfterComputation() {
        val from=living
        val proposal=ask(from,"diagnose case ALPHA").toProposalAction()!!
        val revB=red(from,SpatialAction.ToggleDesignVariant)
        assertNotEquals(from.designVariant,revB.designVariant)
        val pending=red(revB,proposal)
        val confirmed=red(pending,SpatialAction.ConfirmCopilotProposal)
        println("VARIANT contextsEqual="+(ProposalContext.from(from)==ProposalContext.from(revB))+" pending="+pending.pendingProposal?.caseId+" resulting variant="+confirmed.designVariant+" decision="+confirmed.intentLog.firstOrNull()?.decision)
        assertTrue(pending.pendingProposal==null && pending.intentLog.first().decision=="REFUSED")
    }
    @Test fun confirmedActionMustBeClassifiedAsChangingGeometry() {
        val a=G3Fixtures.proposeAlpha(living)
        val action=SpatialAction.ConfirmCopilotProposal
        val b=red(a,action)
        assertFalse(G4Fixtures.sameGeometry(a,b))
        assertNotEquals(SpatialPlacementRule.OTHER,SpatialActionClassifier.placementRule(action))
    }
    @Test fun snapPlanMustRecordSurfaceChange() {
        val f=red(living,SpatialAction.FloatInStage)
        val a=exec(f,"snap to surface")
        assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,a.surfacePlacementMode)
        println("SNAP "+a.intentLog.first().dslStatements+" delta="+a.dslCommandLog.drop(f.dslCommandLog.size))
        assertTrue(a.intentLog.first().dslStatements.any{it.startsWith("SNAP_TO_SURFACE")})
    }
    @Test fun floatPlanMustRecordSurfaceChange() {
        val a=exec(living,"float in stage")
        assertEquals(SurfacePlacementMode.FLOATING_STAGE,a.surfacePlacementMode)
        println("FLOAT PLAN "+a.intentLog.first().dslStatements)
        assertTrue(a.intentLog.first().dslStatements.any{it.startsWith("FLOAT_IN_STAGE")})
    }
    @Test fun toggleMustRecordSurfaceChange() {
        val s=living
        val n=red(s,SpatialAction.ToggleSurfacePlacement)
        assertEquals(SurfacePlacementMode.FLOATING_STAGE,n.surfacePlacementMode)
        val delta=n.dslCommandLog.drop(s.dslCommandLog.size)
        println("TOGGLE $delta")
        assertTrue(delta.any{it.startsWith("FLOAT_IN_STAGE")})
    }
    @Test fun scalePlanMustKeepAutomaticSectionLikeScaleButton() {
        val s=museum()
        val direct=red(s,SpatialAction.SetAssemblyScale(1.65f))
        val plan=exec(s,"scale to 1.65")
        println("AUTO direct="+SceneVerdictPolicy.evaluate(direct)+" plan="+SceneVerdictPolicy.evaluate(plan)+" "+G4Fixtures.describe(plan)+" "+plan.copilotHeadline)
        assertTrue(direct.sectionCutEnabled && plan.sectionCutEnabled)
        assertEquals(SceneVerdictPolicy.evaluate(direct),SceneVerdictPolicy.evaluate(plan))
    }
    @Test fun scaleAndExplodeMustNotAdvertiseSuppressedStep() {
        val s=museum()
        val n=exec(s,"scale to 1.65 and explode 75%")
        println("MIXED "+n.copilotHeadline+" actual="+n.explodeFactor+" "+n.intentLog.first().dslStatements+" "+SceneVerdictPolicy.evaluate(n))
        assertFalse(n.copilotHeadline.contains("Explode 75%") && n.explodeFactor!=0.75f)
    }
    @Test fun explicitCloseRecordsRealReason() {
        for(p in listOf("diagnose case ALPHA","diagnose case ALPHA target +5 mm")) {
            val s=G3Fixtures.proposeAlpha(living,p)
            val n=red(s,SpatialAction.DismissCopilotProposal)
            val d=n.intentLog.first()
            println("CLOSE "+s.pendingProposal!!.status+" -> "+d.decision)
            assertEquals(if(p.contains("target")) "INFEASIBLE" else "DISMISSED",d.decision)
            assertEquals(s.pendingProposal!!.intentId,d.intentId)
            assertTrue(d.dslStatements.isEmpty() && n.dslCommandLog==s.dslCommandLog)
        }
    }
    @Test fun viewChangeCannotResurrectOldPlan() {
        val a=G3Fixtures.confirmProposal(bedroom)
        val b=red(a,SpatialAction.FocusTightestClearance)
        println("FOCUS "+G4Fixtures.describe(b)+" stored="+b.lastAppliedRoomPlan?.viewMode+" active="+b.activeRoomPlan?.viewMode)
        if (!G4Fixtures.sameGeometry(a,b)) assertNull(b.lastAppliedRoomPlan?.viewMode)
    }
    @Test fun freeTextAndButtonHaveSameSnapResult() {
        val f=red(bedroom,SpatialAction.FloatInStage)
        val n=exec(f,"snap to surface")
        val d=red(f,SpatialAction.SnapToSurface())
        println("BED SNAP "+n.intentLog.first().decision+" "+G4Fixtures.describe(n))
        assertTrue(G4Fixtures.sameGeometry(n,d))
        assertEquals(d.tableFitRefusalMessage,n.tableFitRefusalMessage)
    }
}
