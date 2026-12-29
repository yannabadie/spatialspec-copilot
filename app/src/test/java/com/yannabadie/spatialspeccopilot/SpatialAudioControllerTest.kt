package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.audio.SpatialAudioCatalog
import com.yannabadie.spatialspeccopilot.audio.SpatialAudioController
import com.yannabadie.spatialspeccopilot.audio.SpatialAudioCue
import com.yannabadie.spatialspeccopilot.audio.SpatialCuePlaybackEvent
import com.yannabadie.spatialspeccopilot.audio.SpatialSoundEngine
import com.yannabadie.spatialspeccopilot.copilot.OfflineDeterministicCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.AvionicsGrabPolicy
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialAudioControllerTest {

    private class RecordingSoundEngine : SpatialSoundEngine {
        override val activeBackendName: String = "UNIT_TEST_RECORDING_ENGINE"
        var ambientPlaying: Boolean = false
        var lastAmbientGain: Float = 0f
        var ambientStartCount: Int = 0
        var ambientPauseCount: Int = 0
        var ambientStopCount: Int = 0
        var sfxStopCount: Int = 0
        var released: Boolean = false
        val playedSfx: MutableList<SpatialCuePlaybackEvent> = mutableListOf()

        override fun startAmbientLoop(gain: Float) {
            ambientPlaying = true
            lastAmbientGain = gain
            ambientStartCount++
        }

        override fun pauseAmbientLoop() {
            ambientPlaying = false
            ambientPauseCount++
        }

        override fun stopAmbientLoop() {
            ambientPlaying = false
            ambientStopCount++
        }

        override fun playSpatialSfx(cue: SpatialAudioCue, worldPosition: Vec3, gain: Float) {
            playedSfx += SpatialCuePlaybackEvent(cue = cue, worldPosition = worldPosition, gain = gain)
        }

        override fun stopAllSfx() {
            sfxStopCount++
        }

        override fun release() {
            released = true
            ambientPlaying = false
        }
    }

    @Test
    fun audioAssets_allElevenWavFilesHaveValid48kHz16BitPcmHeadersAndZeroOrphans() {
        val assetsRoot = locateAssetsRoot()
        val manifestFile = File(assetsRoot, SpatialAudioCatalog.MANIFEST_RELATIVE_PATH)
        assertTrue("Expected AUDIO-LICENSE-MANIFEST.md at ${manifestFile.absolutePath}", manifestFile.isFile)
        val manifestText = manifestFile.readText(Charsets.UTF_8)
        assertTrue(manifestText.contains("CC0 1.0"))
        assertTrue(manifestText.contains("48,000 Hz"))

        val expectedPaths = SpatialAudioCatalog.allWavRelativePaths
        assertEquals(11, expectedPaths.size)
        assertEquals(10, SpatialAudioCue.entries.size)

        expectedPaths.forEach { relPath ->
            val wavFile = File(assetsRoot, relPath)
            assertTrue("Missing audio asset: $relPath", wavFile.isFile)
            assertTrue(
                "Manifest must document ${wavFile.name}",
                manifestText.contains(wavFile.name)
            )
            val headerBytes = wavFile.inputStream().use { stream ->
                val buf = ByteArray(256)
                val read = stream.read(buf)
                buf.copyOf(read.coerceAtLeast(0))
            }
            val wavInfo = SpatialAudioCatalog.parseWavHeader(headerBytes)
            assertNotNull("Failed to parse RIFF WAVE header for $relPath", wavInfo)
            assertTrue(
                "Expected 48 kHz 16-bit PCM WAV for $relPath, got $wavInfo",
                wavInfo!!.isValidPcm48k16Bit
            )
            assertEquals(2, wavInfo.numChannels)
            if (relPath == SpatialAudioCatalog.AMBIENT_RELATIVE_PATH) {
                assertEquals(24.0, wavInfo.durationSeconds, 0.25)
            } else {
                assertTrue("Expected concise gesture SFX duration for $relPath", wavInfo.durationSeconds in 0.10..1.50)
            }
        }

        // Ensure zero orphan .wav files exist in assets/audio/
        val actualWavFiles = File(assetsRoot, "audio")
            .listFiles { f -> f.isFile && f.name.endsWith(".wav") }
            ?.map { "audio/${it.name}" }
            ?.sorted()
            .orEmpty()
        assertEquals(expectedPaths.sorted(), actualWavFiles)
    }

    @Test
    fun gestureRouting_mapsEverySpatialActionToAllTenDistinctSfxWith3dCoordinates() {
        var nowMs = 1_000L
        val engine = RecordingSoundEngine()
        val controller = SpatialAudioController(
            engine = engine,
            clockMillis = { nowMs }
        )
        controller.startIfEligible()
        assertTrue(engine.ambientPlaying)

        var state = SpatialSpecState()
        fun apply(action: SpatialAction): SpatialCuePlaybackEvent? {
            nowMs += 500L
            val next = SpatialSpecReducer.reduce(state, action)
            val event = controller.onActionApplied(state, next, action)
            state = next
            return event
        }

        // 1. PART_TAP positioned at M4-THM-305 starboard radiator (+X relative to pivot)
        val tapEvent = apply(SpatialAction.SelectPart(PartId.THERMAL_RADIATOR))
        assertEquals(SpatialAudioCue.PART_TAP, tapEvent?.cue)
        assertTrue("Starboard radiator 3D sound should be +X of pivot", tapEvent!!.worldPosition.x > state.effectivePivotMeters.x)

        // 2. EXPLODE_TOGGLE
        assertEquals(SpatialAudioCue.EXPLODE_TOGGLE, apply(SpatialAction.ToggleExplodedView)?.cue)

        // 3. SECTION_CUT positioned on section plane
        assertEquals(
            SpatialAudioCue.SECTION_CUT,
            apply(SpatialAction.SetSectionCut(enabled = true, axis = SectionAxis.X_LATERAL, depth = 0.75f))?.cue
        )

        // 4. MEASURE_PIN
        assertEquals(SpatialAudioCue.MEASURE_PIN, apply(SpatialAction.SetMeasurementPins(true))?.cue)

        // 5. REV_PASS (Rev B mitigated)
        assertEquals(
            SpatialAudioCue.REV_PASS,
            apply(SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED))?.cue
        )

        // 6. REV_ALERT (back to Rev A baseline)
        assertEquals(
            SpatialAudioCue.REV_ALERT,
            apply(SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE))?.cue
        )

        // 7. COPILOT_PROMPT + 8. COPILOT_APPLY
        controller.onPromptDispatched()
        val plan = OfflineDeterministicCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(state, "Run full clearance audit")
        )
        assertEquals(SpatialAudioCue.COPILOT_APPLY, apply(plan.toExecutableAction())?.cue)

        // 9. HAND_PINCH (hover focus / orbit / pinch scale)
        assertEquals(
            SpatialAudioCue.HAND_PINCH,
            apply(SpatialAction.UpdateHoverFocus(PartId.LIDAR_DOME, SpatialInputModality.GAZE_PINCH))?.cue
        )

        // 10. SURFACE_SNAP
        assertEquals(SpatialAudioCue.SURFACE_SNAP, apply(SpatialAction.SnapToSurface())?.cue)

        val triggeredCues = engine.playedSfx.map { it.cue }.toSet()
        assertEquals(
            "All 10 SpatialAudioCue assets must be exercised by core spatial gestures",
            SpatialAudioCue.entries.toSet(),
            triggeredCues
        )
    }

    @Test
    fun muteAmbientCooldownAndLifecycle_stopOnPauseRestoreOnResumeAndReleaseCleanly() {
        var nowMs = 5_000L
        val engine = RecordingSoundEngine()
        val controller = SpatialAudioController(
            engine = engine,
            clockMillis = { nowMs }
        )
        controller.startIfEligible()
        assertTrue(controller.isAmbientCurrentlyPlaying)
        assertEquals(1, engine.ambientStartCount)

        // Rapid HAND_PINCH within 180 ms cooldown is throttled cleanly
        val firstTick = controller.triggerCue(SpatialAudioCue.HAND_PINCH, Vec3(0f, 1.4f, -1.4f))
        assertNotNull(firstTick)
        nowMs += 50L
        val throttledTick = controller.triggerCue(SpatialAudioCue.HAND_PINCH, Vec3(0f, 1.4f, -1.4f))
        assertNull("Expected cooldown throttle within 180 ms", throttledTick)
        nowMs += 200L
        assertNotNull(controller.triggerCue(SpatialAudioCue.HAND_PINCH, Vec3(0f, 1.4f, -1.4f)))

        // Lifecycle ON_PAUSE immediately cuts ambient and suppresses SFX
        controller.onLifecyclePause()
        assertFalse(controller.isAmbientCurrentlyPlaying)
        assertFalse(engine.ambientPlaying)
        assertNull(controller.triggerCue(SpatialAudioCue.PART_TAP, Vec3(0f, 1.4f, -1.4f)))

        // Lifecycle ON_RESUME restores ambient when unmuted & enabled
        controller.onLifecycleResume()
        assertTrue(controller.isAmbientCurrentlyPlaying)
        assertTrue(engine.ambientPlaying)

        // Disabling ambient pauses loop while keeping SFX active
        controller.setAmbientEnabled(false)
        assertFalse(engine.ambientPlaying)
        nowMs += 300L
        assertNotNull(controller.triggerCue(SpatialAudioCue.PART_TAP, Vec3(0f, 1.4f, -1.4f)))

        // Muting blocks all SFX and keeps ambient off across pause/resume
        controller.setAmbientEnabled(true)
        controller.setMuted(true)
        assertFalse(engine.ambientPlaying)
        nowMs += 300L
        assertNull(controller.triggerCue(SpatialAudioCue.PART_TAP, Vec3(0f, 1.4f, -1.4f)))
        controller.onLifecyclePause()
        controller.onLifecycleResume()
        assertFalse("Muted state must not restart ambient on resume", engine.ambientPlaying)

        // Unmuting restores ambient immediately
        controller.setMuted(false)
        assertTrue(engine.ambientPlaying)

        // ADB command parsing for audio controls
        assertEquals(
            SpatialAction.SetAudioMuted(true),
            SpatialSpecReducer.parseExternalCommand("audio=mute")
        )
        assertEquals(
            SpatialAction.SetAudioMuted(false),
            SpatialSpecReducer.parseExternalCommand(null, audioMode = "unmute")
        )
        assertEquals(
            SpatialAction.SetAmbientAudio(false),
            SpatialSpecReducer.parseExternalCommand("ambient=off")
        )
        assertEquals(
            SpatialAction.TriggerAudioTestCue(SpatialAudioCue.SURFACE_SNAP),
            SpatialSpecReducer.parseExternalCommand("sfx_test=sfx_surface_snap")
        )

        // Release frees everything permanently
        controller.release()
        assertTrue(engine.released)
        assertFalse(controller.isAmbientCurrentlyPlaying)
        nowMs += 500L
        assertNull(controller.triggerCue(SpatialAudioCue.PART_TAP, Vec3(0f, 1.4f, -1.4f)))
    }

    /** Reduces actions one by one and records the cue each of them plays. */
    private class Session(var state: SpatialSpecState) {
        val engine = RecordingSoundEngine()
        var nowMs = 10_000L
        private val controller = SpatialAudioController(engine = engine, clockMillis = { nowMs })

        fun apply(action: SpatialAction, afterMs: Long = 500L): SpatialAudioCue? {
            nowMs += afterMs
            val next = SpatialSpecReducer.reduce(state, action)
            val event = controller.onActionApplied(state, next, action)
            state = next
            return event?.cue
        }

        fun nudge(millimetres: Int, afterMs: Long = 500L): SpatialAudioCue? =
            apply(AvionicsGrabPolicy.stepAvionicsX(millimetres), afterMs)

        fun replay(id: String): SpatialAudioCue? = apply(AiTestFixtures.recorded(id).replay(state)!!)
    }

    @Test
    fun movingTheAvionicsBayTicksAndRingsOnceWhenAGapStartsToPass() {
        val session = Session(AiTestFixtures.seatedState())
        repeat(10) { assertEquals(SpatialAudioCue.HAND_PINCH, session.nudge(-1)) }
        assertEquals("19.5 + 11 mm clears the 30 mm rule", SpatialAudioCue.REV_PASS, session.nudge(-1))
        assertEquals("same number of passes", SpatialAudioCue.HAND_PINCH, session.nudge(-1))
        assertEquals("still passing", SpatialAudioCue.HAND_PINCH, session.nudge(1))
        assertEquals("one pass fewer", SpatialAudioCue.HAND_PINCH, session.nudge(1))
        assertEquals("passing again", SpatialAudioCue.REV_PASS, session.nudge(-1))

        val bay = session.state.effectivePivotMeters +
            session.state.worldOffsetFor(PartId.AVIONICS_BAY) * session.state.assemblyScale
        assertEquals(bay, session.engine.playedSfx.last().worldPosition)
    }

    @Test
    fun tickCooldownNeverSwallowsThePassCue() {
        val session = Session(AiTestFixtures.seatedState())
        repeat(9) { session.nudge(-1) }
        assertEquals(SpatialAudioCue.HAND_PINCH, session.nudge(-1))
        assertEquals(SpatialAudioCue.REV_PASS, session.nudge(-1, afterMs = 10L))
        assertNull("the tick itself is still limited", session.nudge(-1, afterMs = 10L))
    }

    @Test
    fun onlyARejectedProposalOnDisplayRingsTheAlert() {
        val session = Session(AiTestFixtures.seatedState())
        assertNull("verified", session.replay("REC-1"))
        assertNull("partial", session.replay("REC-2"))
        val rejected = AiTestFixtures.recorded("REC-3").replay(session.state)!!
        assertEquals(SpatialAudioCue.REV_ALERT, session.apply(rejected))
        val shown = session.state.pendingProposal
        assertNull("same proposal again", session.apply(rejected))
        assertTrue(shown === session.state.pendingProposal)
        assertNull("dismissed", session.apply(SpatialAction.DismissCopilotProposal))
        assertNull(session.state.pendingProposal)

        session.nudge(-1)
        assertNull("computed before the bay moved, so never shown", session.apply(rejected))
        assertNull(session.state.pendingProposal)
    }

    @Test
    fun applyingAProposalRingsPassOnlyWhenMoreGapsPass() {
        val opening = Session(AiTestFixtures.seatedState())
        opening.replay("REC-1")
        assertEquals("0 to 2 passes", SpatialAudioCue.REV_PASS, opening.apply(SpatialAction.ConfirmCopilotProposal))

        val nudged = Session(AiTestFixtures.seatedState())
        repeat(11) { nudged.nudge(-1) }
        nudged.replay("REC-2")
        assertEquals("still 1 pass", SpatialAudioCue.COPILOT_APPLY, nudged.apply(SpatialAction.ConfirmCopilotProposal))
    }

    @Test
    fun confirmationThatAppliesNothingStaysSilent() {
        val session = Session(AiTestFixtures.seatedState())
        assertNull("nothing pending", session.apply(SpatialAction.ConfirmCopilotProposal))

        session.replay("REC-3")
        assertNull("a rejected proposal cannot be applied", session.apply(SpatialAction.ConfirmCopilotProposal))
        assertNotNull(session.state.pendingProposal)
        session.apply(SpatialAction.DismissCopilotProposal)

        session.replay("REC-1")
        session.state = session.state.copy(designVariant = DesignVariant.REV_B_MITIGATED)
        assertNull("refused on Rev B", session.apply(SpatialAction.ConfirmCopilotProposal))
        assertNull("the refusal clears the proposal as well", session.state.pendingProposal)
        assertEquals("REFUSED", session.state.intentLog.first().decision)
    }

    @Test
    fun fullWalkPlaysOneCuePerTransition() {
        val session = Session(AiTestFixtures.seatedState())
        repeat(12) { session.nudge(-1) }
        session.replay("REC-1")
        session.apply(SpatialAction.ConfirmCopilotProposal)
        session.replay("REC-3")
        session.apply(SpatialAction.DismissCopilotProposal)
        val expected = List(10) { SpatialAudioCue.HAND_PINCH } + listOf(
            SpatialAudioCue.REV_PASS,
            SpatialAudioCue.HAND_PINCH,
            SpatialAudioCue.REV_PASS,
            SpatialAudioCue.REV_ALERT
        )
        assertEquals(expected, session.engine.playedSfx.map { it.cue })
    }

    private fun locateAssetsRoot(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Unable to locate app/src/main/assets from ${File(".").absolutePath}")
    }
}
