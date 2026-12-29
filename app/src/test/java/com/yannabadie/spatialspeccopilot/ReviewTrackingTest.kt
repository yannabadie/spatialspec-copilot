package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.scene.AnchorPresenceResult
import com.yannabadie.spatialspeccopilot.scene.AnchorPresenceState
import com.yannabadie.spatialspeccopilot.scene.AnchorTrackingBackend
import com.yannabadie.spatialspeccopilot.scene.AnchorTrackingOwnership
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import com.yannabadie.spatialspeccopilot.scene.TrackingStopReport
import com.yannabadie.spatialspeccopilot.scene.runAnchorPresenceWatch
import com.yannabadie.spatialspeccopilot.scene.verifyAnchorPresenceCore
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Manager ownership is recorded under the verification lock before any suspension, released in
 * a non-cancellable finally block, and only successful stops are reported as stopped managers=.
 */
class ReviewTrackingTest {
    private class FakeManager(val name: String) {
        var state = "INITIALIZED"
        var starts = 0
        var stops = 0
        var throwOnStop = false
        val loaded = CompletableDeferred<Unit>()
        var anchors: List<String> = emptyList()
        fun start() { starts++; state = "RUNNING" }
        fun stop() { stops++; if (throwOnStop) error("stop failed"); state = "INITIALIZED" }
    }

    private class FakeBackend {
        val mesh = FakeManager("mesh")
        val plane = FakeManager("plane")
        val backend = object : AnchorTrackingBackend {
            override fun isRunning(managerName: String): Boolean =
                manager(managerName).state == "RUNNING"
            override fun start(managerName: String) = manager(managerName).start()
            override suspend fun loadAnchorIds(managerName: String): List<String> {
                val mgr = manager(managerName)
                mgr.loaded.complete(Unit)
                return mgr.anchors
            }
            override fun stop(managerName: String) = manager(managerName).stop()
            override fun subscribeAnchorUpdates(
                managerName: String,
                uuid: String,
                found: AtomicBoolean,
                removed: AtomicBoolean
            ): (() -> Unit)? = { }
        }
        fun manager(name: String): FakeManager = if (name == "mesh") mesh else plane
    }

    private class Harness(val source: SurfaceSource) {
        val backend = FakeBackend()
        val ownership = AnchorTrackingOwnership()
        val logs = mutableListOf<String>()
        var lastReport: TrackingStopReport? = null
        val key = "surface=SURFACE-03|source=${source.name}|anchor=11111111-2222-3333-4444-555555555555"
        val uuid = "11111111-2222-3333-4444-555555555555"

        fun verify(): suspend () -> AnchorPresenceResult = {
            verifyAnchorPresenceCore(
                backend = backend.backend,
                ownership = ownership,
                effectKey = key,
                anchorUuid = uuid,
                source = source,
                permissionGranted = { true },
                clockMs = { System.currentTimeMillis() }
            )
        }

        fun launchWatch(scope: kotlinx.coroutines.CoroutineScope): kotlinx.coroutines.Job {
            return scope.launch {
                runAnchorPresenceWatch(
                    effectKey = key,
                    ownership = ownership,
                    stop = { name -> backend.manager(name).stop() },
                    verify = verify(),
                    cadenceMs = 40L,
                    clockMs = { System.currentTimeMillis() },
                    onPresence = { presence ->
                        logs += "ANCHOR_PRESENCE present=${presence.present} verificationOk=${presence.verificationOk} state=${presence.state.name} origin=${presence.origin}"
                        if (presence.startedTrackingManagers.isNotEmpty()) {
                            logs += "ANCHOR_PRESENCE_TRACKING started managers=${presence.startedTrackingManagers.sorted().joinToString(",")}"
                        }
                    },
                    onHold = { presence -> logs += "ANCHOR_PRESENCE_HOLD origin=${presence.origin}" },
                    onAbsent = { logs += "ANCHOR_PRESENCE_ABSENT" },
                    onStopped = { report ->
                        lastReport = report
                        logs += "ANCHOR_PRESENCE_TRACKING stopped managers=${report.stopped.sorted().joinToString(",")}"
                        if (report.failed.isNotEmpty()) {
                            logs += "ANCHOR_PRESENCE_TRACKING stop failed managers=${report.failed.sorted().joinToString(",")}"
                        }
                    }
                )
            }
        }
    }

    private fun kotlinx.coroutines.CoroutineScope.launchWatch(h: Harness) = h.launchWatch(this)

    private fun managerFor(h: Harness): FakeManager =
        if (h.source == SurfaceSource.MESH_ANCHOR) h.backend.mesh else h.backend.plane

    private fun otherManagerFor(h: Harness): FakeManager =
        if (h.source == SurfaceSource.MESH_ANCHOR) h.backend.plane else h.backend.mesh

    @Test
    fun cancelDuringFirstCheck() = runBlocking {
        for (source in listOf(SurfaceSource.MESH_ANCHOR, SurfaceSource.PLANE_ANCHOR)) {
            val h = Harness(source)
            val job = launchWatch(h)
            withTimeout(2500) { managerFor(h).loaded.await() }
            job.cancelAndJoin()
            val mgr = managerFor(h)
            val other = otherManagerFor(h)
            val name = managerFor(h).name
            println("cancel source=$source starts=${mgr.starts} stops=${mgr.stops} otherStarts=${other.starts} logs=${h.logs}")
            assertEquals("${mgr.name} must have started once", 1, mgr.starts)
            assertEquals("${mgr.name} must have been stopped by the finally", 1, mgr.stops)
            assertEquals("other manager must not start", 0, other.starts)
            assertEquals("other manager must not stop", 0, other.stops)
            assertTrue("stopped line must claim $name", h.logs.any { it == "ANCHOR_PRESENCE_TRACKING stopped managers=$name" })
            assertTrue("ownership must be released", h.ownership.ownersOf(h.key).isEmpty())
            assertEquals("INITIALIZED", mgr.state)
        }
    }

    @Test
    fun stopFailureMustNotClaimSuccess() = runBlocking {
        for (source in listOf(SurfaceSource.MESH_ANCHOR, SurfaceSource.PLANE_ANCHOR)) {
            val h = Harness(source)
            val mgr = managerFor(h)
            mgr.anchors = listOf(h.uuid)
            mgr.throwOnStop = true
            val job = launchWatch(h)
            withTimeout(2500) { while (h.logs.none { it.contains("present=true") }) delay(5) }
            job.cancelAndJoin()
            println("stopFailure source=$source state=${mgr.state} stops=${mgr.stops} logs=${h.logs}")
            assertEquals("RUNNING", mgr.state)
            assertFalse(
                "stopped managers=${mgr.name} must not be logged when stop failed",
                h.logs.any { it.contains("stopped managers=${mgr.name}") }
            )
            assertTrue(
                "failure must be journaled explicitly",
                h.logs.any { it.contains("stop failed managers=${mgr.name}") }
            )
            assertEquals(listOf(mgr.name), h.lastReport?.failed)
            assertEquals(emptyList<String>(), h.lastReport?.stopped)
        }
    }

    @Test
    fun priorManagerNeverStopped() = runBlocking {
        for (source in listOf(SurfaceSource.MESH_ANCHOR, SurfaceSource.PLANE_ANCHOR)) {
            val h = Harness(source)
            val mgr = managerFor(h)
            val other = otherManagerFor(h)
            mgr.state = "RUNNING"
            mgr.anchors = listOf(h.uuid)
            val job = launchWatch(h)
            withTimeout(2500) { while (h.logs.none { it.contains("present=true") }) delay(5) }
            job.cancelAndJoin()
            println("prior source=$source starts=${mgr.starts} stops=${mgr.stops} other=${other.starts + other.stops} logs=${h.logs}")
            assertEquals(0, mgr.starts + mgr.stops + other.starts + other.stops)
            assertEquals("RUNNING", mgr.state)
            assertEquals("", h.lastReport?.requested?.joinToString(","))
            assertTrue(h.logs.any { it == "ANCHOR_PRESENCE_TRACKING stopped managers=" })
        }
    }

    @Test
    fun cancelInsideIoDispatcherStillStopsManager() = runBlocking {
        for (source in listOf(SurfaceSource.MESH_ANCHOR, SurfaceSource.PLANE_ANCHOR)) {
            val h = Harness(source)
            val mgr = managerFor(h)
            mgr.anchors = emptyList()
            val job = launchWatch(h)
            withTimeout(2500) { mgr.loaded.await() }
            // The verify loop runs under Dispatchers.IO and suspends on delay(80 ms).
            job.cancelAndJoin()
            println("io-cancel source=$source starts=${mgr.starts} stops=${mgr.stops}")
            assertEquals(1, mgr.starts)
            assertEquals(1, mgr.stops)
            assertEquals("INITIALIZED", mgr.state)
            assertTrue(h.logs.any { it == "ANCHOR_PRESENCE_TRACKING stopped managers=${mgr.name}" })
        }
    }
}
