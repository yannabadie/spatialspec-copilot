package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.audio.SpatialAudioController
import com.yannabadie.spatialspeccopilot.audio.SpatialAudioCue
import com.yannabadie.spatialspeccopilot.audio.SpatialCuePlaybackEvent
import com.yannabadie.spatialspeccopilot.audio.SpatialSoundEngine
import com.yannabadie.spatialspeccopilot.copilot.OfflineDeterministicCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineeringSignOffBriefTest {

    private class RecordingAudioEngine : SpatialSoundEngine {
        override val activeBackendName: String = "TEST_SIGNOFF_AUDIO"
        val played: MutableList<SpatialCuePlaybackEvent> = mutableListOf()
        override fun startAmbientLoop(gain: Float) = Unit
        override fun pauseAmbientLoop() = Unit
        override fun stopAmbientLoop() = Unit
        override fun playSpatialSfx(cue: SpatialAudioCue, worldPosition: Vec3, gain: Float) {
            played += SpatialCuePlaybackEvent(cue, worldPosition, gain)
        }
        override fun stopAllSfx() = Unit
        override fun release() = Unit
    }

    @Test
    fun generateBrief_revBReportsFiveOfFivePassMarginEvolutionOfflineModeAndFullDslLog() {
        val fixedUtc = "2026-12-02T18:30:00Z"
        val exporter = EngineeringSignOffExporter(utcClockIso = { fixedUtc })
        val copilot = OfflineDeterministicCopilotClient()

        var state = SpatialSpecState()
        state = SpatialSpecReducer.reduceAll(
            state,
            listOf(
                SpatialAction.DismissOnboarding,
                SpatialAction.SelectPart(PartId.AVIONICS_BAY),
                SpatialAction.SelectPart(PartId.LIDAR_DOME),
                SpatialAction.SetExplodeFactor(0.75f),
                SpatialAction.SetClearanceZones(true),
                SpatialAction.SetMeasurementPins(true),
                SpatialAction.SetSectionCut(enabled = true, axis = SectionAxis.X_LATERAL, depth = 0.50f),
                SpatialAction.SetSectionCut(enabled = false)
            )
        )
        val revBPlan = copilot.evaluate(
            SpatialCopilotRequest.fromState(state, "Simulate Rev B mitigated geometry")
        )
        state = SpatialSpecReducer.reduce(state, revBPlan.toExecutableAction())
        state = SpatialSpecReducer.reduce(state, SpatialAction.SnapToSurface())

        val brief = exporter.generateBrief(state)

        assertEquals(SpatialSpecCatalog.ASSEMBLY_ID, brief.assemblyId)
        assertEquals(fixedUtc, brief.exportedAtUtc)
        assertEquals(DesignVariant.REV_B_MITIGATED, brief.activeRevision)
        assertEquals("REV B", brief.activeRevisionShortCode)
        assertEquals("5/5 PASS", brief.complianceStatus)
        assertTrue(brief.signOffReady)
        assertEquals(5, brief.passingParts)
        assertEquals(0, brief.warningParts)
        assertEquals("OFFLINE", brief.copilotMode)
        assertEquals("OFFLINE", brief.copilotModeOnScreen)

        assertEquals("-10.5 mm / -20.0 mm", brief.revisionComparison.revAMarginSummary)
        assertEquals("+31.5 mm / +30.0 mm", brief.revisionComparison.revBMarginSummary)
        assertEquals(
            "Rev A (-10.5 / -20.0 mm) -> Rev B (+31.5 / +30.0 mm)",
            brief.revisionComparison.evolutionSummary
        )
        assertEquals(2, brief.revisionComparison.interfaceDeltas.size)

        val avnDelta = brief.revisionComparison.interfaceDeltas.first { it.partCode == "M4-AVN-210" }
        assertEquals(-10.5f, avnDelta.revAMarginMm, 0.01f)
        assertEquals(31.5f, avnDelta.revBMarginMm, 0.01f)
        assertEquals(42.0f, avnDelta.marginGainMm, 0.01f)
        assertEquals(ConstraintStatus.WARNING, avnDelta.revAStatus)
        assertEquals(ConstraintStatus.PASS, avnDelta.revBStatus)

        val optDelta = brief.revisionComparison.interfaceDeltas.first { it.partCode == "M4-OPT-402" }
        assertEquals(-20.0f, optDelta.revAMarginMm, 0.01f)
        assertEquals(30.0f, optDelta.revBMarginMm, 0.01f)
        assertEquals(50.0f, optDelta.marginGainMm, 0.01f)

        assertTrue(brief.spatialState.surfaceLocked)
        assertEquals(SurfacePlacementMode.REFERENCE_FALLBACK, brief.spatialState.surfaceMode)
        assertEquals(35, brief.spatialState.explodePercent)
        assertTrue(brief.spatialState.measurementPinsVisible)
        assertTrue(brief.spatialState.clearanceZonesVisible)
        assertFalse(brief.spatialState.sectionCutEnabled)

        assertTrue(brief.dslEntryCount >= 10)
        assertTrue(brief.dslCommandLog.contains("SELECT_PART(LIDAR_DOME)"))
        assertTrue(brief.dslCommandLog.contains("SET_EXPLODE(0.75)"))
        assertTrue(brief.dslCommandLog.contains("SET_VARIANT(REV_B_MITIGATED)"))
        assertTrue(brief.dslCommandLog.contains("SNAP_TO_SURFACE(DETECTED)"))
        assertEquals(1, brief.copilotIntentLog.size)
        assertEquals("INT-REVB-04", brief.copilotIntentLog.first().intentId)
    }

    @Test
    fun generateBrief_revAAndLiveModeReportHonestComplianceWithoutOverclaiming() {
        val exporter = EngineeringSignOffExporter(utcClockIso = { "2026-12-02T19:00:00Z" })
        val liveRevAState = SpatialSpecState(
            designVariant = DesignVariant.REV_A_BASELINE,
            lastExecutionMode = CopilotExecutionMode.LIVE_GEMINI,
            sectionCutEnabled = true,
            sectionAxis = SectionAxis.Y_AXIAL,
            sectionDepth = 0.60f,
            dslCommandLog = listOf("SET_SECTION_CUT(ON, axis=Y_AXIAL, depth=0.60)")
        )

        val brief = exporter.generateBrief(liveRevAState)
        assertEquals("REV A", brief.activeRevisionShortCode)
        assertEquals("3/5 PASS (2 WARN)", brief.complianceStatus)
        assertFalse("Rev A must never report signOffReady=true", brief.signOffReady)
        assertEquals(3, brief.passingParts)
        assertEquals(2, brief.warningParts)
        assertEquals("LIVE", brief.copilotMode)
        assertTrue(brief.spatialState.sectionCutEnabled)
        assertEquals(SectionAxis.Y_AXIAL, brief.spatialState.sectionAxis)
        assertEquals(60, brief.spatialState.sectionDepthPercent)
    }

    @Test
    fun exportToFilesDir_writesAtomicPrettyUtf8JsonReadableByPureKotlinJson() {
        val tempDir = Files.createTempDirectory("spatialspec-signoff-test").toFile()
        try {
            val exporter = EngineeringSignOffExporter(utcClockIso = { "2026-12-02T18:45:12Z" })
            val state = SpatialSpecReducer.reduceAll(
                SpatialSpecState(),
                listOf(
                    SpatialAction.SelectPart(PartId.LIDAR_DOME),
                    SpatialAction.SetExplodeFactor(0.35f),
                    SpatialAction.SetClearanceZones(true),
                    SpatialAction.SetMeasurementPins(true),
                    SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED),
                    SpatialAction.SnapToSurface()
                )
            )

            val receipt = exporter.exportToFilesDir(state, tempDir)
            val writtenFile = File(tempDir, EngineeringSignOffExporter.FILE_NAME)
            val tempArtifact = File(tempDir, "${EngineeringSignOffExporter.FILE_NAME}.tmp")

            assertTrue("Expected exported sign-off file on disk", writtenFile.isFile)
            assertFalse("Atomic move must leave no .tmp residue", tempArtifact.exists())
            assertEquals("files/signoff_orbital_dock_m4.json", receipt.relativePath)

            val diskContent = writtenFile.readText(StandardCharsets.UTF_8)
            assertEquals(receipt.jsonContent, diskContent)
            assertTrue("JSON must be pretty-printed with newlines", diskContent.contains("\n  \"assemblyId\":"))

            val parsed = PureKotlinJson.parse(diskContent).asObjectOrThrow("Root must be JSON object")
            assertEquals("ORBITAL-DOCK-M4", parsed.requireString("assemblyId"))
            assertEquals("2026-12-02T18:45:12Z", parsed.requireString("exportedAtUtc"))
            assertEquals("files/signoff_orbital_dock_m4.json", parsed.requireString("outputFile"))

            val compliance = parsed.requireObject("compliance")
            assertEquals("5/5 PASS", compliance.requireString("status"))
            assertTrue(compliance.requireBoolean("signOffReady"))

            val copilotObj = parsed.requireObject("copilot")
            assertEquals("OFFLINE", copilotObj.requireString("mode"))

            val revCmp = parsed.requireObject("revisionComparison")
            assertEquals("-10.5 mm / -20.0 mm", revCmp.requireObject("revA").requireString("criticalMargins"))
            assertEquals("+31.5 mm / +30.0 mm", revCmp.requireObject("revB").requireString("criticalMargins"))
            assertEquals(2, revCmp.requireArray("interfaceDeltas").size)

            val dslLog = parsed.requireObject("dslLog")
            val commands = dslLog.requireArray("appliedMutations")
            assertEquals(7, commands.size)
            val retention = dslLog.requireObject("retention")
            assertEquals(128f, retention.requireFiniteFloat("commands"))
            assertEquals(6f, retention.requireFiniteFloat("copilotIntents"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun reducerAudioAndExternalAdbCommands_manageSignOffCardAndTriggerSpatialAudio() {
        assertEquals(
            SpatialAction.RequestSignOffExport,
            SpatialSpecReducer.parseExternalCommand("export_signoff")
        )
        assertEquals(
            SpatialAction.RequestSignOffExport,
            SpatialSpecReducer.parseExternalCommand("signoff=export")
        )
        assertEquals(
            SpatialAction.RequestSignOffExport,
            SpatialSpecReducer.parseExternalCommand(null, signoffMode = "export")
        )
        assertEquals(
            SpatialAction.DismissSignOffCard,
            SpatialSpecReducer.parseExternalCommand("signoff=dismiss")
        )
        assertEquals(
            SpatialAction.DismissSignOffCard,
            SpatialSpecReducer.parseExternalCommand(null, signoffMode = "dismiss")
        )

        val audioEngine = RecordingAudioEngine()
        var nowMs = 1_000L
        val audioController = SpatialAudioController(engine = audioEngine, clockMillis = { nowMs })

        // 1. Exporting in Rev A shows card, dismisses onboarding, and plays no SFX before the write succeeds (E8)
        val initialRevA = SpatialSpecState()
        assertTrue(initialRevA.showOnboarding)
        assertFalse(initialRevA.showSignOffCard)

        val exportedRevA = SpatialSpecReducer.reduce(initialRevA, SpatialAction.RequestSignOffExport)
        assertFalse(exportedRevA.showOnboarding)
        assertTrue(exportedRevA.showSignOffCard)
        assertNotNull(exportedRevA.lastSignOffBrief)
        assertEquals("3/5 PASS (2 WARN)", exportedRevA.lastSignOffBrief!!.complianceStatus)
        assertFalse("E6: export is an event, not an applied mutation", exportedRevA.dslCommandLog.contains("EXPORT_SIGNOFF()"))
        assertTrue("E6: export is recorded in the event log", exportedRevA.dslEventLog.contains("EXPORT_SIGNOFF()"))
        assertEquals(initialRevA.dslCommandLog, exportedRevA.lastSignOffBrief!!.appliedMutations)

        val revACue = audioController.onActionApplied(initialRevA, exportedRevA, SpatialAction.RequestSignOffExport)
        assertEquals("E8: RequestSignOffExport must not play any cue before disk write", null, revACue)
        assertTrue(audioEngine.played.isEmpty())

        // 2. Dismiss hides card cleanly
        val dismissed = SpatialSpecReducer.reduce(exportedRevA, SpatialAction.DismissSignOffCard)
        assertFalse(dismissed.showSignOffCard)

        // 3. Exporting in Rev B triggers REV_PASS SFX and displays 5/5 PASS confirmation card
        val revBState = SpatialSpecReducer.reduce(
            dismissed,
            SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED)
        )
        nowMs += 500L
        val exporter = EngineeringSignOffExporter(utcClockIso = { "2026-12-02T18:55:00Z" })
        val revBBrief = exporter.generateBrief(revBState)
        val completeAction = SpatialAction.CompleteSignOffExport(revBBrief)
        val exportedRevB = SpatialSpecReducer.reduce(revBState, completeAction)
        assertTrue(exportedRevB.showSignOffCard)
        assertEquals("5/5 PASS", exportedRevB.lastSignOffBrief!!.complianceStatus)

        val revBCue = audioController.onActionApplied(revBState, exportedRevB, completeAction)
        assertEquals(SpatialAudioCue.REV_PASS, revBCue?.cue)
        assertEquals(SpatialAudioController.DEFAULT_COPILOT_PANEL_POS, revBCue?.worldPosition)

        // 4. ResetWorkspace hides sign-off card while keeping audit trail
        val reset = SpatialSpecReducer.reduce(exportedRevB, SpatialAction.ResetWorkspace)
        assertFalse(reset.showSignOffCard)
        assertTrue(reset.dslEventLog.last() == "RESET_STAGE()")
    }
}
