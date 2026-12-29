package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class ExportSplitRegressionTest {
    private fun table(width: Float, depth: Float) = DetectedHorizontalSurface(
        surfaceId = "PICO-MESH-C5",
        mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        semanticLabel = "TABLE",
        elevationYMeters = 0.542f,
        centerXMeters = 0f,
        centerZMeters = 0f,
        widthMeters = width,
        depthMeters = depth,
        anchorUuid = "c5-anchor",
        source = SurfaceSource.MESH_ANCHOR
    )

    private fun seated(width: Float, depth: Float) = SpatialSpecState(
        designVariant = DesignVariant.REV_A_BASELINE,
        detectedSurface = table(width, depth),
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
        surfaceCandidates = listOf(table(width, depth)),
        selectedSurfaceCandidateId = "PICO-MESH-C5"
    )

    @Test
    fun exportBeforeAndAfterConfirmationSeparatesAppliedPendingAndLogsMutationsOnce() {
        val client = OfflineGeometryCopilotClient()
        val base = seated(0.75f, 0.60f)
        val response = client.evaluate(SpatialCopilotRequest.fromState(base, "diagnose case ALPHA"))
        val proposal = response.computedProposal!!
        val plan = proposal.roomPlan!!
        val proposed = SpatialSpecReducer.reduce(
            base,
            SpatialAction.ProposeCopilotPlan(proposal, response.caseSpec!!, response.caseOverrides)
        )
        val exporter = EngineeringSignOffExporter { "2026-12-18T21:00:00Z" }
        val before = exporter.generateBrief(proposed)
        val beforeJson = exporter.formatPrettyJson(before)
        val beforeRoot = PureKotlinJson.parse(beforeJson).asObjectOrThrow("root")
        val beforeRoomPlan = beforeRoot.requireObject("roomPlan")
        assertTrue("pending plan must be under pending", beforeRoomPlan.fields["applied"] is PureKotlinJson.JsonNull)
        val pendingObj = beforeRoomPlan.fields["pending"] as? PureKotlinJson.JsonObject
        assertNotNull("pending plan must be serialized before confirmation", pendingObj)
        assertEquals(62, pendingObj!!.requireFiniteFloat("requestedExplodePercent").toInt())
        // Active measurements stay on the currently applied state, not on the pending plan.
        assertEquals(0, before.spatialState.explodePercent)
        assertFalse(beforeJson.contains("\"dslStatements\""))

        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        val after = exporter.generateBrief(confirmed)
        val afterJson = exporter.formatPrettyJson(after)
        val afterRoot = PureKotlinJson.parse(afterJson).asObjectOrThrow("root")
        val afterRoomPlan = afterRoot.requireObject("roomPlan")
        assertTrue("no pending plan after confirmation", afterRoomPlan.fields["pending"] is PureKotlinJson.JsonNull)
        val appliedObj = afterRoomPlan.fields["applied"] as? PureKotlinJson.JsonObject
        assertNotNull("applied plan must be serialized after confirmation", appliedObj)
        assertEquals(plan.plannedExplodeFraction * 100f, appliedObj!!.requireFiniteFloat("plannedExplodePercent"), 0.5f)
        assertEquals(plan.plannedScale, after.spatialState.assemblyScale, 0.001f)
        assertEquals((plan.plannedExplodeFraction * 100f).roundToInt(), after.spatialState.explodePercent)

        // Direct scale/explode mutations applied at confirmation must be in the DSL sequence once.
        val setExplodeCount = after.dslCommandLog.count { it.startsWith("SET_EXPLODE(") }
        assertEquals("SET_EXPLODE must be logged exactly once at confirmation", 1, setExplodeCount)
        if (plan.changedScale) {
            val setScaleCount = after.dslCommandLog.count { it.startsWith("SET_SCALE(") }
            assertEquals("SET_SCALE must be logged exactly once at confirmation", 1, setScaleCount)
        }
        val dslLog = afterRoot.requireObject("dslLog")
        val mutations = dslLog.requireArray("appliedMutations")
        assertEquals(after.dslCommandLog.size, mutations.size)
        val retention = dslLog.requireObject("retention")
        assertEquals(128f, retention.requireFiniteFloat("commands"))
        assertEquals(6f, retention.requireFiniteFloat("copilotIntents"))
        assertFalse("copilot plans must not duplicate applied mutations", afterJson.contains("\"dslStatements\""))
    }
}
