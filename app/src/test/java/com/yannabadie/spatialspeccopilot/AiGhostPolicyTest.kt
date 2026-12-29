package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiGhostPolicy
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiGhostPolicyTest {
    /** « NOT HERE »: red said that the box was wrong. It is right, and only what goes past the line is red. The tools keep the colour of the verdict. */
    @Test
    fun aBoxThatOnlyTheTableRefusesIsGreen() {
        val edge = SpatialSpecReducer.reduce(G4Fixtures.livingSeated(), SpatialAction.TranslateOnSurface(-1f, 0f, drag = 1))
        val refused = SpatialSpecReducer.reduce(edge, AiTestFixtures.kept("ASK-1").replay(edge)!!)
        assertTrue(refused.refusedHere)
        assertEquals(listOf(AiGhostPolicy.VERIFIED_COLOR), AiGhostPolicy.evaluate(refused).map { it.color })
        val tools = SpatialSpecReducer.reduce(refused, SpatialAction.SetEngineerTools(true))
        assertEquals(listOf(AiGhostPolicy.REJECTED_COLOR), AiGhostPolicy.evaluate(tools).map { it.color })
    }


    private fun pendingState(id: String, base: SpatialSpecState = SpatialSpecState()): SpatialSpecState {
        val fixture = AiTestFixtures.case(id)
        val action = AiProposalBuilder.build(
            base,
            fixture.exchange,
            fixture.request,
            AiTestFixtures.verified(fixture)
        )
        return SpatialSpecReducer.reduce(base, action)
    }

    private fun assertVec(expected: Vec3, actual: Vec3, delta: Float = 0.0002f) {
        assertEquals("x", expected.x, actual.x, delta)
        assertEquals("y", expected.y, actual.y, delta)
        assertEquals("z", expected.z, actual.z, delta)
    }

    private fun expectedPosition(state: SpatialSpecState, partId: PartId): Vec3 {
        val proposal = state.pendingProposal!!
        val proposed = EffectiveGeometry.boxFor(
            proposal.caseSpec!!,
            partId,
            explodeFactor = 0f,
            designVariant = state.designVariant
        ).centerMeters
        val current = EffectiveGeometry.boxFor(
            EffectiveGeometry.caseForState(state),
            partId,
            explodeFactor = 0f,
            designVariant = state.designVariant
        ).centerMeters
        return state.displayOffsetFor(partId) + proposed - current
    }

    @Test
    fun assembledAndExplodedViewsPlaceBothGhostsExactly() {
        val assembled = pendingState("REC-1")
        val ghosts = AiGhostPolicy.evaluate(assembled)
        assertEquals(listOf(PartId.AVIONICS_BAY, PartId.LIDAR_DOME), ghosts.map { it.partId })
        assertEquals(2, ghosts.size)

        val avn = ghosts.first { it.partId == PartId.AVIONICS_BAY }
        val lidar = ghosts.first { it.partId == PartId.LIDAR_DOME }
        assertVec(Vec3(-0.186f, -0.008f, 0.02f), avn.position)
        assertVec(Vec3(0f, 0.168f, 0f), lidar.position)
        assertVec(Vec3(0.141f, 0.12f, 0.113f), avn.sizeMeters)
        assertVec(Vec3(0.13f, 0.17f, 0.13f), lidar.sizeMeters)
        assertEquals(AiVerdict.VERIFIED, avn.verdict)
        assertEquals("VERIFIED", avn.verdictWord)
        assertEquals(AiGhostPolicy.VERIFIED_COLOR, avn.color)

        val explodedBase = SpatialSpecState(explodeFactor = 0.75f)
        val exploded = pendingState("REC-1", explodedBase)
        val explodedGhosts = AiGhostPolicy.evaluate(exploded)
        assertEquals(2, explodedGhosts.size)
        val explodedAvn = explodedGhosts.first { it.partId == PartId.AVIONICS_BAY }
        val explodedLidar = explodedGhosts.first { it.partId == PartId.LIDAR_DOME }
        assertVec(expectedPosition(exploded, PartId.AVIONICS_BAY), explodedAvn.position)
        assertVec(expectedPosition(exploded, PartId.LIDAR_DOME), explodedLidar.position)
        // Explosion shifts both the drawn part and its ghost by the same vector.
        assertVec(Vec3(-0.2985f, 0.007f, 0.05f), explodedAvn.position)
        assertVec(Vec3(0f, 0.2805f, 0.015f), explodedLidar.position)
    }

    /** « REC-1 » as it was recorded moves the bay only. A box around the turret, which stays, read as a second move. */
    @Test
    fun aPartThatStaysHasNoGhost() {
        val seated = AiTestFixtures.seatedState()
        val asked = SpatialSpecReducer.reduce(seated, AiTestFixtures.recorded("REC-1").replay(seated)!!)
        assertEquals(listOf(PartId.AVIONICS_BAY), asked.pendingProposal!!.ai!!.moves.map { it.partId }.distinct())
        assertEquals(listOf(PartId.AVIONICS_BAY), AiGhostPolicy.evaluate(asked).map { it.partId })
        // A bay already pulled by hand to that very place has none either.
        val there = expectedPosition(asked, PartId.AVIONICS_BAY) - asked.displayOffsetFor(PartId.AVIONICS_BAY)
        val pulled = SpatialSpecReducer.reduce(seated, com.yannabadie.spatialspeccopilot.model.SpatialAction.ManuallyMoveAvionics(there.x, there.y))
        assertEquals(emptyList<PartId>(), AiGhostPolicy.evaluate(SpatialSpecReducer.reduce(pulled, AiTestFixtures.recorded("REC-1").replay(pulled)!!)).map { it.partId })
    }

    @Test
    fun theFrameOfAGhostIsTheTwelveEdgesOfItsBox() {
        val box = Vec3(0.141f, 0.12f, 0.113f)
        val edges = AiGhostPolicy.edges(box)
        assertEquals(12, edges.map { it.first }.distinct().size)
        for ((centre, size) in edges) {
            val sides = listOf(Triple(centre.x, size.x, box.x), Triple(centre.y, size.y, box.y), Triple(centre.z, size.z, box.z))
            val (long, thin) = sides.partition { (_, bar, _) -> bar > 0.01f }
            assertEquals("one long side: $size", 1, long.size)
            for ((at, bar, side) in long) { assertEquals(0f, at, 0f); assertTrue("$bar for $side", bar >= side && bar < side + 0.005f) }
            for ((at, bar, side) in thin) { assertEquals("on the edge", side / 2, kotlin.math.abs(at), 0.00001f); assertTrue(bar in 0.002f..0.005f) }
        }
    }

    @Test
    fun isolatedViewUsesDisplayedOffsetAndHidesIsolatedAwayParts() {
        val isolatedBase = SpatialSpecState(
            isolatedPartIds = listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD)
        )
        val isolated = pendingState("REC-1", isolatedBase)
        val ghosts = AiGhostPolicy.evaluate(isolated)
        assertEquals(listOf(PartId.AVIONICS_BAY), ghosts.map { it.partId })
        assertVec(
            expectedPosition(isolated, PartId.AVIONICS_BAY),
            ghosts.single().position
        )
        // Recentred isolation offset is included, so the ghost is not at the raw case centre.
        assertTrue(
            kotlin.math.abs(ghosts.single().position.x - (-0.186f)) > 0.01f ||
                kotlin.math.abs(ghosts.single().position.y - (-0.008f)) > 0.01f ||
                kotlin.math.abs(ghosts.single().position.z - 0.02f) > 0.01f
        )

        val onlyCore = pendingState(
            "REC-1",
            SpatialSpecState(isolatedPartIds = listOf(PartId.CORE_MANIFOLD))
        )
        assertTrue(AiGhostPolicy.evaluate(onlyCore).isEmpty())
    }

    @Test
    fun sectionCutKeepsWholeGhostAndHidesMaskedParts() {
        val base = pendingState("REC-1")
        val sliced = base.copy(
            sectionCutEnabled = true,
            sectionAxis = SectionAxis.X_LATERAL,
            sectionDepth = 0.10f
        )
        assertTrue(sliced.sectionSliceFor(PartId.AVIONICS_BAY).visible)
        assertTrue(sliced.sectionSliceFor(PartId.AVIONICS_BAY).scaleFraction < 1f)
        assertEquals(false, sliced.sectionSliceFor(PartId.LIDAR_DOME).visible)

        val ghosts = AiGhostPolicy.evaluate(sliced)
        assertEquals(listOf(PartId.AVIONICS_BAY), ghosts.map { it.partId })
        val avn = ghosts.single()
        assertVec(expectedPosition(sliced, PartId.AVIONICS_BAY), avn.position)
        // The ghost keeps the full, unsliced box.
        assertVec(Vec3(0.141f, 0.12f, 0.113f), avn.sizeMeters)

        val fullyMasked = sliced.copy(sectionDepth = 0.0f)
        assertEquals(false, fullyMasked.sectionSliceFor(PartId.AVIONICS_BAY).visible)
        assertTrue(AiGhostPolicy.evaluate(fullyMasked).isEmpty())
    }

    @Test
    fun noGhostForOutOfRangeAndNoPendingProposal() {
        val outOfRange = pendingState("P08-b")
        val ai = outOfRange.pendingProposal?.ai
        assertNotNull(ai)
        assertTrue(ai!!.refusals.contains(AiRefusal.OUT_OF_RANGE))
        assertTrue(AiGhostPolicy.evaluate(outOfRange).isEmpty())

        // Even if a caseSpec were attached, OUT_OF_RANGE forbids drawing a distant ghost.
        val forced = outOfRange.copy(
            pendingProposal = outOfRange.pendingProposal!!.copy(
                caseSpec = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
            )
        )
        assertTrue(AiGhostPolicy.evaluate(forced).isEmpty())

        assertTrue(AiGhostPolicy.evaluate(SpatialSpecState()).isEmpty())
        val offlineProposal = pendingState("REC-1").pendingProposal!!.copy(ai = null)
        assertTrue(AiGhostPolicy.evaluate(SpatialSpecState(pendingProposal = offlineProposal)).isEmpty())
    }

    @Test
    fun atMostTwoGhostsAndVerdictColoursMatchTheWord() {
        for ((id, verdict, color) in listOf(
            Triple("REC-1", AiVerdict.VERIFIED, AiGhostPolicy.VERIFIED_COLOR),
            Triple("REC-2", AiVerdict.PARTIAL, AiGhostPolicy.PARTIAL_COLOR),
            Triple("REC-3", AiVerdict.REJECTED, AiGhostPolicy.REJECTED_COLOR)
        )) {
            val ghosts = AiGhostPolicy.evaluate(pendingState(id))
            assertTrue("$id must produce at most two ghosts", ghosts.size <= 2)
            assertEquals(2, ghosts.size)
            for (ghost in ghosts) {
                assertEquals(verdict, ghost.verdict)
                assertEquals(verdict.name, ghost.verdictWord)
                assertEquals(color, ghost.color)
            }
        }
        assertTrue(AiGhostPolicy.VERIFIED_COLOR.g > AiGhostPolicy.VERIFIED_COLOR.r)
        assertTrue(AiGhostPolicy.PARTIAL_COLOR.r > AiGhostPolicy.PARTIAL_COLOR.b)
        assertTrue(AiGhostPolicy.REJECTED_COLOR.r > AiGhostPolicy.REJECTED_COLOR.g)
        assertEquals(
            AiGhostPolicy.REJECTED_COLOR,
            AiGhostPolicy.colorFor(AiVerdict.REJECTED)
        )
        assertEquals(AiGhostPolicy.PARTIAL_COLOR, AiGhostPolicy.colorFor(AiVerdict.PARTIAL))
        assertEquals(AiGhostPolicy.VERIFIED_COLOR, AiGhostPolicy.colorFor(AiVerdict.VERIFIED))
    }

    @Test
    fun manualAvionicsOffsetIsPreservedAndGhostUsesCurrentCentre() {
        val manualBase = SpatialSpecState(
            manualAvionicsOffsetXMeters = -0.01f,
            manualAvionicsOffsetYMeters = -0.005f
        )
        val manual = pendingState("REC-1", manualBase)
        val ghosts = AiGhostPolicy.evaluate(manual)
        val avn = ghosts.first { it.partId == PartId.AVIONICS_BAY }
        assertVec(expectedPosition(manual, PartId.AVIONICS_BAY), avn.position)
        // The ghost still marks the absolute proposed centre, independent of the manual move.
        assertVec(Vec3(-0.186f, -0.008f, 0.02f), avn.position)
        assertEquals(-0.01f, manual.manualAvionicsOffsetXMeters, 0f)
        assertEquals(-0.005f, manual.manualAvionicsOffsetYMeters, 0f)
    }
}
