package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfaceProbeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sign-off file keeps what a person asked for. What the headset reports by itself is no request: every step of the head was written in
 * it, `VIEWER_POSE(0.431, -1.262, true)`, up to 128 lines, and these lines pushed the real requests out.
 */
class WhatTheFileKeepsTest {
    private fun SpatialSpecState.then(vararg actions: SpatialAction) = actions.fold(this) { state, action -> SpatialSpecReducer.reduce(state, action) }
    private val exporter = EngineeringSignOffExporter { "2026-12-26T12:00:00Z" }
    private fun file(state: SpatialSpecState) = exporter.formatPrettyJson(exporter.generateBrief(state))

    private val living = G4Fixtures.realLiving()
    private val far = AiTestFixtures.table(width = 0.341f, depth = 0.342f, cx = -3.32f, cz = -0.70f, id = "BEDROOM")
    private fun searched(table: Boolean) = SpatialAction.SyncSurfaceProbeOutcome(
        capabilities = G4Fixtures.livingSeated().surfaceCapabilities!!,
        surface = SceneSurfaceCatalog.referenceFallbackTabletop,
        fallbackReason = if (table) "TABLE_TOO_FAR" else "NO_ANCHORS_FROM_RUNTIME",
        discoveryState = if (table) SurfaceDiscoveryState.TABLE_TOO_FAR else SurfaceDiscoveryState.FLOOR_ONLY,
        rejectedTableDistanceMeters = if (table) 3.395f else null,
        farTable = if (table) far else null
    )

    /** Seated, on the way to a table that is too far, and without any table. */
    private val places = mapOf(
        "seated" to G4Fixtures.livingSeated(),
        "a table too far" to SpatialSpecState().then(SpatialAction.UpdateViewerPose(0f, 0f), searched(table = true)),
        "no table" to SpatialSpecState().then(SpatialAction.UpdateViewerPose(0f, 0f), searched(table = false))
    )

    @Test
    fun aHeadThatMovesWritesNothingInTheFile() {
        // More steps than the file holds lines, never close enough to the far table to seat the model.
        val walk = (1..200).map { n -> SpatialAction.UpdateViewerPose(0.0137f * n, 0.4f - 0.0071f * n, true, 1.5f * n) }.toTypedArray()
        for ((name, start) in places) {
            val asked = start.then(SpatialAction.SetExplodeFactor(0.35f), SpatialAction.SetTurntableYaw(-24f))
            val walked = asked.then(*walk)
            val requests = file(walked).substringAfter("\"requests\": [").substringBefore("]")
            assertTrue("$name: the first request is still there: ${requests.take(120)}", "\"SET_EXPLODE(0.35)\"" in requests)
            assertFalse("$name: ${Regex("VIEWER_POSE[^\"]*").find(file(walked))?.value}", "VIEWER_POSE" in file(walked))
            // The badge says how far a table out of reach is from here: the file tells where one is by that number only, and never the way.
            val back = walked.then(SpatialAction.UpdateViewerPose(0f, 0f, poseAvailable = false), SpatialAction.UpdateViewerPose(0f, 0f))
            assertEquals("$name: the same file, once back", file(asked), file(back))
            if (asked.surfaceFarTable == null) assertEquals("$name: the same file, wherever the head goes", file(asked), file(walked))
        }
    }

    @Test
    fun whatTheHeadsetReportsIsNoRequest() {
        val reports = listOf(
            SpatialAction.UpdateViewerPose(0.431f, -1.262f), SpatialAction.UpdateViewerPose(0.431f, -1.262f, poseAvailable = false),
            SpatialAction.SyncDetectedSurface(living), searched(table = true), searched(table = false),
            SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.GRANTED), SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.DENIED),
            SpatialAction.SurfaceLost, SpatialAction.SurfacePermissionLost
        )
        val asks = listOf(
            SpatialAction.RequestSurfaceScan, SpatialAction.SnapToSurface(), SpatialAction.FloatInStage, SpatialAction.ToggleSurfacePlacement,
            SpatialAction.SelectSurfaceCandidate(living.surfaceId), SpatialAction.SetSurfaceProbeConfig(SurfaceProbeConfig.BOTH)
        )
        for ((name, start) in places) {
            for (report in reports) {
                val after = start.then(report)
                assertEquals("$name: ${report.toDslString()}", start.dslRequestLog, after.dslRequestLog)
                // How many surfaces the room has is nobody's request either.
                assertFalse("$name: ${report.toDslString()}", Regex("(planes|meshes)=\\d").containsMatchIn(file(after)))
            }
            for (ask in asks) assertEquals("$name: ${ask.toDslString()}", start.dslRequestLog + ask.toDslString(), start.then(ask).dslRequestLog)
        }
    }
}
