package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.ProposalContext
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class G4Cause2ContextJournalTest {
    private val expectedContextFields = setOf(
        "designVariant", "placementMode", "surfaceId", "anchorUuid", "source", "widthMeters", "depthMeters",
        "centerXMeters", "centerZMeters", "elevationYMeters", "contourXZ", "scanNonce",
        "permissionState", "activeCaseId", "caseOverrideKey", "turntableYawDeg", "turntablePitchDeg",
        "assemblyScale", "explodeFactor", "isolatedPartIds", "surfaceOffsetXMeters", "surfaceOffsetZMeters",
        "sectionCutEnabled", "sectionAxis", "sectionDepth",
        "manualAvionicsOffsetXMeters", "manualAvionicsOffsetYMeters"
    )

    private fun contextFields(): Set<String> =
        ProposalContext::class.java.declaredFields
            .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { it.name }
            .toSet()

    private fun clientSourceText(): String {
        val candidates = listOf(
            File("src/main/java/com/yannabadie/spatialspeccopilot/copilot/OfflineGeometryCopilotClient.kt"),
            File("app/src/main/java/com/yannabadie/spatialspeccopilot/copilot/OfflineGeometryCopilotClient.kt")
        )
        return candidates.first { it.isFile }.readText()
    }

    private fun mutateStateField(state: SpatialSpecState, field: String): SpatialSpecState = when (field) {
        "designVariant" -> state.copy(
            designVariant = if (state.designVariant == DesignVariant.REV_A_BASELINE) {
                DesignVariant.REV_B_MITIGATED
            } else {
                DesignVariant.REV_A_BASELINE
            }
        )
        "placementMode" -> state.copy(surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE)
        "surfaceId" -> state.copy(detectedSurface = state.detectedSurface.copy(surfaceId = state.detectedSurface.surfaceId + "-2"))
        "anchorUuid" -> state.copy(detectedSurface = state.detectedSurface.copy(anchorUuid = (state.detectedSurface.anchorUuid ?: "x") + "-2"))
        "source" -> state.copy(detectedSurface = state.detectedSurface.copy(source = SurfaceSource.PLANE_ANCHOR))
        "widthMeters" -> state.copy(detectedSurface = state.detectedSurface.copy(widthMeters = state.detectedSurface.widthMeters + 0.002f))
        "depthMeters" -> state.copy(detectedSurface = state.detectedSurface.copy(depthMeters = state.detectedSurface.depthMeters + 0.002f))
        "centerXMeters" -> state.copy(detectedSurface = state.detectedSurface.copy(centerXMeters = state.detectedSurface.centerXMeters + 0.002f))
        "centerZMeters" -> state.copy(detectedSurface = state.detectedSurface.copy(centerZMeters = state.detectedSurface.centerZMeters + 0.002f))
        "elevationYMeters" -> state.copy(detectedSurface = state.detectedSurface.copy(elevationYMeters = state.detectedSurface.elevationYMeters + 0.002f))
        "contourXZ" -> state.copy(detectedSurface = state.detectedSurface.copy(contourXZ = state.detectedSurface.contourXZ.dropLast(1)))
        "scanNonce" -> state.copy(surfaceScanNonce = state.surfaceScanNonce + 1)
        "permissionState" -> state.copy(surfacePermissionState = SurfacePermissionState.DENIED)
        "activeCaseId" -> state.copy(activeGeometryCaseId = "CASE_ACTIVE_CHANGED")
        "caseOverrideKey" -> state.copy(caseOverrides = mapOf("target_margin_mm" to 3f))
        "turntableYawDeg" -> state.copy(turntableYawDeg = state.turntableYawDeg - 2.5f)
        "turntablePitchDeg" -> state.copy(turntablePitchDeg = state.turntablePitchDeg + 1.5f)
        "assemblyScale" -> state.copy(assemblyScale = state.assemblyScale * 0.95f)
        "explodeFactor" -> state.copy(explodeFactor = if (state.explodeFactor > 0.5f) state.explodeFactor - 0.05f else state.explodeFactor + 0.05f)
        "isolatedPartIds" -> state.copy(isolatedPartIds = listOf(PartId.AVIONICS_BAY))
        "surfaceOffsetXMeters" -> state.copy(surfaceOffsetXMeters = state.surfaceOffsetXMeters + 0.0015f)
        "surfaceOffsetZMeters" -> state.copy(surfaceOffsetZMeters = state.surfaceOffsetZMeters + 0.0015f)
        "sectionCutEnabled" -> state.copy(sectionCutEnabled = !state.sectionCutEnabled)
        "sectionAxis" -> state.copy(sectionAxis = if (state.sectionAxis == SectionAxis.Y_AXIAL) SectionAxis.Z_FORE_AFT else SectionAxis.Y_AXIAL)
        "sectionDepth" -> state.copy(sectionDepth = if (state.sectionDepth > 0.55f) 0.42f else 0.61f)
        "manualAvionicsOffsetXMeters" -> state.copy(manualAvionicsOffsetXMeters = state.manualAvionicsOffsetXMeters + 0.001f)
        "manualAvionicsOffsetYMeters" -> state.copy(manualAvionicsOffsetYMeters = state.manualAvionicsOffsetYMeters + 0.001f)
        else -> throw AssertionError("unmapped context field $field")
    }

    @Test
    fun d3ClientStateFieldsAreCoveredByProposalContextOrJustifiedExceptions() {
        val text = clientSourceText()
        val regex = Regex("""\b(?:roomState|stateForCheck|st|request\.state)\??\.([A-Za-z_][A-Za-z0-9_]*)""")
        val clientFields = regex.findAll(text).map { it.groupValues[1] }.filterNot { it == "copy" || it == "let" }.toSet()
        println("CLIENT_STATE_FIELDS=$clientFields")
        val context = contextFields()
        assertEquals("ProposalContext must carry all 27 frozen fields ($context)", expectedContextFields, context)
        val justifiedExceptions = mapOf(
            "detectedSurface" to "covered by the explicit surface fields (surfaceId, anchor, source, size, centre, elevation, contour, placementMode)",
            "caseOverrides" to "covered by caseOverrideKey in ProposalContext"
        )
        val unexplained = clientFields.filter { field ->
            field !in context && field !in justifiedExceptions.keys
        }
        assertTrue(
            "client fields not covered by ProposalContext or justified list: $unexplained",
            unexplained.isEmpty()
        )
        assertTrue("manual moves must be context fields", context.containsAll(
            listOf("manualAvionicsOffsetXMeters", "manualAvionicsOffsetYMeters")
        ))
    }

    @Test
    fun d3EveryContextFieldChangeInvalidatesPendingProposalWithRefusedEntry() {
        val base = G4Fixtures.livingSeated()
        val proposed = G3Fixtures.proposeAlpha(base)
        val pending = proposed.pendingProposal
        assertNotNull("ALPHA must leave a pending proposal", pending)
        val originalContext = ProposalContext.from(base)
        val checker = expectedContextFields.sorted().map { field ->
            val mutatedBase = mutateStateField(base, field)
            val changed = ProposalContext.from(mutatedBase) != originalContext
            val mutatedProposal = mutateStateField(proposed, field)
            val after = SpatialSpecReducer.reduce(mutatedProposal, SpatialAction.ToggleAdvancedDrawer)
            val invalidated = after.pendingProposal == null
            val refused = after.intentLog.any {
                it.intentId == pending!!.intentId && it.decision == "REFUSED"
            }
            Triple(field, changed, invalidated && refused)
        }
        val failures = checker.filterNot { it.second && it.third }
        assertTrue(
            "fields whose change did not invalidate with REFUSED: " + failures.joinToString(", "),
            failures.isEmpty()
        )
    }

    @Test
    fun propertyJPendingProposalNeverDroppedWithoutAppliedOrRefusedEntry() {
        val start = G4Fixtures.livingSeated()
        val proposed = G3Fixtures.proposeAlpha(start)
        val pending = proposed.pendingProposal!!
        val failures = ArrayList<String>()
        G4Fixtures.representativeActions(proposed).forEach { spec ->
            val after = SpatialSpecReducer.reduce(proposed, spec.action)
            if (after.pendingProposal == null) {
                val explicitDismiss = spec.action is SpatialAction.DismissCopilotProposal
                val traced = after.intentLog.any {
                    it.intentId == pending.intentId && (
                        it.decision == "APPLIED" || it.decision == "REFUSED" ||
                            (explicitDismiss && it.decision == "DISMISSED")
                        )
                }
                if (!traced) {
                    failures += "${spec.action.toDslString()} dropped pending ${pending.intentId} without intent entry " +
                        "(log=${after.intentLog.map { it.intentId + ":" + it.decision }})"
                }
            }
        }
        assertTrue("property J dropped proposals (${failures.size}):\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun propertyJActiveAppliedCaseSurvivesInvalidationBurst() {
        val start = G4Fixtures.livingSeated()
        val alpha = G3Fixtures.confirmProposal(start, "diagnose case ALPHA")
        assertTrue("ALPHA applied entry present", alpha.intentLog.any { it.caseId == "ALPHA" && it.decision == "APPLIED" })
        var current = alpha
        repeat(8) {
            current = G3Fixtures.proposeAlpha(current, "diagnose case BETA")
            assertNotNull("BETA proposal pending", current.pendingProposal)
            current = SpatialSpecReducer.reduce(current, SpatialAction.RequestSurfaceScan)
            assertNull("scan invalidates pending proposal", current.pendingProposal)
        }
        val kept = current.intentLog.any { it.caseId == "ALPHA" && it.decision == "APPLIED" }
        assertTrue(
            "active ALPHA APPLIED entry evicted by refused burst: ${current.intentLog.map { it.caseId to it.decision }}",
            kept
        )
        assertEquals(6, current.intentLog.size)
        assertTrue("journal cap must not drop active case entry", current.intentLog.count { it.caseId == "ALPHA" && it.decision == "APPLIED" } >= 1)
    }

    @Test
    fun d6SelectingSamePartRepeatedlyIsNotAMutation() {
        var s = G4Fixtures.livingSeated()
        val beforeLog = s.dslCommandLog
        repeat(5) { s = SpatialSpecReducer.reduce(s, SpatialAction.SelectPart(PartId.AVIONICS_BAY)) }
        assertEquals("same-part reselection must not append mutations", beforeLog, s.dslCommandLog)
        val selectedOther = SpatialSpecReducer.reduce(s, SpatialAction.SelectPart(PartId.CORE_MANIFOLD))
        assertTrue(selectedOther.dslCommandLog.size > beforeLog.size)
        assertTrue(selectedOther.dslCommandLog.last().contains("CORE_MANIFOLD"))
        assertFalse(selectedOther.dslCommandLog.last().contains("AVIONICS_BAY"))
    }
}
