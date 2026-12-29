package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.scene.AnchorPresenceEvaluator
import com.yannabadie.spatialspeccopilot.scene.AnchorPresenceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class C6AnchorPresenceTest {
    @Test
    fun onlyRealMatchProducesPresentTrueVerifiedTrue() {
        val real = AnchorPresenceEvaluator.evaluate(
            uuid = "anchor-1", wantMesh = true, permissionGranted = true,
            managerReady = true, removed = false, loadedIds = listOf("anchor-2", "anchor-1"),
            elapsedMs = 100L
        )
        assertEquals(AnchorPresenceState.PRESENT, real.state)
        assertTrue(real.present)
        assertTrue(real.verificationOk)
        assertEquals("loaded-anchor", real.origin)

        val update = AnchorPresenceEvaluator.evaluate(
            uuid = "anchor-1", wantMesh = true, permissionGranted = true,
            managerReady = true, removed = false, loadedIds = emptyList(),
            elapsedMs = 100L, foundByUpdate = true
        )
        assertEquals(AnchorPresenceState.PRESENT, update.state)
        assertTrue(update.present)
        assertTrue(update.verificationOk)
        assertEquals("tracking-update", update.origin)
    }

    @Test
    fun emptyLoaderManagerNotReadyExceptionAndEmptyUuidStayIndeterminate() {
        val empty = AnchorPresenceEvaluator.evaluate(
            "anchor-1", true, true, true, false, emptyList(), 3_000L
        )
        assertEquals(AnchorPresenceState.INDETERMINATE, empty.state)
        assertFalse(empty.present)
        assertFalse(empty.verificationOk)
        assertEquals("empty-loader", empty.origin)

        val notReady = AnchorPresenceEvaluator.evaluate(
            "anchor-1", true, true, false, false, null, 3_000L
        )
        assertEquals(AnchorPresenceState.INDETERMINATE, notReady.state)
        assertFalse(notReady.present)
        assertEquals("manager-not-ready", notReady.origin)

        val loaderNull = AnchorPresenceEvaluator.evaluate(
            "anchor-1", true, true, true, false, null, 3_000L
        )
        assertEquals(AnchorPresenceState.INDETERMINATE, loaderNull.state)
        assertEquals("loader-unavailable", loaderNull.origin)

        val error = AnchorPresenceEvaluator.evaluate(
            "anchor-1", true, true, true, false, null, 3_000L, error = "SecurityException"
        )
        assertEquals(AnchorPresenceState.INDETERMINATE, error.state)
        assertEquals("exception", error.origin)

        val blank = AnchorPresenceEvaluator.evaluate(
            "  ", true, true, true, false, listOf("anchor-1"), 100L
        )
        assertEquals(AnchorPresenceState.INDETERMINATE, blank.state)
        assertEquals("empty-uuid", blank.origin)
        assertFalse(blank.present)
        assertFalse(blank.verificationOk)
    }

    @Test
    fun realRemovalPermissionRevocationAndMissingFromNonEmptyLoaderAreAbsent() {
        val removed = AnchorPresenceEvaluator.evaluate(
            "anchor-1", true, true, true, true, listOf("anchor-1"), 100L
        )
        assertEquals(AnchorPresenceState.ABSENT, removed.state)
        assertFalse(removed.present)
        assertFalse(removed.verificationOk)
        assertEquals("anchor-removed", removed.origin)

        val denied = AnchorPresenceEvaluator.evaluate(
            "anchor-1", true, false, true, false, listOf("anchor-1"), 100L
        )
        assertEquals(AnchorPresenceState.ABSENT, denied.state)
        assertEquals("permission-denied", denied.origin)

        val missingEarly = AnchorPresenceEvaluator.evaluate(
            "anchor-1", true, true, true, false, listOf("anchor-2"), 100L
        )
        assertEquals(AnchorPresenceState.INDETERMINATE, missingEarly.state)
        assertEquals("awaiting-removal-debounce", missingEarly.origin)

        val missingLate = AnchorPresenceEvaluator.evaluate(
            "anchor-1", true, true, true, false, listOf("anchor-2"), 700L
        )
        assertEquals(AnchorPresenceState.ABSENT, missingLate.state)
        assertEquals("missing-from-nonempty-loader", missingLate.origin)
    }
}
