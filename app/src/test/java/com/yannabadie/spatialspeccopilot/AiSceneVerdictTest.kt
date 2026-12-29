package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode
import com.yannabadie.spatialspeccopilot.model.SceneGapLine
import com.yannabadie.spatialspeccopilot.model.SceneVerdict
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SceneVerdictTone
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.contourTone
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSceneVerdictTest {

    private fun pendingState(
        id: String,
        source: AiSource,
        view: AiView = AiView.NONE,
        state: SpatialSpecState = AiTestFixtures.seatedState()
    ): SpatialSpecState {
        val fixture = AiTestFixtures.case(id, source = source, view = view)
        val action = AiProposalBuilder.build(
            state,
            fixture.exchange,
            fixture.request,
            AiTestFixtures.verified(fixture)
        )
        return SpatialSpecReducer.reduce(state, action)
    }

    @Test
    fun verifiedPendingProposalShowsGreenVerdictAndSourceBadge() {
        val state = pendingState("REC-1", AiSource.LIVE)
        val verdict = SceneVerdictPolicy.evaluate(state)
        assertTrue(verdict.visible)
        assertEquals(SceneVerdictTone.GREEN, verdict.tone)
        assertEquals("VERIFIED · all clearances pass", verdict.primary)
        // « All clearances » and one number: both gaps are given, as under « FITS THE TABLE ».
        assertEquals("LIVE · gemini-4-neon", verdict.secondary)
        assertEquals(listOf("cable gap 45.5 mm · OK" to true, "LiDAR gap 31.0 mm · OK" to true), verdict.gaps.map { it.text to it.ok })
    }

    @Test
    fun partialPendingProposalWithMoveShowsAmberExistingRuleShort() {
        val state = pendingState("REC-2", AiSource.RECORDED)
        val verdict = SceneVerdictPolicy.evaluate(state)
        assertTrue(verdict.visible)
        assertEquals(SceneVerdictTone.AMBER, verdict.tone)
        assertEquals("PARTIAL · existing rule still short", verdict.primary)
        assertEquals("RECORDED · gemini-4-neon", verdict.secondary)
        assertEquals(listOf("cable gap 31.5 mm · OK" to true, "LiDAR gap 13.0 mm · needs 25" to false), verdict.gaps.map { it.text to it.ok })
    }

    @Test
    fun partialPendingProposalWithoutMoveShowsAlreadyMet() {
        val state = pendingState("P09-c", AiSource.RECORDED)
        val verdict = SceneVerdictPolicy.evaluate(state)
        assertTrue(verdict.visible)
        assertEquals(SceneVerdictTone.AMBER, verdict.tone)
        assertEquals("PARTIAL · already met, nothing to move", verdict.primary)
        assertEquals("RECORDED · gemini-4-neon", verdict.secondary)
        assertEquals(listOf("cable gap 19.5 mm · needs 30" to false, "LiDAR gap 5.0 mm · needs 25" to false), verdict.gaps.map { it.text to it.ok })
    }

    @Test
    fun rejectedPendingProposalShowsRedNothingChanged() {
        val state = pendingState("REC-3", AiSource.RECORDED)
        val verdict = SceneVerdictPolicy.evaluate(state)
        assertTrue(verdict.visible)
        assertEquals(SceneVerdictTone.RED, verdict.tone)
        assertEquals("REJECTED · nothing was changed", verdict.primary)
        assertEquals(
            "RECORDED · gemini-4-neon — LiDAR turret ↔ avionics bay 83.0 mm (needs 110)",
            verdict.secondary
        )
        // Its sentence says which gap stops it; two strips would show a gap that passes next to « REJECTED ».
        assertEquals(emptyList<SceneGapLine>(), verdict.gaps)
    }

    private fun signOf(answer: AiTestFixtures.CaseFixture, state: SpatialSpecState = AiTestFixtures.seatedState()): Pair<DiagnosisProposal, SceneVerdict> {
        val received = SpatialSpecReducer.reduce(
            state,
            AiProposalBuilder.build(state, answer.exchange, answer.request, AiTestFixtures.verified(answer))
        )
        return received.pendingProposal!! to SceneVerdictPolicy.evaluate(received)
    }

    /** Both gaps are asked for, and only the one under the turret cannot be reached. */
    private val tooFarBelow: AiTestFixtures.CaseFixture = AiTestFixtures.case("REC-1").let { answer ->
        answer.copy(
            exchange = answer.exchange.copy(sentence = "Give the avionics bay at least 45 mm from the core and at least 110 mm below the LiDAR dome."),
            request = answer.request.copy(
                moves = listOf(AiMove(PartId.AVIONICS_BAY, -26.0, -70.0, 0.0), AiMove(PartId.LIDAR_DOME, 0.0, 8.0, 0.0)),
                rules = answer.request.rules.let { (beside, below) -> listOf(beside, below.copy(minGapMm = 110.0)) }
            )
        )
    }

    @Test
    fun aRefusedAnswerSaysWhatFails() {
        val otherOrder = tooFarBelow.copy(request = tooFarBelow.request.copy(rules = tooFarBelow.request.rules.reversed()))
        val revB = AiTestFixtures.seatedState().copy(designVariant = DesignVariant.REV_B_MITIGATED)
        val saucer = AiTestFixtures.seatedState(AiTestFixtures.roundTable(0.12f, "PICO-MESH-SAUCER"))
        fun bayMoved(dyMm: Double) = AiTestFixtures.case("T2").let { it.copy(request = it.request.copy(moves = listOf(AiMove(PartId.AVIONICS_BAY, 0.0, dyMm, 0.0)))) }
        val said = mapOf(
            "the second gap asked for" to signOf(tooFarBelow),
            "the first one" to signOf(otherOrder),
            "a gap of the plan, made worse" to signOf(AiTestFixtures.case("T1")),
            "the other gap of the plan, made worse" to signOf(bayMoved(3.0)),
            "no gap brought up to its rule" to signOf(bayMoved(-5.0)),
            "nothing better" to signOf(AiTestFixtures.case("T2")),
            "a length left out" to signOf(AiTestFixtures.case("T3")),
            "too far for the bracket" to signOf(AiTestFixtures.case("P08-b")),
            "too far for any redesign" to signOf(bayMoved(-300.0)),
            "a tiny table" to signOf(AiTestFixtures.case("REC-1"), saucer),
            "Rev B on the table" to signOf(AiTestFixtures.case("REC-1"), revB)
        ).mapValues { (_, answer) -> answer.second }
        assertEquals(setOf("REJECTED · nothing was changed"), said.values.map { it.primary }.toSet())
        assertEquals(
            mapOf(
                "the second gap asked for" to "LiDAR turret ↔ avionics bay 83.0 mm (needs 110)",
                "the first one" to "LiDAR turret ↔ avionics bay 83.0 mm (needs 110)",
                "a gap of the plan, made worse" to "avionics bay ↔ core manifold 14.5 mm (needs 30)",
                "the other gap of the plan, made worse" to "LiDAR turret ↔ avionics bay 2.0 mm (needs 25)",
                "no gap brought up to its rule" to "LiDAR turret ↔ avionics bay 10.0 mm (needs 25)",
                "nothing better" to "avionics bay ↔ core manifold 19.5 mm (needs 30)",
                "a length left out" to "a length of your sentence is not in the answer",
                "too far for the bracket" to "a part would go beyond the bracket limits",
                "too far for any redesign" to "a part would go beyond the design limits",
                "a tiny table" to "this does not fit on your table",
                "Rev B on the table" to AiProposalBuilder.REV_B_REFUSAL_REASON
            ),
            said.mapValues { (_, sign) -> sign.secondary?.removePrefix("LIVE · gemini-4-neon — ") }
        )
    }

    /** Every answer of the contract, on every view, table and revision: a gap written in red is short, and it is one the card refuses. */
    @Test
    fun aRefusedAnswerNeverQuotesAGapThatPasses() {
        val quote = Regex("""^LIVE · gemini-4-neon — .* ([0-9.]+) mm \(needs ([0-9.]+)\)$""")
        val answers = AiTestFixtures.caseIds.flatMap { id -> AiView.entries.map { AiTestFixtures.case(id, view = it) } } + tooFarBelow
        val wrong = mutableSetOf<String>()
        var quoted = 0
        var others = 0
        for (width in listOf(1.564f, 0.995f, 0.50f, 0.318f, 0.12f)) for (variant in DesignVariant.entries) for (answer in answers) {
            val state = AiTestFixtures.seatedState(AiTestFixtures.roundTable(width, "PICO-MESH-ROUND")).copy(designVariant = variant)
            val (proposal, sign) = signOf(answer, state)
            if (sign.tone != SceneVerdictTone.RED) continue
            val numbers = quote.find(sign.secondary!!)?.groupValues?.drop(1)?.map { it.toFloat() }
            if (numbers == null) {
                others++
                continue
            }
            quoted++
            val (gap, needed) = numbers
            val refused = proposal.findings.any {
                it.status != ConstraintStatus.PASS && abs(it.measuredGapMm - gap) < 0.06f && abs(it.requiredMm - needed) < 0.06f
            }
            if (gap >= needed || !refused) wrong += "${answer.id} ${proposal.ai!!.refusals}: ${sign.secondary}"
        }
        assertEquals("$quoted gaps, $others other reasons", emptySet<String>(), wrong)
        assertTrue("$quoted gaps, $others other reasons", quoted > 100 && others > 100)
    }

    @Test
    fun requestedIsolationOnFittingTableShowsAmberShowingAfterApply() {
        val state = AiTestFixtures.seatedState(AiTestFixtures.roundTable(1.564f, "PICO-MESH-LIVING"))
        val pending = pendingState("REC-1", AiSource.LIVE, AiView.ISOLATE, state)
        val pendingVerdict = SceneVerdictPolicy.evaluate(pending)
        assertEquals("VERIFIED · all clearances pass", pendingVerdict.primary)
        assertEquals(SceneVerdictTone.GREEN, pendingVerdict.tone)

        val plan = pending.pendingProposal?.roomPlan
        assertNotNull(plan)
        assertEquals(RoomPlanViewMode.ISOLATE, plan!!.viewMode)
        assertFalse(plan.isolationForcedByRoom)
        assertEquals(RoomPlanContourTone.AMBER, plan.contourTone())

        val applied = SpatialSpecReducer.reduce(pending, SpatialAction.ConfirmCopilotProposal)
        assertEquals(RoomPlanContourTone.AMBER, applied.lastAppliedRoomPlan?.contourTone())
        val verdict = SceneVerdictPolicy.evaluate(applied)
        assertTrue(verdict.visible)
        assertEquals("Showing avionics bay + core manifold", verdict.primary)
        assertEquals(SceneVerdictTone.AMBER, verdict.tone)
    }

    @Test
    fun forcedIsolationStaysRedTooSmall() {
        val tiny = AiTestFixtures.roundTable(0.318f, "PICO-MESH-BEDSIDE")
        val state = AiTestFixtures.seatedState(tiny)
        val pending = pendingState("REC-1", AiSource.RECORDED, AiView.EXPLODE, state)
        val plan = pending.pendingProposal?.roomPlan
        assertNotNull(plan)
        assertEquals(RoomPlanViewMode.ISOLATE, plan!!.viewMode)
        assertTrue(plan.isolationForcedByRoom)
        assertEquals(RoomPlanContourTone.RED, plan.contourTone())

        val applied = SpatialSpecReducer.reduce(pending, SpatialAction.ConfirmCopilotProposal)
        val verdict = SceneVerdictPolicy.evaluate(applied)
        assertEquals(SceneVerdictTone.RED, verdict.tone)
        assertEquals("the pair is too wide for this table: one part is kept, and the approved plan settled its gaps", "TOO SMALL · showing 1 of 5 parts · all gaps pass", verdict.primary)
    }

    @Test
    fun requestedIsolationStaysAmberAfterRotateScaleAndSectionCut() {
        val state = AiTestFixtures.seatedState(AiTestFixtures.roundTable(1.564f, "PICO-MESH-LIVING"))
        val pending = pendingState("REC-1", AiSource.RECORDED, AiView.ISOLATE, state)
        val applied = SpatialSpecReducer.reduce(pending, SpatialAction.ConfirmCopilotProposal)
        assertNotNull(applied.lastAppliedRoomPlan)

        val rotated = SpatialSpecReducer.reduce(applied, SpatialAction.RotateTurntable(15f))
        assertNull(rotated.lastAppliedRoomPlan)
        val rotatedVerdict = SceneVerdictPolicy.evaluate(rotated)
        assertEquals(SceneVerdictTone.AMBER, rotatedVerdict.tone)
        assertEquals("Showing avionics bay + core manifold", rotatedVerdict.primary)

        val scaled = SpatialSpecReducer.reduce(applied, SpatialAction.SetAssemblyScale(0.9f))
        assertNull(scaled.lastAppliedRoomPlan)
        val scaledVerdict = SceneVerdictPolicy.evaluate(scaled)
        assertEquals(SceneVerdictTone.AMBER, scaledVerdict.tone)
        assertEquals("Showing avionics bay + core manifold", scaledVerdict.primary)

        val sectioned = SpatialSpecReducer.reduce(applied, SpatialAction.SetSectionCut(true))
        assertNull(sectioned.lastAppliedRoomPlan)
        val sectionedVerdict = SceneVerdictPolicy.evaluate(sectioned)
        assertEquals(SceneVerdictTone.AMBER, sectionedVerdict.tone)
        assertEquals("the cut leaves the bay", listOf(PartId.AVIONICS_BAY), sectioned.renderedVisiblePartIds)
        assertEquals("Showing avionics bay only", sectionedVerdict.primary)
    }

    @Test
    fun forcedIsolationOnTinyTableStaysRedAfterRotate() {
        val tiny = AiTestFixtures.roundTable(0.318f, "PICO-MESH-BEDSIDE")
        val state = AiTestFixtures.seatedState(tiny)
        val pending = pendingState("REC-1", AiSource.RECORDED, AiView.EXPLODE, state)
        val applied = SpatialSpecReducer.reduce(pending, SpatialAction.ConfirmCopilotProposal)
        assertTrue(applied.lastAppliedRoomPlan!!.isolationForcedByRoom)

        val rotated = SpatialSpecReducer.reduce(applied, SpatialAction.RotateTurntable(15f))
        assertNull(rotated.lastAppliedRoomPlan)
        val rotatedVerdict = SceneVerdictPolicy.evaluate(rotated)
        assertEquals(SceneVerdictTone.RED, rotatedVerdict.tone)
        assertEquals("the pair is too wide for this table: one part is kept, and the approved plan settled its gaps", "TOO SMALL · showing 1 of 5 parts · all gaps pass", rotatedVerdict.primary)
    }

    @Test
    fun forcedIsolationOnHalfMeterRoundTableStaysRedAfterSectionAndRotate() {
        val table = AiTestFixtures.roundTable(0.50f, "PICO-MESH-SIDE")
        val state = AiTestFixtures.seatedState(table)
        val pending = pendingState("REC-1", AiSource.RECORDED, AiView.ISOLATE, state)
        val applied = SpatialSpecReducer.reduce(pending, SpatialAction.ConfirmCopilotProposal)
        assertTrue(applied.lastAppliedRoomPlan!!.isolationForcedByRoom)
        assertEquals(SceneVerdictTone.RED, SceneVerdictPolicy.evaluate(applied).tone)
        assertEquals(
            "TOO SMALL · showing 2 of 5 parts · all gaps pass",
            SceneVerdictPolicy.evaluate(applied).primary
        )

        val sectioned = SpatialSpecReducer.reduce(applied, SpatialAction.SetSectionCut(true))
        assertNull(sectioned.lastAppliedRoomPlan)
        assertEquals(SceneVerdictTone.RED, SceneVerdictPolicy.evaluate(sectioned).tone)
        assertEquals("the cut leaves the bay", listOf(PartId.AVIONICS_BAY), sectioned.renderedVisiblePartIds)
        assertEquals(
            "TOO SMALL · showing 1 of 5 parts · all gaps pass",
            SceneVerdictPolicy.evaluate(sectioned).primary
        )

        val rotated = SpatialSpecReducer.reduce(applied, SpatialAction.RotateTurntable(15f))
        assertNull(rotated.lastAppliedRoomPlan)
        assertEquals(SceneVerdictTone.RED, SceneVerdictPolicy.evaluate(rotated).tone)
        assertEquals(
            "TOO SMALL · showing 2 of 5 parts · all gaps pass",
            SceneVerdictPolicy.evaluate(rotated).primary
        )
    }

    @Test
    fun offlineAlphaForcedIsolationOnHalfMeterRoundTableStaysRedAfterSectionAndRotate() {
        val table = AiTestFixtures.roundTable(0.50f, "PICO-MESH-SIDE")
        val state = AiTestFixtures.seatedState(table)
        val response = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(state, "diagnose case ALPHA")
        )
        val propose = SpatialAction.ProposeCopilotPlan(
            response.computedProposal!!,
            response.caseSpec!!,
            response.caseOverrides
        )
        val pending = SpatialSpecReducer.reduce(state, propose)
        val applied = SpatialSpecReducer.reduce(pending, SpatialAction.ConfirmCopilotProposal)
        assertTrue(applied.lastAppliedRoomPlan!!.isolationForcedByRoom)
        assertEquals(SceneVerdictTone.RED, SceneVerdictPolicy.evaluate(applied).tone)
        assertEquals(
            "TOO SMALL · showing the 2 parts in worst conflict",
            SceneVerdictPolicy.evaluate(applied).primary
        )

        val sectioned = SpatialSpecReducer.reduce(applied, SpatialAction.SetSectionCut(true))
        assertNull(sectioned.lastAppliedRoomPlan)
        assertEquals(SceneVerdictTone.RED, SceneVerdictPolicy.evaluate(sectioned).tone)
        assertEquals("the cut leaves the bay", listOf(PartId.AVIONICS_BAY), sectioned.renderedVisiblePartIds)
        assertEquals(
            "TOO SMALL · showing the part in worst conflict",
            SceneVerdictPolicy.evaluate(sectioned).primary
        )

        val rotated = SpatialSpecReducer.reduce(applied, SpatialAction.RotateTurntable(15f))
        assertNull(rotated.lastAppliedRoomPlan)
        assertEquals(SceneVerdictTone.RED, SceneVerdictPolicy.evaluate(rotated).tone)
        assertEquals(
            "TOO SMALL · showing the 2 parts in worst conflict",
            SceneVerdictPolicy.evaluate(rotated).primary
        )
    }

    @Test
    fun requestedIsolationAtReducedScaleOnHalfMeterTableStaysAmber() {
        val table = AiTestFixtures.roundTable(0.50f, "PICO-MESH-SIDE")
        val state = AiTestFixtures.seatedState(table, scale = 0.70f)
        val pending = pendingState("REC-1", AiSource.RECORDED, AiView.ISOLATE, state)
        val applied = SpatialSpecReducer.reduce(pending, SpatialAction.ConfirmCopilotProposal)
        assertFalse(applied.lastAppliedRoomPlan!!.isolationForcedByRoom)
        assertEquals(SceneVerdictTone.AMBER, SceneVerdictPolicy.evaluate(applied).tone)
        assertEquals(
            "Showing avionics bay + core manifold",
            SceneVerdictPolicy.evaluate(applied).primary
        )

        val sectioned = SpatialSpecReducer.reduce(applied, SpatialAction.SetSectionCut(true))
        assertNull(sectioned.lastAppliedRoomPlan)
        assertEquals(SceneVerdictTone.AMBER, SceneVerdictPolicy.evaluate(sectioned).tone)
        assertEquals("the cut leaves the bay", listOf(PartId.AVIONICS_BAY), sectioned.renderedVisiblePartIds)
        assertEquals(
            "Showing avionics bay only",
            SceneVerdictPolicy.evaluate(sectioned).primary
        )

        val rotated = SpatialSpecReducer.reduce(applied, SpatialAction.RotateTurntable(15f))
        assertNull(rotated.lastAppliedRoomPlan)
        assertEquals(SceneVerdictTone.AMBER, SceneVerdictPolicy.evaluate(rotated).tone)
        assertEquals(
            "Showing avionics bay + core manifold",
            SceneVerdictPolicy.evaluate(rotated).primary
        )
    }

    @Test
    fun forcedIsolationOnRect53TableStaysRedAfterSectionCut() {
        val rect = AiTestFixtures.table(width = 0.58f, depth = 0.58f * 0.6f, id = "PICO-MESH-RECT")
        val state = AiTestFixtures.seatedState(rect)
        val pending = pendingState("REC-1", AiSource.RECORDED, AiView.ISOLATE, state)
        val applied = SpatialSpecReducer.reduce(pending, SpatialAction.ConfirmCopilotProposal)
        assertTrue(applied.lastAppliedRoomPlan!!.isolationForcedByRoom)
        assertEquals(SceneVerdictTone.RED, SceneVerdictPolicy.evaluate(applied).tone)

        val sectioned = SpatialSpecReducer.reduce(applied, SpatialAction.SetSectionCut(true))
        assertNull(sectioned.lastAppliedRoomPlan)
        assertEquals(SceneVerdictTone.RED, SceneVerdictPolicy.evaluate(sectioned).tone)
        assertEquals("the cut leaves the bay", listOf(PartId.AVIONICS_BAY), sectioned.renderedVisiblePartIds)
        assertEquals(
            "TOO SMALL · showing 1 of 5 parts · all gaps pass",
            SceneVerdictPolicy.evaluate(sectioned).primary
        )
    }

    @Test
    fun clearingIsolationClearsRememberedForcedFlag() {
        val table = AiTestFixtures.roundTable(0.50f, "PICO-MESH-SIDE")
        val state = AiTestFixtures.seatedState(table)
        val pending = pendingState("REC-1", AiSource.RECORDED, AiView.ISOLATE, state)
        val applied = SpatialSpecReducer.reduce(pending, SpatialAction.ConfirmCopilotProposal)
        assertEquals(true, applied.lastAppliedIsolationForced)

        val sectioned = SpatialSpecReducer.reduce(applied, SpatialAction.SetSectionCut(true))
        assertEquals(true, sectioned.lastAppliedIsolationForced)
        val rotated = SpatialSpecReducer.reduce(applied, SpatialAction.RotateTurntable(15f))
        assertEquals(true, rotated.lastAppliedIsolationForced)

        val cleared = SpatialSpecReducer.reduce(applied, SpatialAction.SetIsolation(emptyList()))
        assertNull(cleared.lastAppliedIsolationForced)
    }
}
