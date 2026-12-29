package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonArray
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonNumber
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.copilot.ai.ChangeRequestParse
import com.yannabadie.spatialspeccopilot.copilot.ai.RecordedProposals
import com.yannabadie.spatialspeccopilot.copilot.ai.ProposalVerifier
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordedProposalsTest {

    private val assetSha256 = "9b09d66ca039929ac9501fc6537a645b71014f5728cf394ad333ef2c80a449ae"

    private fun recordedFile(): File {
        val candidates = listOf(
            File("src/main/assets/ai/recorded-proposals-v1.json"),
            File("app/src/main/assets/ai/recorded-proposals-v1.json")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing app/src/main/assets/ai/recorded-proposals-v1.json from ${File(".").absolutePath}")
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun recordedEntries() = RecordedProposals.parse(recordedFile().readText(Charsets.UTF_8))

    @Test
    fun threeRealEntriesWithFrozenPromptIdAndNoWaitingValues() {
        val file = recordedFile()
        val bytes = file.readBytes()
        assertEquals(13394, bytes.size)
        assertEquals(assetSha256, sha256(bytes))
        val raw = bytes.toString(Charsets.UTF_8)
        for (marker in listOf("synthetic", "placeholder", "tbd", "todo", "fixme", "waiting", "attente")) {
            assertFalse("recorded file must not contain $marker", raw.lowercase().contains(marker))
        }
        val root = PureKotlinJson.parse(raw, strict = true).asObjectOrThrow("recorded proposals")
        assertEquals("spatialspec.recorded-proposals/1", root.requireString("schema"))
        assertEquals("eafd01b1923c39c5", root.requireString("prompt_id"))
        assertEquals("gemini-4-neon", root.requireString("model"))
        val rawEntries = root.requireArray("entries").map { it as JsonObject }
        val entries = recordedEntries()
        assertEquals(3, entries.size)
        assertEquals(listOf("REC-1", "REC-2", "REC-3"), entries.map { it.id })
        assertEquals(
            listOf("Both clearances met", "One rule still short", "Out of reach"),
            entries.map { it.label }
        )
        assertEquals(
            listOf(AiVerdict.VERIFIED, AiVerdict.PARTIAL, AiVerdict.REJECTED),
            entries.map { it.expectedVerdict }
        )
        assertEquals(
            listOf(
                "Give the avionics bay at least 45 mm of lateral clearance from the core and at least 30 mm of vertical clearance below the LiDAR dome.",
                "Use the existing bracket play only: get at least 30 mm of bend room between the avionics bay and the core manifold.",
                "Our wide-angle LiDAR needs at least 110 mm of vertical clearance above the avionics bay."
            ),
            entries.map { it.sentence }
        )
        assertEquals(listOf(DesignLevel.ALLOW_REDESIGN, DesignLevel.BRACKET_ONLY, DesignLevel.ALLOW_REDESIGN), entries.map { it.level })
        for ((index, entry) in entries.withIndex()) {
            assertEquals("eafd01b1923c39c5", entry.promptId)
            assertEquals(entry.promptId, entry.envelope.promptId)
            assertEquals("gemini-4-neon", entry.envelope.modelRequested)
            assertEquals("gemini-4-neon", entry.envelope.modelVersion)
            assertEquals("STOP", entry.envelope.finishReason)
            assertTrue(entry.capturedAtUtc.matches(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z""")))
            assertEquals(entry.capturedAtUtc, rawEntries[index].requireString("captured_at_utc"))
            assertEquals(
                rawEntries[index].requireObject("request"),
                PureKotlinJson.parse(entry.requestJson).asObjectOrThrow("request")
            )
            assertTrue(entry.envelope.modelInput.contains(entry.sentence))
            assertEquals(AiSource.RECORDED, entry.exchange().source)
            assertEquals(entry.requestJson, entry.exchange().requestJson)
        }
    }

    @Test
    fun recordedAnswersReplayThroughSameParserVerifierAndBuilder() {
        val entries = recordedEntries()
        val state = SpatialSpecState()
        for (entry in entries) {
            val parsed = com.yannabadie.spatialspeccopilot.copilot.ai.ChangeRequestParser.parse(
                entry.envelope.modelOutput
            )
            assertTrue("${entry.id} must parse", parsed is ChangeRequestParse.Ok)
            val request = (parsed as ChangeRequestParse.Ok).value
            val verification = ProposalVerifier.verify(entry.sentence, entry.level, request)
            assertEquals("${entry.id} recalculated verdict", entry.expectedVerdict, verification.verdict)

            val action = entry.replay(state)
            assertNotNull("${entry.id} replay", action)
            val proposal = action!!.proposal
            assertEquals(entry.expectedVerdict, proposal.ai?.verdict)
            assertEquals(AiSource.RECORDED, proposal.ai?.source)
            assertEquals("gemini-4-neon@recorded", proposal.providerId)
            assertEquals("AI_CHANGE_REQUEST", proposal.intentId)
            assertEquals(entry.envelope.requestId, proposal.ai?.requestId)
            assertEquals(entry.envelope.promptId, proposal.ai?.promptId)
            assertEquals(entry.level.wire, proposal.ai?.designLevel)
            assertEquals(entry.capturedAtUtc, proposal.ai?.capturedAtUtc)
            val expectedPrefix = "AI-REC-L${entry.level.wire}-"
            assertTrue(proposal.caseId.startsWith(expectedPrefix))
            assertEquals(
                expectedPrefix + sha256(entry.envelope.modelOutput.toByteArray(Charsets.UTF_8)).take(8),
                proposal.caseId
            )
            val expectedStatus = when (entry.expectedVerdict) {
                AiVerdict.VERIFIED -> DiagnosisStatus.FEASIBLE
                AiVerdict.PARTIAL -> DiagnosisStatus.CANDIDATE
                AiVerdict.REJECTED -> DiagnosisStatus.INFEASIBLE
            }
            assertEquals(expectedStatus, proposal.status)
            assertEquals(verification.after, proposal.findings)
        }
    }

    @Test
    fun recordedApplyUsesGeminiRecordedJournalAndKeepsRevA() {
        val entry = recordedEntries().first { it.id == "REC-1" }
        val state = SpatialSpecState()
        val action = entry.replay(state)!!
        val proposed = SpatialSpecReducer.reduce(state, action)
        assertEquals(action.proposal, proposed.pendingProposal)
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals("REC-1", entry.id)
        assertEquals(action.proposal.caseId, confirmed.activeGeometryCaseId)
        assertEquals(DesignVariant.REV_A_BASELINE, confirmed.designVariant)
        assertEquals(0f, confirmed.manualAvionicsOffsetXMeters, 0f)
        assertEquals(0f, confirmed.manualAvionicsOffsetYMeters, 0f)
        assertNull(confirmed.pendingProposal)
        val entryLog = confirmed.intentLog.first()
        assertEquals("APPLIED", entryLog.decision)
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, entryLog.executionMode)
        assertEquals("GEMINI_RECORDED", entryLog.source)
        assertEquals(AiSource.RECORDED, entryLog.ai?.source)
        assertEquals(action.proposal.ai, entryLog.ai)
        val movedBay = confirmed.activeGeometryCase!!.part(PartId.AVIONICS_BAY)
        assertEquals(-0.1855f, movedBay.centerMeters.x, 0.0001f)
        assertEquals(-0.015f, movedBay.centerMeters.y, 0.0001f)

        val rec3 = recordedEntries().first { it.id == "REC-3" }
        val rec3Action = rec3.replay(state)!!
        val rec3Proposed = SpatialSpecReducer.reduce(state, rec3Action)
        val rec3After = SpatialSpecReducer.reduce(rec3Proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(rec3Proposed, rec3After)
        assertNull(rec3After.activeGeometryCaseId)
    }

    @Test
    fun neverLive() {
        val entries = recordedEntries()
        val state = SpatialSpecState()
        for (entry in entries) {
            val action = entry.replay(state)!!
            val proposal = action.proposal
            assertEquals(AiSource.RECORDED, proposal.ai?.source)
            assertEquals("RECORDED", proposal.ai?.source?.wire)
            assertEquals("RECORDED · gemini-4-neon", proposal.ai?.source?.badge)
            assertFalse(proposal.ai!!.source.badge.startsWith("LIVE"))
            assertFalse(proposal.providerId.contains("vertex-relay"))
            assertTrue(proposal.caseId.startsWith("AI-REC-"))
            assertFalse(proposal.caseId.startsWith("AI-LIVE-"))
        }
        val rec1 = entries.first { it.id == "REC-1" }
        val action = rec1.replay(state)!!
        val proposed = SpatialSpecReducer.reduce(state, action)
        val pendingVerdict = SceneVerdictPolicy.evaluate(
            AiTestFixtures.seatedState().copy(pendingProposal = proposed.pendingProposal)
        )
        assertEquals("RECORDED · gemini-4-neon", pendingVerdict.secondary)
        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(CopilotExecutionMode.OFFLINE_COMPUTED, confirmed.lastExecutionMode)
        assertTrue(confirmed.lastExecutionMode != CopilotExecutionMode.LIVE_GEMINI)
        assertEquals("GEMINI_RECORDED", confirmed.intentLog.first().source)
        assertEquals(AiSource.RECORDED, confirmed.intentLog.first().ai?.source)
        val brief = EngineeringSignOffExporter { "2027-01-06T10:12:31Z" }.generateBrief(confirmed)
        assertEquals("OFFLINE_COMPUTED", brief.copilotMode)
        val json = EngineeringSignOffExporter().formatPrettyJson(brief)
        assertFalse(json.contains("LIVE"))
        assertFalse(confirmed.designVariant == DesignVariant.REV_B_MITIGATED)
    }

    @Test
    fun liveSourceIsNamedInOneProductionFileOnly() {
        val repo = listOf(File(".."), File(".")).first { File(it, "app/src/main").isDirectory }
        val files = File(repo, "app/src/main/java")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("AiSource.LIVE") }
            .map { it.name }
            .toList()
        assertEquals(listOf("AiProposalModels.kt"), files)
    }

    @Test
    fun replayAndBuilderRefuseRevBWithoutMutating() {
        val rec1 = recordedEntries().first { it.id == "REC-1" }
        val revB = SpatialSpecState(designVariant = DesignVariant.REV_B_MITIGATED)
        assertNull(rec1.replay(revB))

        val parsed = com.yannabadie.spatialspeccopilot.copilot.ai.ChangeRequestParser.parse(
            rec1.envelope.modelOutput
        ) as ChangeRequestParse.Ok
        val verification = ProposalVerifier.verify(rec1.sentence, rec1.level, parsed.value)
        val built = com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder.build(
            revB,
            rec1.exchange(),
            parsed.value,
            verification
        )
        assertEquals(DiagnosisStatus.INFEASIBLE, built.proposal.status)
        assertEquals(AiVerdict.REJECTED, built.proposal.ai?.verdict)
        assertTrue(built.proposal.actions.isEmpty())
        assertNull(built.proposal.caseSpec)

        val proposed = SpatialSpecReducer.reduce(revB, built)
        val afterConfirm = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
        assertEquals(DesignVariant.REV_B_MITIGATED, afterConfirm.designVariant)
        assertNull(afterConfirm.activeGeometryCaseId)
        assertEquals(proposed, afterConfirm)

        val revAAction = rec1.replay(SpatialSpecState())!!
        val revBWithUnscopedProposal = revB.copy(
            pendingProposal = revAAction.proposal.copy(context = null)
        )
        val refused = SpatialSpecReducer.reduce(
            revBWithUnscopedProposal,
            SpatialAction.ConfirmCopilotProposal
        )
        assertEquals(DesignVariant.REV_B_MITIGATED, refused.designVariant)
        assertNull(refused.activeGeometryCaseId)
        assertNull(refused.pendingProposal)
        assertEquals("REFUSED", refused.intentLog.first().decision)
    }
}
