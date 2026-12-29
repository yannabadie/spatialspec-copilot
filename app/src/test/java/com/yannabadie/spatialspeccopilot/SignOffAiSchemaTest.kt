package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineDeterministicCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffBrief
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffReader
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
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

class SignOffAiSchemaTest {

    private val goldenClock = "2026-12-02T18:30:00Z"
    private val goldenSha256 = "deff855054738a8cd4e5566e2dca8dc64b3fd7d301eb8e39398899417128a040"

    private fun goldenState(): SpatialSpecState {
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
        val copilot = OfflineDeterministicCopilotClient()
        val revBPlan = copilot.evaluate(
            SpatialCopilotRequest.fromState(state, "Simulate Rev B mitigated geometry")
        )
        state = SpatialSpecReducer.reduce(state, revBPlan.toExecutableAction())
        state = SpatialSpecReducer.reduce(state, SpatialAction.SnapToSurface())
        return state
    }

    private fun goldenFile(): File {
        val candidates = listOf(
            File("src/test/resources/signoff-2.0-golden.json"),
            File("app/src/test/resources/signoff-2.0-golden.json")
        )
        return candidates.first { it.isFile }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun appliedState(id: String, source: AiSource): SpatialSpecState {
        val fixture = AiTestFixtures.case(id, source = source)
        val action = AiProposalBuilder.build(
            SpatialSpecState(),
            fixture.exchange,
            fixture.request,
            AiTestFixtures.verified(fixture)
        )
        val proposed = SpatialSpecReducer.reduce(SpatialSpecState(), action)
        return SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
    }

    private fun dismissedState(id: String, source: AiSource): SpatialSpecState {
        val fixture = AiTestFixtures.case(id, source = source)
        val action = AiProposalBuilder.build(
            SpatialSpecState(),
            fixture.exchange,
            fixture.request,
            AiTestFixtures.verified(fixture)
        )
        val proposed = SpatialSpecReducer.reduce(SpatialSpecState(), action)
        return SpatialSpecReducer.reduce(proposed, SpatialAction.DismissCopilotProposal)
    }

    private fun jsonFor(state: SpatialSpecState, clock: String = "2027-01-06T10:12:31Z"): Pair<EngineeringSignOffBrief, String> {
        val exporter = EngineeringSignOffExporter(utcClockIso = { clock })
        val brief = exporter.generateBrief(state)
        return brief to exporter.formatPrettyJson(brief)
    }

    @Test
    fun version20IsByteIdenticalWithoutGeminiDecision() {
        val (brief, json) = jsonFor(goldenState(), goldenClock)
        assertEquals("2.0", brief.schemaVersion)
        assertEquals("2.0", EngineeringSignOffBrief.SCHEMA_VERSION)
        assertEquals("2.1", EngineeringSignOffBrief.SCHEMA_VERSION_AI)
        assertNull(brief.copilotBadgeLabel)
        val bytes = json.toByteArray(Charsets.UTF_8)
        val goldenBytes = goldenFile().readBytes()
        assertEquals(goldenSha256, sha256(bytes))
        assertEquals(goldenSha256, sha256(goldenBytes))
        assertEquals(goldenFile().readText(Charsets.UTF_8), json)

        val root = PureKotlinJson.parse(json).asObjectOrThrow("root")
        assertEquals("2.0", root.requireString("schemaVersion"))
        val plans = root.requireObject("dslLog").requireArray("copilotPlans")
        assertEquals(1, plans.size)
        val entry = plans.single() as PureKotlinJson.JsonObject
        assertEquals("APPLIED", entry.requireString("decision"))
        assertFalse(entry.fields.containsKey("mode"))
        assertFalse(entry.fields.containsKey("ai"))

        val document = EngineeringSignOffReader.read(json)
        assertEquals("2.0", document.schemaVersion)
        assertNull(document.aiEntries)
    }

    @Test
    fun pendingGeminiProposalWithoutDecisionStaysVersion20() {
        val fixture = AiTestFixtures.case("REC-1", source = AiSource.RECORDED)
        val action = AiProposalBuilder.build(
            SpatialSpecState(),
            fixture.exchange,
            fixture.request,
            AiTestFixtures.verified(fixture)
        )
        val pending = SpatialSpecReducer.reduce(SpatialSpecState(), action)
        assertNotNull(pending.pendingProposal?.ai)
        val (brief, json) = jsonFor(pending)
        assertEquals("2.0", brief.schemaVersion)
        assertFalse(json.contains("\"schemaVersion\": \"2.1\""))
        val document = EngineeringSignOffReader.read(json)
        assertNull(document.aiEntries)
    }

    @Test
    fun version21WritesAndReadsRecordedGeminiDecision() {
        val fixture = AiTestFixtures.case("REC-1", source = AiSource.RECORDED)
        val state = appliedState("REC-1", AiSource.RECORDED)
        val (brief, json) = jsonFor(state)
        assertEquals("2.1", brief.schemaVersion)
        assertEquals("OFFLINE_COMPUTED", brief.copilotMode)
        assertEquals("only the screen says it in plain words", "CHECKED ON DEVICE", brief.copilotModeOnScreen)
        val banner = SpatialSpecReducer.reduce(state, SpatialAction.CompleteSignOffExport(brief)).copilotAdvisory
        assertTrue(banner, banner.contains(" · CHECKED ON DEVICE · ") && !banner.contains("OFFLINE_COMPUTED"))
        assertEquals("RECORDED · gemini-4-neon", brief.copilotBadgeLabel)

        val root = PureKotlinJson.parse(json, strict = true).asObjectOrThrow("root")
        assertEquals("2.1", root.requireString("schemaVersion"))
        val copilot = root.requireObject("copilot")
        assertEquals("OFFLINE_COMPUTED", copilot.requireString("mode"))
        assertEquals("OFFLINE_COMPUTED", copilot.requireString("executionMode"))
        assertEquals("RECORDED · gemini-4-neon", copilot.requireString("badgeLabel"))

        val entry = root.requireObject("dslLog").requireArray("copilotPlans").single()
            as PureKotlinJson.JsonObject
        assertEquals("APPLIED", entry.requireString("decision"))
        assertEquals("RECORDED", entry.requireString("mode"))
        val ai = entry.requireObject("ai")
        assertEquals("gemini-4-neon", ai.requireString("model_requested"))
        assertEquals("gemini-4-neon", ai.requireString("model_version"))
        assertEquals(16840f, ai.requireFiniteFloat("latency_ms"))
        assertEquals("VERIFIED", ai.requireString("verdict"))
        assertEquals(0, ai.requireArray("refusals").size)
        assertEquals(2f, ai.requireFiniteFloat("design_level"))
        assertEquals(fixture.exchange.envelope.requestId, ai.requireString("request_id"))
        assertEquals(fixture.exchange.envelope.promptId, ai.requireString("prompt_id"))
        assertEquals("2027-01-06T10:12:31Z", ai.requireString("captured_at_utc"))
        assertEquals("NONE", ai.requireString("view"))
        assertFalse(ai.requireBoolean("view_clamped_by_room"))
        assertEquals(1, ai.requireArray("assumptions").size)
        assertTrue(ai.requireBoolean("feasible_claim"))

        val moves = ai.requireArray("moves").map { it as PureKotlinJson.JsonObject }
        assertEquals(2, moves.size)
        assertEquals("AVIONICS_BAY", moves[0].requireString("part_id"))
        assertEquals(-26f, moves[0].requireFiniteFloat("dx_mm"))
        assertEquals(-18f, moves[0].requireFiniteFloat("dy_mm"))
        assertEquals(0f, moves[0].requireFiniteFloat("dz_mm"))
        assertEquals("LIDAR_DOME", moves[1].requireString("part_id"))
        assertEquals(8f, moves[1].requireFiniteFloat("dy_mm"))

        val rules = ai.requireArray("rules").map { it as PureKotlinJson.JsonObject }
        assertEquals(2, rules.size)
        assertEquals("AVIONICS_BAY", rules[0].requireString("part_a"))
        assertEquals("CORE_MANIFOLD", rules[0].requireString("part_b"))
        assertEquals("X", rules[0].requireString("axis"))
        assertEquals(45f, rules[0].requireFiniteFloat("min_gap_mm"))
        assertEquals("LIDAR_DOME", rules[1].requireString("part_a"))
        assertEquals("AVIONICS_BAY", rules[1].requireString("part_b"))
        assertEquals("Y", rules[1].requireString("axis"))
        assertEquals(30f, rules[1].requireFiniteFloat("min_gap_mm"))

        val reader = EngineeringSignOffReader.read(json)
        assertEquals("2.1", reader.schemaVersion)
        assertEquals("split-roomPlan", reader.format)
        assertEquals("the parts move, under ai.moves, and nothing else changes", emptyList<String>(), reader.appliedMutations)
        val aiEntries = reader.aiEntries
        assertNotNull(aiEntries)
        assertEquals(1, aiEntries!!.size)
        val readEntry = aiEntries.single()
        assertEquals("APPLIED", readEntry.decision)
        assertEquals("RECORDED", readEntry.mode)
        val readAi = readEntry.ai
        assertNotNull(readAi)
        assertEquals("gemini-4-neon", readAi!!.modelRequested)
        assertEquals("gemini-4-neon", readAi.modelVersion)
        assertEquals(16840, readAi.latencyMs)
        assertEquals("VERIFIED", readAi.verdict)
        assertTrue(readAi.refusals.isEmpty())
        assertEquals(2, readAi.designLevel)
        assertEquals(fixture.exchange.envelope.requestId, readAi.requestId)
        assertEquals(fixture.exchange.envelope.promptId, readAi.promptId)
        assertEquals("2027-01-06T10:12:31Z", readAi.capturedAtUtc)
        assertEquals("NONE", readAi.view)
        assertFalse(readAi.viewClampedByRoom)
        assertEquals(fixture.exchange.sentence, root.requireObject("dslLog")
            .requireArray("copilotPlans").single().let { (it as PureKotlinJson.JsonObject).requireString("userPrompt") })
        assertEquals(listOf("AVIONICS_BAY", "LIDAR_DOME"), readAi.moves.map { it.partId })
        assertEquals(-26.0, readAi.moves[0].dxMm, 0.001)
        assertEquals(-18.0, readAi.moves[0].dyMm, 0.001)
        assertEquals(listOf("AVIONICS_BAY", "LIDAR_DOME"), readAi.rules.map { it.partA })
        assertEquals(listOf("X", "Y"), readAi.rules.map { it.axis })
        assertEquals(listOf(45.0, 30.0), readAi.rules.map { it.minGapMm })
        assertTrue(readAi.feasibleClaim)
    }

    @Test
    fun version21AddsModeOfflineForOfflineEntriesAndLiveForLive() {
        // Stored offline journal entry followed by a recorded Gemini decision.
        val copilot = OfflineDeterministicCopilotClient()
        val offlinePlan = copilot.evaluate(
            SpatialCopilotRequest.fromState(
                SpatialSpecState(),
                "Slice X at 50%, explode 35% and show 3D pins on avionics"
            )
        )
        var state = SpatialSpecReducer.reduce(SpatialSpecState(), offlinePlan.toExecutableAction())
        val fixture = AiTestFixtures.case("REC-1", source = AiSource.RECORDED)
        val action = AiProposalBuilder.build(
            state,
            fixture.exchange,
            fixture.request,
            AiTestFixtures.verified(fixture)
        )
        state = SpatialSpecReducer.reduce(state, action)
        state = SpatialSpecReducer.reduce(state, SpatialAction.ConfirmCopilotProposal)
        val (_, mixedJson) = jsonFor(state)
        val mixedRoot = PureKotlinJson.parse(mixedJson).asObjectOrThrow("root")
        val plans = mixedRoot.requireObject("dslLog").requireArray("copilotPlans")
            .map { it as PureKotlinJson.JsonObject }
        assertEquals(2, plans.size)
        val offline = plans.first { it.requireString("decision") == "APPLIED" && it.fields["ai"] is PureKotlinJson.JsonNull }
        assertEquals("OFFLINE", offline.requireString("mode"))
        assertTrue(offline.fields.getValue("ai") is PureKotlinJson.JsonNull)
        val recorded = plans.first { it.fields["ai"] is PureKotlinJson.JsonObject }
        assertEquals("RECORDED", recorded.requireString("mode"))

        val liveState = appliedState("REC-1", AiSource.LIVE)
        val (liveBrief, liveJson) = jsonFor(liveState)
        assertEquals("2.1", liveBrief.schemaVersion)
        assertEquals("LIVE", liveBrief.copilotMode)
        assertEquals("LIVE", liveBrief.copilotModeOnScreen)
        assertEquals("LIVE · gemini-4-neon", liveBrief.copilotBadgeLabel)
        val liveRoot = PureKotlinJson.parse(liveJson).asObjectOrThrow("root")
        val liveCopilot = liveRoot.requireObject("copilot")
        assertEquals("LIVE", liveCopilot.requireString("mode"))
        assertEquals("LIVE_GEMINI", liveCopilot.requireString("executionMode"))
        assertEquals("LIVE · gemini-4-neon", liveCopilot.requireString("badgeLabel"))
        val liveEntry = liveRoot.requireObject("dslLog").requireArray("copilotPlans").single()
            as PureKotlinJson.JsonObject
        assertEquals("LIVE", liveEntry.requireString("mode"))
        assertTrue(liveEntry.requireObject("ai").requireString("verdict") == "VERIFIED")
    }

    @Test
    fun version21ReverseOrderGeminiRevAThenOfflineRevBExportsAndReadsBothEntries() {
        var state = appliedState("REC-1", AiSource.RECORDED)
        val copilot = OfflineDeterministicCopilotClient()
        val offlinePlan = copilot.evaluate(
            SpatialCopilotRequest.fromState(state, "Simulate Rev B mitigated geometry")
        )
        state = SpatialSpecReducer.reduce(state, offlinePlan.toExecutableAction())
        assertEquals(DesignVariant.REV_B_MITIGATED, state.designVariant)

        val (brief, json) = jsonFor(state)
        assertEquals("2.1", brief.schemaVersion)
        val root = PureKotlinJson.parse(json).asObjectOrThrow("root")
        val plans = root.requireObject("dslLog").requireArray("copilotPlans")
            .map { it as PureKotlinJson.JsonObject }
        assertEquals(2, plans.size)
        val recorded = plans.first { it.fields["ai"] is PureKotlinJson.JsonObject }
        assertEquals("RECORDED", recorded.requireString("mode"))
        val offline = plans.first { it.fields["ai"] is PureKotlinJson.JsonNull }
        assertEquals("OFFLINE", offline.requireString("mode"))
        assertEquals("APPLIED", offline.requireString("decision"))

        val readBack = EngineeringSignOffReader.read(json)
        assertEquals("2.1", readBack.schemaVersion)
        assertEquals(2, readBack.aiEntries!!.size)
        assertEquals(setOf("RECORDED", "OFFLINE"), readBack.aiEntries!!.map { it.mode }.toSet())
    }

    @Test
    fun recordedIsNeverWrittenLiveAndRefusedEntriesKeepTheirDecision() {
        val (_, json) = jsonFor(dismissedState("REC-3", AiSource.RECORDED))
        assertFalse(json.contains("\"mode\": \"LIVE\""))
        assertFalse(json.contains("LIVE · gemini-4-neon"))
        val root = PureKotlinJson.parse(json).asObjectOrThrow("root")
        // Refused, it changed nothing: the file says how the layout on the table was made.
        assertEquals("OFFLINE", root.requireObject("copilot").requireString("mode"))
        assertEquals("OFFLINE · PRESET", root.requireObject("copilot").requireString("badgeLabel"))
        val entry = root.requireObject("dslLog").requireArray("copilotPlans").single()
            as PureKotlinJson.JsonObject
        assertEquals("RECORDED", entry.requireString("mode"))
        val ai = entry.requireObject("ai")
        assertEquals("REJECTED", ai.requireString("verdict"))
        assertTrue(ai.requireArray("refusals").isNotEmpty())
        assertEquals("RECORDED", EngineeringSignOffReader.read(json).aiEntries!!.single().mode)
        assertEquals("INFEASIBLE", entry.requireString("decision"))

        val dismissed = dismissedState("REC-2", AiSource.RECORDED)
        val (_, dismissedJson) = jsonFor(dismissed)
        val dismissedEntry = PureKotlinJson.parse(dismissedJson).asObjectOrThrow("root")
            .requireObject("dslLog").requireArray("copilotPlans").single()
            as PureKotlinJson.JsonObject
        assertEquals("DISMISSED", dismissedEntry.requireString("decision"))
        assertEquals("RECORDED", dismissedEntry.requireString("mode"))
    }

    @Test
    fun judgeCodeIsNeverExportedAndReaderRejectsUnknownVersions() {
        val session = AiSession(phase = AiPhase.READY, judgeCode = "JUDGE-SECRET-42", level = DesignLevel.ALLOW_REDESIGN)
        assertEquals("JUDGE-SECRET-42", session.judgeCode)
        val state = appliedState("REC-1", AiSource.RECORDED)
        val (_, json) = jsonFor(state)
        assertFalse(json.contains("JUDGE-SECRET-42"))
        assertFalse(json.contains("judge", ignoreCase = true))
        assertFalse(json.contains("judge_code", ignoreCase = true))

        val unknown = json.replace("\"schemaVersion\": \"2.1\"", "\"schemaVersion\": \"2.2\"")
        val error = runCatching { EngineeringSignOffReader.read(unknown) }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("2.2"))
    }
}
