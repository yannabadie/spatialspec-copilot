package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffBrief
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneRuntimeCapabilities
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal object G3Fixtures {
    fun contour(cx: Float, cz: Float, rx: Float, rz: Float): List<SurfaceContourPoint> =
        (0 until 32).map { index ->
            val angle = (index.toDouble() / 32.0) * Math.PI * 2.0
            SurfaceContourPoint(
                cx + (kotlin.math.cos(angle) * rx).toFloat(),
                cz + (kotlin.math.sin(angle) * rz).toFloat()
            )
        }

    fun table(
        width: Float = 1.564f,
        depth: Float = 0.927f,
        cx: Float = 0.12f,
        cz: Float = -0.416f,
        contour: Boolean = true,
        id: String = "PICO-MESH-G3",
        anchor: String = "g3-anchor"
    ) = DetectedHorizontalSurface(
        surfaceId = id,
        mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        semanticLabel = "TABLE",
        elevationYMeters = 0.542f,
        centerXMeters = cx,
        centerZMeters = cz,
        widthMeters = width,
        depthMeters = depth,
        anchorUuid = anchor,
        source = SurfaceSource.MESH_ANCHOR,
        contourXZ = if (contour) contour(cx, cz, width * 0.5f, depth * 0.5f) else emptyList()
    )

    fun caps() = SceneRuntimeCapabilities(
        isSpatialPlatform = true,
        isSpatialEmulator = true,
        hasSpatialDataPermission = true,
        planeTrackingState = "RUNNING",
        meshTrackingState = "RUNNING",
        eyeTrackingSupport = "WITHOUT_PERMISSION",
        handTrackingSupport = "WITHOUT_PERMISSION",
        hmdTrackingSupport = "SUPPORTED",
        detectedNativePlanes = 97,
        detectedNativeMeshes = 69,
        discoveryState = SurfaceDiscoveryState.TABLE_READY,
        tableAnchorsDetected = 1,
        nearestTableDistanceMeters = 0.43f
    )

    fun seated(
        surface: DetectedHorizontalSurface = table(),
        variant: DesignVariant = DesignVariant.REV_A_BASELINE
    ) = SpatialSpecState(
        designVariant = variant,
        detectedSurface = surface,
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
        surfaceCandidates = listOf(surface),
        selectedSurfaceCandidateId = surface.surfaceId,
        surfaceCapabilities = caps(),
        surfaceViewerPoseAvailable = true,
        surfaceViewerX = 0f,
        surfaceViewerZ = -0.256f
    )

    fun proposeAlpha(s: SpatialSpecState, prompt: String = "diagnose case ALPHA"): SpatialSpecState {
        val r = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(s, prompt))
        return SpatialSpecReducer.reduce(
            s,
            SpatialAction.ProposeCopilotPlan(r.computedProposal!!, r.caseSpec!!, r.caseOverrides)
        )
    }

    fun confirmProposal(s: SpatialSpecState, prompt: String = "diagnose case ALPHA"): SpatialSpecState {
        val proposed = proposeAlpha(s, prompt)
        return SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
    }

    fun callNoArg(target: Any, name: String): Any? {
        val method = target.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 0 }
            ?: throw AssertionError("missing method $name on ${target.javaClass.name}")
        return method.invoke(target)
    }

    fun callStatic(className: String, methodName: String, vararg args: Any?): Any? {
        val cls = Class.forName(className)
        val instance = cls.fields.firstOrNull { it.name == "INSTANCE" }?.get(null)
        val methods = cls.methods.filter { it.name == methodName && it.parameterCount == args.size }
        val method = methods.firstOrNull()
            ?: throw AssertionError("missing method $methodName/${args.size} on $className")
        return if (instance != null) method.invoke(instance, *args) else method.invoke(null, *args)
    }
}

class A1ProposalContextTest {
    @Test
    fun reselectingSameTableInvalidatesFloatingProposal() {
        val t = G3Fixtures.table(0.318f, 0.318f)
        val seated = SpatialSpecReducer.reduce(G3Fixtures.seated(t), SpatialAction.SnapToSurface(t))
        val floating = SpatialSpecReducer.reduce(seated, SpatialAction.FloatInStage)
        val p = G3Fixtures.proposeAlpha(floating)
        assertEquals(false, p.pendingProposal?.roomPlan?.available)
        val r = SpatialSpecReducer.reduce(p, SpatialAction.SelectSurfaceCandidate(t.surfaceId))
        val c = SpatialSpecReducer.reduce(r, SpatialAction.ConfirmCopilotProposal)
        assertTrue(r.isSurfaceLocked)
        assertNull("mode change back to the same table must invalidate the floating proposal", r.pendingProposal)
        assertEquals(r.activeGeometryCaseId, c.activeGeometryCaseId)
        assertEquals(r.dslCommandLog, c.dslCommandLog)
        assertFalse(c.intentLog.any { it.decision == "APPLIED" })
    }

    @Test
    fun delayedResponseAfterScanPermissionAnchorOrContourChangeIsRejected() {
        val base = G3Fixtures.seated(G3Fixtures.table())
        val response = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(base, "diagnose case ALPHA")
        )
        assertNotNull(response.computedProposal)
        val action = SpatialAction.ProposeCopilotPlan(
            response.computedProposal!!,
            response.caseSpec!!,
            response.caseOverrides
        )
        val changes = listOf(
            "rescan" to SpatialAction.RequestSurfaceScan,
            "denied" to SpatialAction.UpdateSurfacePermissionState(
                com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState.DENIED
            ),
            "permission-lost" to SpatialAction.SurfacePermissionLost,
            "same-id-anchor" to SpatialAction.SyncDetectedSurface(
                base.detectedSurface.copy(anchorUuid = "other-anchor")
            ),
            "same-id-no-contour" to SpatialAction.SyncDetectedSurface(
                base.detectedSurface.copy(contourXZ = emptyList())
            )
        )
        changes.forEach { (label, change) ->
            val changed = SpatialSpecReducer.reduce(base, change)
            val proposed = SpatialSpecReducer.reduce(changed, action)
            assertNull("delayed response must be rejected after $label", proposed.pendingProposal)
            val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
            assertFalse("no APPLIED after $label", confirmed.intentLog.any { it.decision == "APPLIED" })
            assertEquals("no geometry mutation after $label", proposed.activeGeometryCaseId, confirmed.activeGeometryCaseId)
        }
        val scanned = SpatialSpecReducer.reduce(base, SpatialAction.RequestSurfaceScan)
        val applied = SpatialSpecReducer.reduce(
            SpatialSpecReducer.reduce(
                G3Fixtures.proposeAlpha(base),
                SpatialAction.RequestSurfaceScan
            ),
            SpatialAction.ConfirmCopilotProposal
        )
        assertNull(applied.pendingProposal)
        assertEquals("a user rescan increments the frozen scan nonce once", 1, scanned.surfaceScanNonce)
        assertEquals("the stale proposal request cannot apply after a rescan", 0, applied.dslCommandLog.size)
    }

    @Test
    fun noTablePlanNeverAppliesOnNativeTable() {
        val t = G3Fixtures.table(0.318f, 0.318f)
        val floating = SpatialSpecState(
            designVariant = DesignVariant.REV_A_BASELINE,
            detectedSurface = t,
            surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
            surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
            surfaceCandidates = listOf(t),
            selectedSurfaceCandidateId = t.surfaceId
        )
        val proposed = G3Fixtures.proposeAlpha(floating)
        assertEquals(false, proposed.pendingProposal?.roomPlan?.available)
        val native = SpatialSpecReducer.reduce(proposed, SpatialAction.SelectSurfaceCandidate(t.surfaceId))
        assertNull("a plan computed without a table must not survive on a native table", native.pendingProposal)
        // Even a stale object attached after the fact must be refused atomically.
        val forced = G3Fixtures.seated(t).copy(pendingProposal = proposed.pendingProposal)
        val before = forced.dslCommandLog
        val result = SpatialSpecReducer.reduce(forced, SpatialAction.ConfirmCopilotProposal)
        assertFalse(result.intentLog.any { it.decision == "APPLIED" })
        assertEquals(before, result.dslCommandLog)
        assertNull(result.pendingProposal)
    }

    @Test
    fun actionClassificationIsExhaustiveAndCoversEachCategory() {
        val categories = listOf(
            SpatialAction.SetExplodeFactor(0.2f),
            SpatialAction.RotateTurntable(-30f),
            SpatialAction.ToggleSectionCut,
            SpatialAction.ProposeCopilotPlan(
                DiagnosisProposal(
                    status = com.yannabadie.spatialspeccopilot.model.DiagnosisStatus.CANDIDATE,
                    actions = emptyList(), headline = "h", rationale = "r", findings = emptyList()
                ),
                com.yannabadie.spatialspeccopilot.model.EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
            ),
            SpatialAction.FloatInStage,
            SpatialAction.UpdateHoverFocus(null),
            SpatialAction.ResetWorkspace
        )
        val seen = categories.map {
            G3Fixtures.callStatic(
                "com.yannabadie.spatialspeccopilot.model.SpatialActionClassifier",
                "classify",
                it
            ).toString()
        }
        assertEquals(7, seen.toSet().size)
        assertTrue(seen.none { it.isBlank() })
    }
}

class A2AtomicConfirmationTest {
    @Test
    fun stalePendingConfirmationIsRefusedWithoutPartialMutationOrDsl() {
        val t = G3Fixtures.table(0.318f, 0.318f)
        val seated = SpatialSpecReducer.reduce(G3Fixtures.seated(t), SpatialAction.SnapToSurface(t))
        val floating = SpatialSpecReducer.reduce(seated, SpatialAction.FloatInStage)
        val p = G3Fixtures.proposeAlpha(floating)
        val r = SpatialSpecReducer.reduce(p, SpatialAction.SelectSurfaceCandidate(t.surfaceId))
        val staleForced = r.copy(pendingProposal = p.pendingProposal)
        val beforeDsl = staleForced.dslCommandLog
        val beforeCase = staleForced.activeGeometryCaseId
        val beforeScale = staleForced.assemblyScale
        val beforeExplode = staleForced.explodeFactor
        val beforeParts = staleForced.isolatedPartIds
        val beforeSection = staleForced.sectionCutEnabled to beforeSectionAxis(staleForced)
        val c = SpatialSpecReducer.reduce(staleForced, SpatialAction.ConfirmCopilotProposal)
        assertNull(c.pendingProposal)
        assertEquals(beforeCase, c.activeGeometryCaseId)
        assertEquals(beforeScale, c.assemblyScale, 0.0001f)
        assertEquals(beforeExplode, c.explodeFactor, 0.0001f)
        assertEquals(beforeParts, c.isolatedPartIds)
        assertEquals(beforeSection, c.sectionCutEnabled to beforeSectionAxis(c))
        assertEquals("no rejected step may enter the applied DSL", beforeDsl, c.dslCommandLog)
        val decision = c.intentLog.firstOrNull { it.sequence > (staleForced.intentLog.firstOrNull()?.sequence ?: 0) }
            ?: c.intentLog.firstOrNull()
        assertNotNull(decision)
        assertEquals("REFUSED", decision!!.decision)
        assertTrue(decision.dslStatements.isEmpty())
        assertFalse(c.intentLog.any { it.decision == "APPLIED" })
    }

    private fun beforeSectionAxis(s: SpatialSpecState) = s.sectionAxis

    @Test
    fun confirmationWithoutProposalIsIgnoredByTheReducerDecision() {
        val state = G3Fixtures.seated(G3Fixtures.table())
        val next = SpatialSpecReducer.reduce(state, SpatialAction.ConfirmCopilotProposal)
        assertEquals(state.activeGeometryCaseId, next.activeGeometryCaseId)
        assertEquals(state.dslCommandLog, next.dslCommandLog)
        assertEquals(state.intentLog, next.intentLog)
        val decision = G3Fixtures.callStatic(
            "com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer",
            "diagnosisDecision",
            state, next, SpatialAction.ConfirmCopilotProposal
        ).toString()
        assertEquals("IGNORED", decision)
    }

    @Test
    fun composedBetaConfirmationEvaluatesFinalYawAndRecenterTogether() {
        val living = G3Fixtures.table(1.564f, 0.927f, contour = true)
        var s = SpatialSpecReducer.reduce(G3Fixtures.seated(living), SpatialAction.SnapToSurface(living))
        s = G3Fixtures.confirmProposal(s, "diagnose case ALPHA")
        assertEquals("ALPHA", s.activeGeometryCaseId)
        s = G3Fixtures.proposeAlpha(s, "diagnose case BETA")
        val proposal = s.pendingProposal!!
        assertTrue("BETA must carry a recentering action on this yawed view: ${proposal.actions}", proposal.actions.any { it is SpatialAction.SetSurfaceOffset })
        val confirmed = SpatialSpecReducer.reduce(s, SpatialAction.ConfirmCopilotProposal)
        assertEquals("BETA", confirmed.activeGeometryCaseId)
        assertTrue("BETA must remain accepted with yaw + recenter together", TableFitPlanner.fitsAt(confirmed))
        assertTrue(confirmed.intentLog.any { it.decision == "APPLIED" && it.caseId == "BETA" })
    }
}

class A3AppliedPlanVisibilityTest {
    @Test
    fun sectionHidingEveryPartShowsExplicitSectionMessage() {
        val bedside = G3Fixtures.table(0.318f, 0.318f, contour = true, id = "PICO-MESH-G3-BED")
        var s = SpatialSpecReducer.reduce(G3Fixtures.seated(bedside), SpatialAction.SnapToSurface(bedside))
        s = G3Fixtures.confirmProposal(s)
        assertEquals(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD), s.isolatedPartIds)
        val masked = SpatialSpecReducer.reduce(
            s,
            SpatialAction.SetSectionCut(enabled = true, axis = SectionAxis.X_LATERAL, depth = 0f)
        )
        assertTrue(PartId.entries.all { !masked.sectionSliceFor(it).visible })
        val verdict = SceneVerdictPolicy.evaluate(masked)
        assertTrue(verdict.visible)
        assertTrue("verdict=${verdict.primary}", verdict.primary.contains("Section hides every part"))
        assertFalse(verdict.primary.contains("conflict"))
    }

    @Test
    fun appliedPlanInvalidatedByAnyGeometryPoseSectionContourOrVisibilityChangeWithoutResurrection() {
        val table = G3Fixtures.table(0.70f, 0.40f, contour = false)
        var s = G3Fixtures.seated(table)
        s = G3Fixtures.confirmProposal(s)
        assertNotNull(s.activeRoomPlan)
        val changes = listOf(
            SpatialAction.RotateTurntable(1f),
            SpatialAction.SetTurntablePitch(8f),
            SpatialAction.SetSectionAxis(SectionAxis.Z_FORE_AFT),
            SpatialAction.SetSectionDepth(0.10f),
            SpatialAction.SetSectionCut(enabled = true, axis = SectionAxis.Y_AXIAL, depth = 0.4f)
        )
        changes.forEach { change ->
            val next = SpatialSpecReducer.reduce(s, change)
            assertNull("active plan must clear after ${change.toDslString()}", next.activeRoomPlan)
            val restored = SpatialSpecReducer.reduce(next, reverseApprox(change, s))
            assertNull("returning to the old value must not resurrect the plan after ${change.toDslString()}", restored.activeRoomPlan)
        }
        val contourRemoved = SpatialSpecReducer.reduce(
            s,
            SpatialAction.SyncDetectedSurface(s.detectedSurface.copy(contourXZ = listOf(SurfaceContourPoint(0f, 0f), SurfaceContourPoint(0.1f, 0f), SurfaceContourPoint(0f, 0.1f))))
        )
        assertNull("contour change must invalidate the active plan", contourRemoved.activeRoomPlan)
        val visibility = G3Fixtures.callNoArg(s, "getRenderedVisiblePartIds")
        val expectedVisible = PartId.entries.filter { s.isPartVisible(it) && s.sectionSliceFor(it).visible }
            .map { it.name }.toSet()
        assertEquals(expectedVisible, (visibility as List<*>).map { it.toString() }.toSet())
    }

    private fun reverseApprox(change: SpatialAction, original: SpatialSpecState): SpatialAction = when (change) {
        is SpatialAction.RotateTurntable -> SpatialAction.RotateTurntable(-1f)
        is SpatialAction.SetTurntablePitch -> SpatialAction.SetTurntablePitch(original.turntablePitchDeg)
        is SpatialAction.SetSectionAxis -> SpatialAction.SetSectionAxis(original.sectionAxis)
        is SpatialAction.SetSectionDepth -> SpatialAction.SetSectionDepth(original.sectionDepth)
        is SpatialAction.SetSectionCut -> SpatialAction.SetSectionCut(
            enabled = original.sectionCutEnabled,
            axis = original.sectionAxis,
            depth = original.sectionDepth
        )
        else -> SpatialAction.UpdateHoverFocus(null)
    }

    @Test
    fun verdictContourAndExportShareRenderedVisibleParts() {
        val table = G3Fixtures.table(0.70f, 0.40f, contour = false)
        var s = G3Fixtures.seated(table)
        s = SpatialSpecReducer.reduce(s, SpatialAction.SetSectionCut(enabled = true, axis = SectionAxis.X_LATERAL, depth = 0.25f))
        val visible = (G3Fixtures.callNoArg(s, "getRenderedVisiblePartIds") as List<*>).map { it.toString() }
        val expected = PartId.entries.filter { s.isPartVisible(it) && s.sectionSliceFor(it).visible }.map { it.name }
        assertEquals(expected, visible)
        val json = EngineeringSignOffExporter { "2026-12-19T00:00:00Z" }.formatPrettyJson(
            EngineeringSignOffExporter { "2026-12-19T00:00:00Z" }.generateBrief(s)
        )
        val parsed = PureKotlinJson.parse(json).asObjectOrThrow("root")
        val spatial = parsed.requireObject("spatialState")
        val exportedVisible = spatial.fields["renderedVisiblePartIds"] ?: throw AssertionError("export lacks renderedVisiblePartIds")
        assertTrue(exportedVisible.toString().contains(expected.firstOrNull() ?: "NONE"))
    }
}

class A4ExportAndMutationsTest {
    @Test
    fun exportCarriesPendingIdentityStatusAndRecenterTarget() {
        val living = G3Fixtures.table(1.564f, 0.927f, contour = true)
        var s = SpatialSpecReducer.reduce(G3Fixtures.seated(living), SpatialAction.SnapToSurface(living))
        s = G3Fixtures.confirmProposal(s, "diagnose case ALPHA")
        s = s.copy(surfaceOffsetXMeters = 0.077f, surfaceOffsetZMeters = -0.267f)
        s = G3Fixtures.proposeAlpha(s, "diagnose case BETA")
        val pending = s.pendingProposal!!
        assertTrue(pending.actions.any { it is SpatialAction.SetSurfaceOffset })
        val json = EngineeringSignOffExporter { "2026-12-19T00:00:00Z" }.formatPrettyJson(
            EngineeringSignOffExporter { "2026-12-19T00:00:00Z" }.generateBrief(s)
        )
        assertTrue("pending identity BETA missing in export", Regex("\"caseId\"\\s*:\\s*\"BETA\"").containsMatchIn(json))
        assertTrue("pending status missing in export", Regex("\"status\"\\s*:\\s*\"CANDIDATE\"").containsMatchIn(json))
        assertTrue("pending recenter X target missing", Regex("\"targetOffsetXMeters\"\\s*:\\s*0\\.0+").containsMatchIn(json))
        assertTrue("pending recenter Z target missing", Regex("\"targetOffsetZMeters\"\\s*:\\s*0\\.0+").containsMatchIn(json))
    }

    @Test
    fun exportIncludesEffectiveIsolationAfterHistoricalPlanExpired() {
        val bedside = G3Fixtures.table(0.318f, 0.318f, contour = true, id = "PICO-MESH-G3-ISO")
        var s = SpatialSpecReducer.reduce(G3Fixtures.seated(bedside), SpatialAction.SnapToSurface(bedside))
        s = G3Fixtures.confirmProposal(s)
        assertTrue(s.isolatedPartIds.isNotEmpty())
        s = SpatialSpecReducer.reduce(s, SpatialAction.SetTurntableYaw(-55f))
        assertNull("historical plan must have expired", s.activeRoomPlan)
        val json = EngineeringSignOffExporter { "2026-12-19T00:00:00Z" }.formatPrettyJson(
            EngineeringSignOffExporter { "2026-12-19T00:00:00Z" }.generateBrief(s)
        )
        assertTrue(json.contains("\"effectiveIsolation\""))
        assertTrue(json.contains("\"AVIONICS_BAY\""))
        assertTrue(json.contains("\"CORE_MANIFOLD\""))
    }

    @Test
    fun mutationsAreDerivedFromBeforeAfterAtMillimetreAndRequestsAreSeparated() {
        val living = G3Fixtures.table(1.564f, 0.927f, contour = false)
        val base = G3Fixtures.seated(living).copy(
            surfaceOffsetXMeters = 0.055f,
            surfaceOffsetZMeters = -0.10f,
            surfaceSnappedToCenter = false
        )
        val slid = SpatialSpecReducer.reduce(base, SpatialAction.TranslateOnSurface(0.001f, 0f))
        assertTrue(TableFitPlanner.fitsAt(slid))
        assertTrue("actual slide delta must be in DSL: ${slid.dslCommandLog}", slid.dslCommandLog.last().contains("0.001"))
        assertFalse("rounded-away slide must not be logged", slid.dslCommandLog.any { it.startsWith("SLIDE_SURFACE(+0.00, +0.00") })
        val requestLog = G3Fixtures.callNoArg(slid, "getDslRequestLog") as List<*>
        assertTrue("requested action must be kept separately", requestLog.any { it.toString().contains("SLIDE_SURFACE(+0.00") || it.toString().contains("0.001") })
        val missing = SpatialSpecReducer.reduce(slid, SpatialAction.SelectSurfaceCandidate("does-not-exist"))
        assertEquals(slid.dslCommandLog, missing.dslCommandLog)
        assertFalse(missing.dslCommandLog.any { it.contains("does-not-exist") })
        val requests = G3Fixtures.callNoArg(missing, "getDslRequestLog") as List<*>
        assertTrue(requests.any { it.toString().contains("SELECT_SURFACE_CANDIDATE(does-not-exist)") })
    }

    @Test
    fun rejectedStepNeverIncrementsAppliedStatementsOrLog() {
        val bedside = G3Fixtures.table(0.318f, 0.318f, contour = true, id = "PICO-MESH-G3-REFUSED")
        var s = SpatialSpecReducer.reduce(G3Fixtures.seated(bedside), SpatialAction.SnapToSurface(bedside))
        val beforeDsl = s.dslCommandLog
        val blocked = SpatialSpecReducer.reduce(s, SpatialAction.SetExplodeFactor(0.75f))
        assertEquals("a refused explode must not enter applied mutations", beforeDsl, blocked.dslCommandLog)
        val requests = G3Fixtures.callNoArg(blocked, "getDslRequestLog") as List<*>
        assertTrue(requests.any { it.toString().contains("SET_EXPLODE(0.75)") })
        s = G3Fixtures.confirmProposal(bedside.let { G3Fixtures.seated(it) })
        val entry = s.intentLog.first { it.decision == "APPLIED" }
        assertEquals(entry.dslStatements.size, s.dslCommandLog.take(entry.dslStatements.size).size)
        assertTrue(entry.dslStatements.none { it.contains("0.75") })
    }
}

class N2SchemaVersionTest {
    @Test
    fun schemaVersionIsTwoAndLegacyArchiveIsReadable() {
        assertEquals("2.0", EngineeringSignOffBrief.SCHEMA_VERSION)
        val oldPath = java.io.File("docs/evidence/probe-bedroom-alpha.json")
        val alternative = java.io.File("../docs/evidence/probe-bedroom-alpha.json")
        val file = if (oldPath.exists()) oldPath else alternative
        assertTrue("legacy schema fixture must exist", file.exists())
        val oldJson = file.readText()
        val newJson = EngineeringSignOffExporter { "2026-12-19T00:00:00Z" }.formatPrettyJson(
            EngineeringSignOffExporter { "2026-12-19T00:00:00Z" }.generateBrief(G3Fixtures.seated(G3Fixtures.table()))
        )
        val readerClass = runCatching { Class.forName("com.yannabadie.spatialspeccopilot.model.EngineeringSignOffReader") }.getOrNull()
        assertNotNull("EngineeringSignOffReader must read both formats by schemaVersion", readerClass)
        val instance = readerClass!!.fields.first { it.name == "INSTANCE" }.get(null)
        val method = readerClass.methods.firstOrNull { it.name == "read" && it.parameterCount == 1 }
            ?: throw AssertionError("missing reader read(String)")
        val oldRead = method.invoke(instance, oldJson)
        val newRead = method.invoke(instance, newJson)
        assertNotNull(oldRead)
        assertNotNull(newRead)
        assertTrue(oldRead.toString().contains("1.0"))
        assertTrue(newRead.toString().contains("2.0"))
        assertTrue(PureKotlinJson.parse(newJson).asObjectOrThrow("root").fields.containsKey("schemaVersion"))
    }
}
