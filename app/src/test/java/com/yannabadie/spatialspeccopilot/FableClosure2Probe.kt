package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCases
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec
import com.yannabadie.spatialspeccopilot.model.PartBoxSpec
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.ProjectedFootprint
import com.yannabadie.spatialspeccopilot.model.RoomDiagnosisPlanner
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SeatedPlacementPlanner
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialActionCategory
import com.yannabadie.spatialspeccopilot.model.SpatialActionClassifier
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM probes written by the reviewer during the second closure review of v1.1.
 * Tests prefixed `d_` assert the announced invariant: they FAIL when the defect is reproduced.
 * Tests prefixed `v_` replay values and print the measurements.
 */
class FableClosure2Probe {

    private fun p(line: String) = println("FABLE2 | $line")

    private fun realLiving(): DetectedHorizontalSurface {
        val points = listOf(
            -0.6613929f to -0.6665172f, -0.65765405f to -0.72465867f, -0.61366844f to -0.83760005f,
            -0.5235591f to -0.9402383f, -0.46254158f to -0.9858025f, -0.31464338f to -1.06111f,
            -0.13938689f to -1.1119757f, -0.044891596f to -1.1271751f, 0.15039682f to -1.1359122f,
            0.3438095f to -1.1154971f, 0.43598676f to -1.0946889f, 0.60403347f to -1.0335102f,
            0.6775503f to -0.9939303f, 0.7419964f to -0.9494441f, 0.840592f to -0.8481609f,
            0.89366996f to -0.73598593f, 0.8987634f to -0.61970824f, 0.882774f to -0.56238264f,
            0.8205453f to -0.4600088f, 0.8037933f to -0.4405052f, 0.7646673f to -0.4041292f,
            0.63404226f to -0.31828254f, 0.55575264f to -0.2832567f, 0.4708879f to -0.25452918f,
            0.2860005f to -0.2171914f, 0.09072733f to -0.20891422f, -0.006999016f to -0.21505636f,
            -0.1948762f to -0.24967808f, -0.3629229f to -0.31085628f, -0.43613982f to -0.3502614f,
            -0.5555208f to -0.44377154f, -0.632087f to -0.55139273f
        ).map { SurfaceContourPoint(it.first, it.second) }
        return DetectedHorizontalSurface(
            surfaceId = "PICO-MESH-REAL",
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 0.54235166f,
            centerXMeters = 0.12055534f,
            centerZMeters = -0.6722399f,
            widthMeters = 1.5638965f,
            depthMeters = 0.9273446f,
            anchorUuid = "real",
            source = SurfaceSource.MESH_ANCHOR,
            contourXZ = points
        )
    }

    private fun livingInitial(living: DetectedHorizontalSurface = realLiving()) = SpatialSpecState(
        designVariant = DesignVariant.REV_A_BASELINE,
        selectedPartId = PartId.AVIONICS_BAY,
        detectedSurface = living,
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceDiscoveryState = SurfaceDiscoveryState.TABLE_READY,
        surfaceCandidates = listOf(living),
        selectedSurfaceCandidateId = living.surfaceId,
        surfaceCapabilities = G3Fixtures.caps(),
        surfacePermissionState = SurfacePermissionState.GRANTED,
        surfaceViewerPoseAvailable = true,
        surfaceViewerX = 0f,
        surfaceViewerZ = -0.25599998f
    )

    private fun livingSeated(): SpatialSpecState {
        val living = realLiving()
        return SpatialSpecReducer.reduce(livingInitial(living), SpatialAction.SnapToSurface(living))
    }

    private fun bedroomSeated(): SpatialSpecState {
        val t = G3Fixtures.table(0.31772348f, 0.31772184f, cx = -0.02f, cz = -1.45f, contour = true, id = "PICO-MESH-BED")
        val base = G3Fixtures.seated(t).copy(surfaceViewerX = 0f, surfaceViewerZ = -0.08f)
        return SpatialSpecReducer.reduce(base, SpatialAction.SnapToSurface(t))
    }

    private fun overflow(s: SpatialSpecState): Float = TableFitPlanner.projectedOffsetOverflow(
        s.detectedSurface,
        TableFitPlanner.projectedFootprint(s),
        s.effectiveSurfaceOffsetXMeters,
        s.effectiveSurfaceOffsetZMeters
    )

    private fun describe(s: SpatialSpecState): String {
        val v = SceneVerdictPolicy.evaluate(s)
        return "scale=${s.assemblyScale} explode=${s.explodeFactor} yaw=${s.turntableYawDeg} pitch=${s.turntablePitchDeg} " +
            "offset=(${s.surfaceOffsetXMeters},${s.surfaceOffsetZMeters}) iso=${s.isolatedPartIds} " +
            "section=${s.sectionCutEnabled}/${s.sectionAxis}/${s.sectionDepth} fits=${TableFitPlanner.fitsAt(s)} " +
            "overflow=${overflow(s)} refusal=${s.tableFitRefusalMessage?.take(60)} " +
            "verdict=${v.tone}:${v.primary} | ${v.secondary}"
    }

    // ------------------------------------------------------------------ A1

    @Test
    fun d_a1_manualAvionicsMoveAfterProposalMustInvalidateIt() {
        val seated = livingSeated()
        val proposed = G3Fixtures.proposeAlpha(seated)
        val pendingBefore = proposed.pendingProposal
        assertTrue(pendingBefore != null)
        val moved = SpatialSpecReducer.reduce(proposed, SpatialAction.ManuallyMoveAvionics(-0.012f, 0f))
        p("A1 manual move: accepted offsetX=${moved.manualAvionicsOffsetXMeters} pendingKept=${moved.pendingProposal != null} " +
            "liveAvnCoreMargin=${moved.liveClearances.avnCore.marginMm}")
        val confirmed = SpatialSpecReducer.reduce(moved, SpatialAction.ConfirmCopilotProposal)
        p("A1 manual move: after confirm decision=${confirmed.intentLog.firstOrNull()?.decision} case=${confirmed.activeGeometryCaseId} " +
            "manualX=${confirmed.manualAvionicsOffsetXMeters} findings=${confirmed.intentLog.firstOrNull()?.findingsSummary}")
        assertNull(
            "a manual AVN move is an input of the computed case; the pending proposal must be invalidated",
            moved.pendingProposal
        )
    }

    @Test
    fun v_a1_scanContextAfterProbeLoopRemoval() {
        val base = livingSeated()
        val response = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(base, "diagnose case ALPHA"))
        val late = SpatialAction.ProposeCopilotPlan(response.computedProposal!!, response.caseSpec!!, response.caseOverrides)
        fun probe(surface: DetectedHorizontalSurface) = SpatialAction.SyncSurfaceProbeOutcome(
            capabilities = G3Fixtures.caps(),
            surface = surface,
            fallbackReason = null,
            discoveryState = SurfaceDiscoveryState.TABLE_READY,
            tableCandidates = listOf(surface),
            rejectedTableDistanceMeters = null,
            farTable = null
        )
        // (1) pending proposal, then a probe outcome with the identical table (no user rescan).
        val pending = SpatialSpecReducer.reduce(base, late)
        val sameProbe = SpatialSpecReducer.reduce(pending, probe(base.detectedSurface))
        p("scan (1) identical probe outcome while pending: pendingKept=${sameProbe.pendingProposal != null} nonce ${pending.surfaceScanNonce}->${sameProbe.surfaceScanNonce} offset=(${sameProbe.surfaceOffsetXMeters},${sameProbe.surfaceOffsetZMeters})")
        val sameThenSeat = SpatialSpecReducer.reduce(sameProbe, SpatialAction.SnapToSurface(base.detectedSurface))
        p("scan (1b) identical probe outcome then the automatic SnapToSurface of HomeStage: pendingKept=${sameThenSeat.pendingProposal != null} lastDecision=${sameThenSeat.intentLog.firstOrNull()?.decision} offset=(${sameThenSeat.surfaceOffsetXMeters},${sameThenSeat.surfaceOffsetZMeters})")
        val confirmAfterSame = SpatialSpecReducer.reduce(sameProbe, SpatialAction.ConfirmCopilotProposal)
        p("scan (1c) confirm right after an identical probe outcome: decision=${confirmAfterSame.intentLog.firstOrNull()?.decision} fits=${TableFitPlanner.fitsAt(confirmAfterSame)}")
        // (2) probe outcome with a table 3 mm wider.
        val wider = base.detectedSurface.copy(widthMeters = base.detectedSurface.widthMeters + 0.003f)
        val changedProbe = SpatialSpecReducer.reduce(pending, probe(wider))
        p("scan (2) probe outcome +3 mm width while pending: pendingKept=${changedProbe.pendingProposal != null} lastDecision=${changedProbe.intentLog.firstOrNull()?.decision}")
        // (3) user rescan request then identical outcome then late reply computed before the rescan.
        val rescanned = SpatialSpecReducer.reduce(base, SpatialAction.RequestSurfaceScan)
        val afterOutcome = SpatialSpecReducer.reduce(rescanned, probe(base.detectedSurface))
        val lateAfter = SpatialSpecReducer.reduce(afterOutcome, late)
        p("scan (3) late reply after user rescan + identical outcome: pending=${lateAfter.pendingProposal != null} lastDecision=${lateAfter.intentLog.firstOrNull()?.decision}")
        // (4) no rescan request: probe relaunched by a probe-config change, identical outcome, late reply.
        val reprobed = SpatialSpecReducer.reduce(base, probe(base.detectedSurface))
        val lateNoNonce = SpatialSpecReducer.reduce(reprobed, late)
        p("scan (4) late reply after identical re-probe without rescan request: pending=${lateNoNonce.pendingProposal != null} contextEqual=${lateNoNonce.pendingProposal?.context == com.yannabadie.spatialspeccopilot.model.ProposalContext.from(reprobed)}")
        // (5) confirm after a changed outcome must never apply.
        val confirm = SpatialSpecReducer.reduce(changedProbe, SpatialAction.ConfirmCopilotProposal)
        assertFalse(confirm.intentLog.any { it.decision == "APPLIED" })
        assertNull("a probe outcome with a changed table must invalidate", changedProbe.pendingProposal)
        assertNull("a late reply after a user rescan must be refused", lateAfter.pendingProposal)
    }

    // ------------------------------------------------------------------ garde de table

    @Test
    fun d_guard_resetWhileSeatedMustNotTiltIntoOverflow() {
        var seated: SpatialSpecState? = null
        var chosenDepth = 0f
        for (depthMm in 360..520 step 5) {
            val t = G3Fixtures.table(0.65f, depthMm / 1000f, cx = 0f, cz = -0.4f, contour = false)
            val s = SpatialSpecReducer.reduce(
                G3Fixtures.seated(t).copy(surfaceViewerPoseAvailable = false),
                SpatialAction.SnapToSurface(t)
            )
            if (TableFitPlanner.fitsAt(s)) { seated = s; chosenDepth = depthMm / 1000f; break }
        }
        val seatedState = seated!!
        p("reset: smallest 0.65 m wide table (5 mm steps) whose seat fits: depth=$chosenDepth")
        p("reset: seated ${describe(seatedState)}")
        run {
            val living = livingSeated()
            val r = SpatialSpecReducer.reduce(living, SpatialAction.ResetWorkspace)
            p("reset: living room RESET while seated -> ${describe(r)}")
        }
        val tilt = SpatialSpecReducer.reduce(seatedState, SpatialAction.SetTurntablePitch(10f))
        p("reset: SET_PITCH(10) by hand -> pitch=${tilt.turntablePitchDeg} headline=${tilt.copilotHeadline} refusal=${tilt.tableFitRefusalMessage?.take(70)}")
        val reset = SpatialSpecReducer.reduce(seatedState, SpatialAction.ResetWorkspace)
        p("reset: after RESET ${describe(reset)}")
        assertTrue("seated state fits before reset", TableFitPlanner.fitsAt(seatedState))
        assertTrue(
            "RESET while seated must keep a fitting pose (pitch=${reset.turntablePitchDeg}, overflow=${overflow(reset)})",
            TableFitPlanner.fitsAt(reset)
        )
    }

    @Test
    fun d_guard_sectionActionsMustNotRevealAnOverflow() {
        val tables = listOf(
            G3Fixtures.table(0.65f, 0.50f, cx = 0f, cz = 0f, contour = false),
            realLiving()
        )
        val found = ArrayList<String>()
        tables.forEach { table ->
            val start = if (table.surfaceId == "PICO-MESH-REAL") {
                livingSeated()
            } else {
                SpatialSpecReducer.reduce(
                    G3Fixtures.seated(table).copy(surfaceViewerPoseAvailable = false),
                    SpatialAction.SnapToSurface(table)
                )
            }
            for (axis in SectionAxis.entries) {
                for (depth in listOf(0.2f, 0.35f, 0.5f, 0.65f, 0.8f)) {
                    var s = SpatialSpecReducer.reduce(start, SpatialAction.SetSectionCut(enabled = true, axis = axis, depth = depth))
                    repeat(5) { s = SpatialSpecReducer.reduce(s, SpatialAction.ScaleAssemblyBy(1.14f)) }
                    s = SpatialSpecReducer.reduce(s, SpatialAction.SetExplodeFactor(1f))
                    if (!TableFitPlanner.fitsAt(s)) continue
                    val off = SpatialSpecReducer.reduce(s, SpatialAction.ToggleSectionCut)
                    if (!TableFitPlanner.fitsAt(off)) {
                        found += "${table.surfaceId} axis=$axis depth=$depth before[${describe(s)}] afterToggle[${describe(off)}]"
                    }
                }
            }
        }
        found.take(4).forEach { p("section bypass: $it") }
        found.filter { it.startsWith("PICO-MESH-REAL") }.take(2).forEach { p("section bypass (living contour): $it") }
        p("section bypass: per table ${found.groupingBy { it.substringBefore(' ') }.eachCount()}")
        p("section bypass: ${found.size} combinations where a fitting sectioned view overflows after TOGGLE_SECTION without refusal")
        assertTrue("section toggle revealed an overflow in ${found.size} combinations", found.isEmpty())
    }

    @Test
    fun d_guard_presetPlanAfterIsolationMustNotRestoreAnOverflowingAssembly() {
        val seated = bedroomSeated()
        p("preset: bedroom seat ${describe(seated)}")
        val iso = G3Fixtures.confirmProposal(seated)
        p("preset: after ALPHA apply ${describe(iso)}")
        assertTrue("ALPHA isolates on the bedroom table", iso.isolatedPartIds.isNotEmpty())
        assertTrue(TableFitPlanner.fitsAt(iso))
        val response = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(iso, "", CopilotScenarioId.FULL_CLEARANCE_AUDIT)
        )
        val exec = response.toExecutableAction()
        p("preset: steps=${exec.steps.map { it.toDslString() }}")
        val after = SpatialSpecReducer.reduce(iso, exec)
        val entry = after.intentLog.first()
        p("preset: after EXEC_PLAN ${describe(after)}")
        p("preset: intent decision=${entry.decision} statements=${entry.dslStatements} appliedTail=${after.dslCommandLog.takeLast(8)}")
        assertTrue(
            "a preset plan run from a fitting isolated view must not publish an overflowing view " +
                "(iso=${after.isolatedPartIds}, overflow=${overflow(after)})",
            TableFitPlanner.fitsAt(after)
        )
    }

    @Test
    fun d_c1_presetIntentMustNotListRefusedSteps() {
        val seated = bedroomSeated()
        val response = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(seated, "", CopilotScenarioId.ISOLATE_CRITICAL_GAPS)
        )
        val exec = response.toExecutableAction()
        val after = SpatialSpecReducer.reduce(seated, exec)
        val entry = after.intentLog.first()
        p("preset-intent: steps=${exec.steps.map { it.toDslString() }}")
        p("preset-intent: state after ${describe(after)}")
        p("preset-intent: decision=${entry.decision} statements=${entry.dslStatements}")
        val explodeListed = entry.dslStatements.any { it.startsWith("SET_EXPLODE") }
        val explodeApplied = kotlin.math.abs(after.explodeFactor - seated.explodeFactor) > 0.0001f
        assertTrue(
            "a step refused by the table guard (explode stays ${after.explodeFactor}) must not be listed in an APPLIED intent",
            entry.decision != "APPLIED" || !explodeListed || explodeApplied
        )
    }

    /**
     * D1 in the nominal jury room: every preset of the Copilot panel, run from the living-room
     * seat at the native pose. An APPLIED intent must not list an explode or yaw value that the
     * resulting state does not carry.
     */
    @Test
    fun d_c1_presetIntentInTheLivingRoomAtTheNativePose() {
        val seated = livingSeated()
        p("preset-living: seat ${describe(seated)}")
        var falseTraces = 0
        CopilotScenarioId.values().forEach { id ->
            val response = OfflineGeometryCopilotClient().evaluate(
                SpatialCopilotRequest.fromState(seated, "", id)
            )
            if (response.unrecognized || response.toProposalAction() != null) {
                p("preset-living: $id -> not an executable preset (skipped)")
                return@forEach
            }
            val exec = response.toExecutableAction()
            val after = SpatialSpecReducer.reduce(seated, exec)
            val entry = after.intentLog.firstOrNull()
            val listed = entry?.dslStatements.orEmpty()
            val joined = listed.joinToString(" ")
            val explodeAsked = Regex("""SET_EXPLODE\(([-0-9.]+)\)""").find(joined)?.groupValues?.get(1)?.toFloatOrNull()
            val yawAsked = Regex("""SET_YAW\(([-0-9.]+)\)""").find(joined)?.groupValues?.get(1)?.toFloatOrNull()
            val explodeOk = explodeAsked == null || kotlin.math.abs(after.explodeFactor - explodeAsked) < 0.006f
            val yawOk = yawAsked == null || kotlin.math.abs(after.turntableYawDeg - yawAsked) < 0.6f
            val falseTrace = entry?.decision == "APPLIED" && (!explodeOk || !yawOk)
            if (falseTrace) falseTraces++
            p(
                "preset-living: $id decision=${entry?.decision} listed=$listed | after explode=${after.explodeFactor} " +
                    "yaw=${after.turntableYawDeg} fits=${TableFitPlanner.fitsAt(after)} overflow=${overflow(after)} " +
                    "explodeOk=$explodeOk yawOk=$yawOk falseTrace=$falseTrace"
            )
        }
        p("preset-living: presets whose APPLIED intent lists a value the state does not carry = $falseTraces")
        assertEquals("an APPLIED preset intent must only list what the state carries", 0, falseTraces)
    }

    @Test
    fun v_guard_alreadyOverflowingSeatAndLegitRoutes() {
        // (a) bedroom seat (already overflowing): which direct manipulations are refused?
        val bed = bedroomSeated()
        p("legit(a) bedroom seat ${describe(bed)}")
        listOf(
            "Scale - (x0.88)" to SpatialAction.ScaleAssemblyBy(0.88f),
            "SET_SCALE 0.65" to SpatialAction.SetAssemblyScale(0.65f),
            "Yaw -30" to SpatialAction.RotateTurntable(-30f),
            "Yaw +30" to SpatialAction.RotateTurntable(30f),
            "Tilt +8" to SpatialAction.SetTurntablePitch(8f),
            "Orbit" to SpatialAction.ManipulateOrbit(10f, 0f),
            "Explode 30%" to SpatialAction.SetExplodeFactor(0.3f)
        ).forEach { (label, action) ->
            val next = SpatialSpecReducer.reduce(bed, action)
            val changed = next.assemblyScale != bed.assemblyScale || next.turntableYawDeg != bed.turntableYawDeg ||
                next.turntablePitchDeg != bed.turntablePitchDeg || next.explodeFactor != bed.explodeFactor
            p("legit(a) bedroom $label -> applied=$changed headline=${next.copilotHeadline}")
        }
        // (b) narrow table whose collar overflows by a few mm: can Scale - ever shrink it?
        val narrow = G3Fixtures.table(0.65f, 0.31f, cx = 0f, cz = 0f, contour = false)
        var s = SpatialSpecReducer.reduce(
            G3Fixtures.seated(narrow).copy(surfaceViewerPoseAvailable = false, turntableYawDeg = 0f),
            SpatialAction.SnapToSurface(narrow)
        )
        p("legit(b) 0.65x0.31 seat ${describe(s)}")
        repeat(3) {
            s = SpatialSpecReducer.reduce(s, SpatialAction.ScaleAssemblyBy(0.88f))
            p("legit(b) Scale - press ${it + 1}: scale=${s.assemblyScale} fits=${TableFitPlanner.fitsAt(s)} headline=${s.copilotHeadline}")
        }
        run {
            val direct = SpatialSpecReducer.reduce(s, SpatialAction.SetAssemblyScale(0.7744f))
            p("legit(b) SET_SCALE 0.7744 (the value two Scale - presses would reach) -> scale=${direct.assemblyScale} fits=${TableFitPlanner.fitsAt(direct)} overflow=${overflow(direct)} headline=${direct.copilotHeadline}")
            val one = s.copy(assemblyScale = 0.88f)
            p("legit(b) hypothetical state after one accepted press: scale=0.88 fits=${TableFitPlanner.fitsAt(one)} overflow=${overflow(one)} (seat overflow=${overflow(s)})")
        }
        // (c) living room right after the native seat: small slides, scale in the margin, rotations.
        val living = livingSeated()
        p("legit(c) living seat ${describe(living)}")
        listOf(
            "slide toward centre 1 cm" to SpatialAction.TranslateOnSurface(-0.0029f, 0.0096f),
            "slide away 1 cm" to SpatialAction.TranslateOnSurface(0.0029f, -0.0096f),
            "slide +X 1 cm" to SpatialAction.TranslateOnSurface(0.01f, 0f),
            "slide -X 1 cm" to SpatialAction.TranslateOnSurface(-0.01f, 0f),
            "SET_SCALE 1.03" to SpatialAction.SetAssemblyScale(1.03f),
            "Scale + (x1.14)" to SpatialAction.ScaleAssemblyBy(1.14f),
            "Yaw -30" to SpatialAction.RotateTurntable(-30f),
            "Yaw +30" to SpatialAction.RotateTurntable(30f),
            "Tilt +8" to SpatialAction.SetTurntablePitch(8f),
            "Tilt -8" to SpatialAction.SetTurntablePitch(-8f),
            "Explode 100%" to SpatialAction.SetExplodeFactor(1f),
            "Explode 62%" to SpatialAction.SetExplodeFactor(0.62f)
        ).forEach { (label, action) ->
            val next = SpatialSpecReducer.reduce(living, action)
            val refused = next.tableFitRefusalMessage != null
            p("legit(c) living@native $label -> refused=$refused fits=${TableFitPlanner.fitsAt(next)} headline=${next.copilotHeadline}")
        }
        // (d) living room after ALPHA + BETA (recentred): full yaw turn, tilt, scale, explode.
        var route = G3Fixtures.confirmProposal(living, "diagnose case ALPHA")
        route = G3Fixtures.confirmProposal(route, "diagnose case BETA")
        p("legit(d) living after BETA ${describe(route)}")
        var cursor = route
        var acceptedYaw = 0
        repeat(12) {
            val next = SpatialSpecReducer.reduce(cursor, SpatialAction.RotateTurntable(30f))
            if (next.tableFitRefusalMessage == null) acceptedYaw++
            cursor = next
        }
        p("legit(d) full turn in +30 deg steps after BETA: accepted=$acceptedYaw/12 finalYaw=${cursor.turntableYawDeg}")
        listOf(
            "Tilt +8" to SpatialAction.SetTurntablePitch(8f),
            "Tilt -8" to SpatialAction.SetTurntablePitch(-8f),
            "Scale + (x1.14)" to SpatialAction.ScaleAssemblyBy(1.14f),
            "Explode 100%" to SpatialAction.SetExplodeFactor(1f),
            "slide 5 cm +X" to SpatialAction.TranslateOnSurface(0.05f, 0f)
        ).forEach { (label, action) ->
            val next = SpatialSpecReducer.reduce(route, action)
            p("legit(d) living@centre after BETA $label -> refused=${next.tableFitRefusalMessage != null} fits=${TableFitPlanner.fitsAt(next)} headline=${next.copilotHeadline}")
        }
    }

    @Test
    fun v_b1_pitchedProposalThroughTheClientProjection() {
        val living = livingSeated()
        val centre = SpatialSpecReducer.reduce(living, SpatialAction.SetSurfaceOffset(0f, 0f))
        listOf("native" to living, "centre" to centre).forEach { (label, start) ->
            listOf(-24f, -16f, -8f, 8f, 16f, 24f, 32f).forEach { pitch ->
                val tilted = SpatialSpecReducer.reduce(start, SpatialAction.SetTurntablePitch(pitch))
                val accepted = kotlin.math.abs(tilted.turntablePitchDeg - pitch) < 0.01f
                if (!accepted) {
                    p("pitched($label) SET_PITCH($pitch) refused by the guard (pitch stays ${tilted.turntablePitchDeg})")
                } else {
                    listOf("diagnose case ALPHA", "diagnose case BETA").forEach { prompt ->
                        val proposed = G3Fixtures.proposeAlpha(tilted, prompt)
                        val plan = proposed.pendingProposal?.roomPlan
                        val confirmed = SpatialSpecReducer.reduce(proposed, SpatialAction.ConfirmCopilotProposal)
                        val entry = confirmed.intentLog.firstOrNull()
                        p("pitched($label) pitch=$pitch $prompt -> plan view=${plan?.viewMode} planned=${plan?.plannedExplodeFraction} requested=${plan?.requestedExplodeFraction} " +
                            "offsetAction=${proposed.pendingProposal?.actions?.filterIsInstance<SpatialAction.SetSurfaceOffset>()?.size} | confirm decision=${entry?.decision} " +
                            "fits=${TableFitPlanner.fitsAt(confirmed)} pitchAfter=${confirmed.turntablePitchDeg} headline=${confirmed.copilotHeadline}")
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ journal

    @Test
    fun d_a4_reselectingTheSamePartIsNotAMutation() {
        val seated = livingSeated()
        val before = seated.dslCommandLog
        val same = SpatialSpecReducer.reduce(seated, SpatialAction.SelectPart(seated.selectedPartId))
        p("select: selected=${seated.selectedPartId} logBefore=${before.size} logAfter=${same.dslCommandLog.size} tail=${same.dslCommandLog.takeLast(2)}")
        var s = G3Fixtures.confirmProposal(seated, "diagnose case ALPHA")
        val alphaOps = s.dslCommandLog.filter { it.startsWith("SET_EXPLODE") || it.startsWith("SET_YAW") }
        repeat(130) { s = SpatialSpecReducer.reduce(s, SpatialAction.SelectPart(s.selectedPartId)) }
        val kept = s.dslCommandLog.filter { it.startsWith("SET_EXPLODE") || it.startsWith("SET_YAW") }
        p("select: ALPHA mutations before=$alphaOps after 130 no-op selections=$kept logSize=${s.dslCommandLog.size}")
        assertEquals(
            "re-selecting the already selected part changes nothing and must not be recorded as an applied mutation",
            before,
            same.dslCommandLog
        )
    }

    @Test
    fun v_journal_refusedEntriesAndIntentCap() {
        var s = G3Fixtures.confirmProposal(livingSeated(), "diagnose case ALPHA")
        val plan = s.activeRoomPlan
        repeat(6) {
            s = G3Fixtures.proposeAlpha(s, "diagnose case BETA")
            s = SpatialSpecReducer.reduce(s, SpatialAction.SelectPart(PartId.CORE_MANIFOLD))
            s = SpatialSpecReducer.reduce(s, SpatialAction.SetSectionDepth(0.30f + it * 0.01f))
        }
        p("intent cap: decisions=${s.intentLog.map { it.decision + ":" + it.caseId }} activeCase=${s.activeGeometryCaseId} planBefore=${plan != null} planNow=${s.activeRoomPlan != null}")
        assertTrue(s.intentLog.size <= SpatialSpecReducer.MAX_INTENT_LOG)
    }

    // ------------------------------------------------------------------ valeurs

    @Test
    fun v_values_livingRouteOffsetAlphaBetaExport() {
        val seated = livingSeated()
        p("values: native offset X=${seated.surfaceOffsetXMeters} Z=${seated.surfaceOffsetZMeters} yaw=${seated.turntableYawDeg} pitch=${seated.turntablePitchDeg}")
        val alphaP = G3Fixtures.proposeAlpha(seated)
        val ap = alphaP.pendingProposal!!
        p("values: ALPHA requested=${ap.roomPlan!!.requestedExplodeFraction} planned=${ap.roomPlan!!.plannedExplodeFraction} overrun=${ap.roomPlan!!.overrunMeters} maxExplode=${ap.roomPlan!!.maxFittingExplodeFraction} actions=${ap.actions.map { it.toDslString() }}")
        val alpha = SpatialSpecReducer.reduce(alphaP, SpatialAction.ConfirmCopilotProposal)
        p("values: ALPHA applied ${describe(alpha)}")
        p("values: ALPHA mutations=${alpha.intentLog.first().dslStatements}")
        val betaP = G3Fixtures.proposeAlpha(alpha, "diagnose case BETA")
        val bp = betaP.pendingProposal!!
        p("values: BETA requested=${bp.roomPlan!!.requestedExplodeFraction} planned=${bp.roomPlan!!.plannedExplodeFraction} actions=${bp.actions.map { it.toDslString() }}")
        val beta = SpatialSpecReducer.reduce(betaP, SpatialAction.ConfirmCopilotProposal)
        p("values: BETA applied ${describe(beta)}")
        p("values: BETA mutations=${beta.intentLog.first().dslStatements}")
        val infP = G3Fixtures.proposeAlpha(beta, "diagnose case ALPHA target +5 mm")
        val ip = infP.pendingProposal
        p("values: INFEASIBLE status=${ip?.status} best=${ip?.bestAchievableMarginMm} shortfall=${ip?.shortfallMm} limiting=${ip?.limitingRule}")
        val closed = SpatialSpecReducer.reduce(infP, SpatialAction.DismissCopilotProposal)
        val exported = SpatialSpecReducer.reduce(closed, SpatialAction.RequestSignOffExport)
        val brief = exported.lastSignOffBrief!!
        val json = EngineeringSignOffExporter { "2026-12-19T06:26:00Z" }.formatPrettyJson(brief)
        p("values: export dslEntryCount=${brief.dslEntryCount} compliance=${brief.complianceStatus} jsonBytes=${json.toByteArray(Charsets.UTF_8).size}")
        p("values: export applied log=${exported.dslCommandLog}")
        assertEquals(0.069344215f, seated.surfaceOffsetXMeters, 0.0005f)
        assertEquals(-0.2394239f, seated.surfaceOffsetZMeters, 0.0005f)
        assertEquals(0.62450004f, alpha.explodeFactor, 0.0005f)
        assertEquals(0.6919999f, beta.explodeFactor, 0.0005f)
        assertEquals(1, bp.actions.filterIsInstance<SpatialAction.SetSurfaceOffset>().size)
    }

    private fun oldBoxes(parts: List<PartBoxSpec>): List<PartBoxSpec> = parts.map { part ->
        when (part.partId) {
            PartId.BASE_RING -> part.copy(sizeMeters = Vec3(0.20f, 0.045f, 0.20f))
            PartId.CORE_MANIFOLD -> part.copy(sizeMeters = Vec3(0.140f, 0.226f, 0.140f))
            PartId.THERMAL_RADIATOR -> part.copy(
                centerMeters = Vec3(0.165f, 0.015f, -0.01f),
                sizeMeters = Vec3(0.15f, 0.185f, 0.042f)
            )
            else -> part
        }
    }

    private fun perPartOverflow(
        caseSpec: GeometryCaseSpec,
        surface: DetectedHorizontalSurface,
        yawDeg: Float,
        explode: Float,
        offsetX: Float,
        offsetZ: Float
    ): String {
        val yaw = Math.toRadians(yawDeg.toDouble())
        val cy = cos(yaw).toFloat()
        val sy = sin(yaw).toFloat()
        return PartId.entries.joinToString(" ") { id ->
            val box = EffectiveGeometry.boxFor(caseSpec, id, explode, DesignVariant.REV_A_BASELINE)
            val half = box.sizeMeters * 0.5f
            val corners = ArrayList<Pair<Float, Float>>()
            for (dx in listOf(-half.x, half.x)) for (dz in listOf(-half.z, half.z)) {
                val x = box.centerMeters.x + dx
                val z = box.centerMeters.z + dz
                corners += (x * cy + z * sy) to (-x * sy + z * cy)
            }
            val fp = ProjectedFootprint(
                corners.minOf { it.first }, corners.maxOf { it.first },
                corners.minOf { it.second }, corners.maxOf { it.second }, corners
            )
            val o = TableFitPlanner.overflowComponents(surface, fp, offsetX, offsetZ)
            String.format(java.util.Locale.US, "%s=%.2fmm", id.name.take(4), o.worstMeters * 1000f)
        }
    }

    @Test
    fun v_clamp62to60_isGeometricNotAWeakenedFitCheck() {
        val living = realLiving()
        val newAlpha = OfflineGeometryCases.forCaseName(OfflineGeometryCases.CASE_ALPHA, emptyMap())
        val oldAlpha = newAlpha.copy(parts = oldBoxes(newAlpha.parts))
        val newBase = EffectiveGeometry.variantCase(DesignVariant.REV_A_BASELINE)
        val oldBase = newBase.copy(parts = oldBoxes(newBase.parts))
        fun seatOffset(base: GeometryCaseSpec): Pair<Float, Float> {
            val fp = TableFitPlanner.projectedFootprint(caseSpec = base, yawDeg = -18f, explodeFraction = 0f, scale = 1f)
            val r = SeatedPlacementPlanner.inViewOffset(living, 0f, -0.25599998f, fp, true)
            return r.offsetXMeters to r.offsetZMeters
        }
        val oldSeat = seatOffset(oldBase)
        val newSeat = seatOffset(newBase)
        p("clamp: v11 seat planner with OLD boxes -> offset=$oldSeat (GPT replay on 7574a92: 0.077285655, -0.2668432)")
        p("clamp: v11 seat planner with NEW boxes -> offset=$newSeat (G3 claim: 0.069344215, -0.2394239)")
        val state = livingInitial(living)
        listOf("OLD boxes" to oldAlpha, "NEW boxes" to newAlpha).forEach { (boxLabel, caseSpec) ->
            listOf("OLD seat" to oldSeat, "NEW seat" to newSeat).forEach { (seatLabel, seat) ->
                val s = state.copy(
                    surfaceOffsetXMeters = seat.first,
                    surfaceOffsetZMeters = seat.second,
                    surfaceSnappedToCenter = false,
                    turntablePitchDeg = 0f
                )
                val plan = RoomDiagnosisPlanner.plan(caseSpec, s, 0.62450004f, 1f, requestedYawDeg = -24f)
                p("clamp: ALPHA $boxLabel @ $seatLabel -> planned=${plan.plannedExplodeFraction} overrunAtRequest=${plan.overrunMeters} " +
                    "perPart@62.45%: ${perPartOverflow(caseSpec, living, -24f, 0.62450004f, seat.first, seat.second)}")
            }
        }
        assertEquals(0.0773f, oldSeat.first, 0.001f)
        assertEquals(-0.2668f, oldSeat.second, 0.001f)
        assertEquals(TableFitPlanner.EDGE_PADDING_METERS, 0.05f, 0f)
    }

    @Test
    fun v_values_museumPreviewVersusAlphaProposal() {
        val oval = G3Fixtures.table(0.9965252f, 0.9965229f, cx = -0.04312381f, cz = -2.6343086f, contour = true, id = "PICO-MESH-MUSEUM")
        var s = SpatialSpecReducer.reduce(
            G3Fixtures.seated(oval).copy(surfaceViewerX = 0f, surfaceViewerZ = -0.256f),
            SpatialAction.SnapToSurface(oval)
        )
        p("museum: seat ${describe(s)}")
        repeat(4) { s = SpatialSpecReducer.reduce(s, SpatialAction.ScaleAssemblyBy(1.14f)) }
        p("museum: after 4 x Scale+ ${describe(s)}")
        val proposed = G3Fixtures.proposeAlpha(s)
        val plan = proposed.pendingProposal!!.roomPlan!!
        val v = SceneVerdictPolicy.evaluate(proposed)
        p("museum: ALPHA proposal summary='${plan.summaryLine}' overrun=${plan.overrunMeters} verdict=${v.primary} | ${v.secondary}")
    }

    @Test
    fun v_values_formerPublishedFixturesNowBehaveDifferently() {
        val medium = G3Fixtures.table(0.70f, 0.40f, cx = 0f, cz = -0.4f, contour = false, id = "PICO-MESH-070x040")
        val seatedMedium = SpatialSpecReducer.reduce(
            G3Fixtures.seated(medium).copy(surfaceViewerPoseAvailable = false),
            SpatialAction.SnapToSurface(medium)
        )
        p("fixture 0.70x0.40: seat ${describe(seatedMedium)}")
        val pm = G3Fixtures.proposeAlpha(seatedMedium).pendingProposal
        p("fixture 0.70x0.40: ALPHA status=${pm?.status} view=${pm?.roomPlan?.viewMode} planned=${pm?.roomPlan?.plannedExplodeFraction} scale=${pm?.roomPlan?.plannedScale} summary='${pm?.roomPlan?.summaryLine}'")
        val tiny = G3Fixtures.table(0.30f, 0.22f, cx = 0f, cz = -0.4f, contour = true, id = "PICO-MESH-030x022")
        val seatedTiny = SpatialSpecReducer.reduce(
            G3Fixtures.seated(tiny).copy(surfaceViewerPoseAvailable = false),
            SpatialAction.SnapToSurface(tiny)
        )
        p("fixture 0.30x0.22 (minimum detectable table): seat ${describe(seatedTiny)}")
        val pt = G3Fixtures.proposeAlpha(seatedTiny).pendingProposal
        p("fixture 0.30x0.22: ALPHA status=${pt?.status} view=${pt?.roomPlan?.viewMode} iso=${pt?.roomPlan?.isolatedPartIds} scale=${pt?.roomPlan?.plannedScale} refused=${pt?.roomPlan?.refused} summary='${pt?.roomPlan?.summaryLine}'")
        val confirmedTiny = SpatialSpecReducer.reduce(G3Fixtures.proposeAlpha(seatedTiny), SpatialAction.ConfirmCopilotProposal)
        p("fixture 0.30x0.22: after confirm ${describe(confirmedTiny)} lastDecision=${confirmedTiny.intentLog.firstOrNull()?.decision}")
    }

    @Test
    fun v_c2_sameBoxInCatalogCaseAndRender() {
        PartId.entries.forEach { id ->
            val nominal = SpatialSpecCatalog.requirePart(id, DesignVariant.REV_A_BASELINE)
            val base = GeometryBaseCatalog.baseParts.first { it.partId == id }
            val alpha = OfflineGeometryCases.forCaseName(OfflineGeometryCases.CASE_ALPHA, emptyMap()).parts.first { it.partId == id }
            p("c2: $id nominal=${nominal.dimensionsMeters}@${nominal.basePosition} base=${base.sizeMeters}@${base.centerMeters} alphaCase=${alpha.sizeMeters}@${alpha.centerMeters}")
        }
        val plainSeat = livingSeated()
        PartId.entries.forEach { id ->
            p("c2: render local scale at the plain seat (no section, no case) $id = ${com.yannabadie.spatialspeccopilot.model.PartRenderScalePolicy.localScale(plainSeat, id)}")
        }
        val alphaApplied = G3Fixtures.confirmProposal(livingSeated(), "diagnose case ALPHA").let {
            SpatialSpecReducer.reduce(it, SpatialAction.SetSectionCut(enabled = false, axis = it.sectionAxis, depth = it.sectionDepth))
        }
        PartId.entries.forEach { id ->
            val scale = com.yannabadie.spatialspeccopilot.model.PartRenderScalePolicy.localScale(alphaApplied, id)
            p("c2: render local scale with ALPHA applied $id = $scale")
        }
    }

    // ------------------------------------------------------------------ additional checks

    /** D5: on a seat that already overflows, a gesture that reduces the overflow must be accepted. */
    @Test
    fun d_guard_scaleDownMustBeAcceptedWhenItReducesAnExistingOverflow() {
        val narrow = G3Fixtures.table(0.65f, 0.31f, cx = 0f, cz = 0f, contour = false)
        var s = SpatialSpecReducer.reduce(
            G3Fixtures.seated(narrow).copy(surfaceViewerPoseAvailable = false, turntableYawDeg = 0f),
            SpatialAction.SnapToSurface(narrow)
        )
        val seatOverflow = overflow(s)
        p("scale-down: 0.65x0.31 seat scale=${s.assemblyScale} yaw=${s.turntableYawDeg} fits=${TableFitPlanner.fitsAt(s)} overflow=$seatOverflow")
        repeat(2) {
            s = SpatialSpecReducer.reduce(s, SpatialAction.ScaleAssemblyBy(0.88f))
            p("scale-down: press ${it + 1} -> scale=${s.assemblyScale} fits=${TableFitPlanner.fitsAt(s)} overflow=${overflow(s)} headline=${s.copilotHeadline}")
        }
        assertTrue("the seat overflows before the gesture (precondition)", seatOverflow > 0.0005f)
        assertEquals("two Scale - presses must reach 0.7744x", 0.7744f, s.assemblyScale, 0.001f)
        assertTrue("at 0.7744x the view fits", TableFitPlanner.fitsAt(s))
    }

    /** D4 through the preset path: preset 5 replays RESET_STAGE() and reaches the same branch as the button. */
    @Test
    fun d_guard_resetPresetWhileSeatedMustNotTiltIntoOverflow() {
        val t = G3Fixtures.table(0.65f, 0.405f, cx = 0f, cz = -0.4f, contour = false)
        val seated = SpatialSpecReducer.reduce(
            G3Fixtures.seated(t).copy(surfaceViewerPoseAvailable = false),
            SpatialAction.SnapToSurface(t)
        )
        val preset = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(seated, "", CopilotScenarioId.NOMINAL_STAGE_RESET)
        ).toExecutableAction()
        val after = SpatialSpecReducer.reduce(seated, preset)
        p("reset-preset: steps=${preset.steps.map { it.toDslString() }} seat ${describe(seated)}")
        p("reset-preset: after ${describe(after)} decision=${after.intentLog.firstOrNull()?.decision}")
        assertTrue("seated state fits before the preset (precondition)", TableFitPlanner.fitsAt(seated))
        assertTrue(
            "preset 5 (RESET_STAGE) while seated must keep a fitting pose (pitch=${after.turntablePitchDeg}, overflow=${overflow(after)})",
            TableFitPlanner.fitsAt(after)
        )
    }

    /** D6: the intent cap must not evict the APPLIED entry of the case that is still active. */
    @Test
    fun d_journal_intentCapMustKeepTheAppliedEntryOfTheActiveCase() {
        var s = G3Fixtures.confirmProposal(livingSeated(), "diagnose case ALPHA")
        val activeCase = s.activeGeometryCaseId
        repeat(6) {
            s = G3Fixtures.proposeAlpha(s, "diagnose case BETA")
            // an accepted geometry gesture changes the frozen context: the pending BETA is invalidated
            s = SpatialSpecReducer.reduce(s, SpatialAction.SetExplodeFactor(0.30f + it * 0.01f))
        }
        p("intent-cap: decisions=${s.intentLog.map { it.decision + ":" + it.caseId }} activeCase=${s.activeGeometryCaseId} (was $activeCase) explode=${s.explodeFactor}")
        assertEquals("the applied case is still active (precondition)", activeCase, s.activeGeometryCaseId)
        assertTrue(
            "the invalidated proposals were logged as REFUSED (precondition)",
            s.intentLog.count { it.decision == "REFUSED" } >= 5
        )
        assertTrue(
            "the APPLIED entry of the active case must survive the intent cap",
            s.intentLog.any { it.decision == "APPLIED" && it.caseId == s.activeGeometryCaseId }
        )
    }

    /** D6: every path that drops a pending proposal must leave a REFUSED entry, as the context paths do. */
    @Test
    fun d_journal_droppedProposalMustLeaveARefusedEntry() {
        val pending = G3Fixtures.proposeAlpha(livingSeated())
        val proposal = pending.pendingProposal!!
        val preset = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(pending, "", CopilotScenarioId.FULL_CLEARANCE_AUDIT)
        ).toExecutableAction()
        val silent = ArrayList<String>()
        listOf(
            "TOGGLE_VARIANT" to SpatialAction.ToggleDesignVariant,
            "RESET_STAGE" to SpatialAction.ResetWorkspace,
            "EXEC_PLAN preset 1" to preset,
            "SET_YAW(-20) (context path, control)" to SpatialAction.SetTurntableYaw(-20f)
        ).forEach { (label, action) ->
            val after = SpatialSpecReducer.reduce(pending, action)
            val refused = after.intentLog.any { it.decision == "REFUSED" && it.intentId == proposal.intentId }
            p(
                "dropped-proposal: $label -> pendingNow=${after.pendingProposal != null} " +
                    "decisions=${after.intentLog.map { it.decision + ":" + (it.caseId ?: it.intentId) }} refusedEntry=$refused"
            )
            if (after.pendingProposal == null && !refused) silent += label
        }
        assertTrue("a pending proposal was dropped without a REFUSED entry by: $silent", silent.isEmpty())
    }

    private fun sameGeometry(a: SpatialSpecState, b: SpatialSpecState): Boolean =
        a.assemblyScale == b.assemblyScale && a.explodeFactor == b.explodeFactor &&
            a.turntableYawDeg == b.turntableYawDeg && a.turntablePitchDeg == b.turntablePitchDeg &&
            a.isolatedPartIds == b.isolatedPartIds && a.designVariant == b.designVariant &&
            a.activeGeometryCaseId == b.activeGeometryCaseId && a.sectionCutEnabled == b.sectionCutEnabled &&
            a.sectionAxis == b.sectionAxis && a.sectionDepth == b.sectionDepth &&
            a.surfaceOffsetXMeters == b.surfaceOffsetXMeters && a.surfaceOffsetZMeters == b.surfaceOffsetZMeters

    /** What the reducer core would produce for a step, without the guard (only the step kinds of the presets). */
    private fun unguardedCandidate(before: SpatialSpecState, step: SpatialAction): SpatialSpecState? = when (step) {
        is SpatialAction.SetExplodeFactor -> before.copy(explodeFactor = step.factor.coerceIn(0f, 1f))
        is SpatialAction.SetTurntableYaw -> before.copy(turntableYawDeg = step.yawDeg)
        is SpatialAction.SetDesignVariant -> before.copy(
            designVariant = step.variant,
            activeGeometryCaseId = null,
            activeGeometryCase = null,
            caseOverrides = emptyMap(),
            isolatedPartIds = emptyList()
        )
        else -> null
    }

    /**
     * Emulates, on the code under review, the all-or-nothing rule decided in D1: the steps are replayed
     * through the public reducer; a guarded step (geometry, pose, section) that is refused, or that makes
     * the view overflow more than before, refuses the whole plan; so does a final cleanup that reveals an
     * overflow. The seated reset is emulated with the locked pitch of D4. Exact when the start state fits
     * (the current guard and the common acceptance rule then agree); for a seat that already overflows,
     * the candidate of a refused step is rebuilt by hand and compared by overflow.
     */
    private fun emulateAllOrNothing(start: SpatialSpecState, plan: SpatialAction.ExecuteCopilotPlan): String {
        var cursor = start.copy(tableFitRefusalMessage = null)
        plan.steps.forEachIndexed { index, step ->
            val before = cursor
            var after = SpatialSpecReducer.reduce(before, step)
            val seatedAfter = after.surfacePlacementMode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE &&
                after.detectedSurface.isDetected
            if (step == SpatialAction.ResetWorkspace && seatedAfter) {
                after = after.copy(turntablePitchDeg = 0f)
            }
            val category = SpatialActionClassifier.classify(step)
            val guarded = category == SpatialActionCategory.GEOMETRY ||
                category == SpatialActionCategory.POSE ||
                category == SpatialActionCategory.SECTION
            if (guarded) {
                val beforeFits = TableFitPlanner.fitsAt(before)
                val refusedByGuard = after.tableFitRefusalMessage != null && sameGeometry(before, after)
                if (beforeFits) {
                    if (refusedByGuard || !TableFitPlanner.fitsAt(after)) {
                        return "REFUSED at step ${index + 1} ${step.toDslString()}"
                    }
                } else if (refusedByGuard) {
                    val candidate = unguardedCandidate(before, step)
                        ?: return "UNKNOWN at step ${index + 1} ${step.toDslString()} (candidate not emulated)"
                    if (overflow(candidate) > overflow(before) + 0.00001f) {
                        return "REFUSED at step ${index + 1} ${step.toDslString()} (overflow ${overflow(before)} -> ${overflow(candidate)})"
                    }
                    after = candidate
                } else if (overflow(after) > overflow(before) + 0.00001f) {
                    return "REFUSED at step ${index + 1} ${step.toDslString()} (overflow ${overflow(before)} -> ${overflow(after)})"
                }
            }
            cursor = after
        }
        val cleaned = cursor.copy(
            activeGeometryCaseId = null,
            activeGeometryCase = null,
            caseOverrides = emptyMap(),
            isolatedPartIds = emptyList(),
            manualAvionicsOffsetXMeters = 0f,
            manualAvionicsOffsetYMeters = 0f
        )
        val cleanupAccepted = TableFitPlanner.fitsAt(cleaned) ||
            (!TableFitPlanner.fitsAt(cursor) && overflow(cleaned) <= overflow(cursor) + 0.00001f)
        return if (cleanupAccepted) {
            "APPLIED explode=${cleaned.explodeFactor} yaw=${cleaned.turntableYawDeg} scale=${cleaned.assemblyScale} " +
                "pitch=${cleaned.turntablePitchDeg} fits=${TableFitPlanner.fitsAt(cleaned)} overflow=${overflow(cleaned)}"
        } else {
            "REFUSED at cleanup (clearing the isolation or the case reveals overflow=${overflow(cleaned)})"
        }
    }

    /**
     * Emulates the rule decided in D1: the plan is one gesture, judged once on its final state. The
     * candidate is the state the reducer core would produce for the preset steps without any
     * intermediate guard, followed by the final cleanup. The reference state is the state before the
     * plan, or the state right after a reset step (which follows its own rule, D4). The candidate is
     * accepted when it fits, or when the reference already overflowed and the candidate does not
     * overflow more. Returns the outcome and the candidate.
     */
    private fun emulateJudgeOnce(
        start: SpatialSpecState,
        plan: SpatialAction.ExecuteCopilotPlan
    ): Pair<String, SpatialSpecState?> {
        var cursor = start
        var reference = start
        for (step in plan.steps) {
            cursor = when (step) {
                is SpatialAction.SetDesignVariant,
                is SpatialAction.SetExplodeFactor,
                is SpatialAction.SetTurntableYaw -> unguardedCandidate(cursor, step)!!
                is SpatialAction.SetSectionCut -> cursor.copy(
                    sectionCutEnabled = step.enabled,
                    sectionAxis = step.axis ?: cursor.sectionAxis,
                    sectionDepth = step.depth ?: cursor.sectionDepth
                )
                is SpatialAction.SetClearanceZones,
                is SpatialAction.SetMeasurementPins,
                is SpatialAction.SelectPart -> SpatialSpecReducer.reduce(cursor, step)
                SpatialAction.ResetWorkspace -> {
                    val reset = SpatialSpecReducer.reduce(cursor, step)
                    val seated = reset.surfacePlacementMode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE &&
                        reset.detectedSurface.isDetected
                    (if (seated) reset.copy(turntablePitchDeg = 0f) else reset).also { reference = it }
                }
                else -> return "UNKNOWN (step ${step.toDslString()} not emulated)" to null
            }
        }
        val candidate = cursor.copy(
            activeGeometryCaseId = null,
            activeGeometryCase = null,
            caseOverrides = emptyMap(),
            isolatedPartIds = emptyList(),
            manualAvionicsOffsetXMeters = 0f,
            manualAvionicsOffsetYMeters = 0f
        )
        val accepted = TableFitPlanner.fitsAt(candidate) ||
            (!TableFitPlanner.fitsAt(reference) && overflow(candidate) <= overflow(reference) + 0.00001f)
        val text = if (accepted) {
            "APPLIED variant=${candidate.designVariant} explode=${candidate.explodeFactor} yaw=${candidate.turntableYawDeg} " +
                "scale=${candidate.assemblyScale} pitch=${candidate.turntablePitchDeg} fits=${TableFitPlanner.fitsAt(candidate)} overflow=${overflow(candidate)}"
        } else {
            "REFUSED (final state overflow=${overflow(candidate)}, reference overflow=${overflow(reference)})"
        }
        return text to candidate
    }

    /**
     * D1: expected outcome for the five presets, per room and start state, under the decided rule
     * (final state judged once) and, for the record, under the rejected step-by-step replay.
     */
    @Test
    fun v_d1_expectedOutcomePerRoomAndPreset() {
        val living = livingSeated()
        val livingAlpha = G3Fixtures.confirmProposal(living, "diagnose case ALPHA")
        val livingBeta = G3Fixtures.confirmProposal(livingAlpha, "diagnose case BETA")
        val bed = bedroomSeated()
        val bedAlpha = G3Fixtures.confirmProposal(bed)
        var emulationChecked = 0
        var emulationMismatch = 0
        listOf(
            "living@native" to living,
            "living+ALPHA" to livingAlpha,
            "living+ALPHA+BETA" to livingBeta,
            "bedroom@seat" to bed,
            "bedroom+ALPHA" to bedAlpha
        ).forEach { (label, start) ->
            p("d1-final: $label start ${describe(start)}")
            CopilotScenarioId.values().forEach { id ->
                val response = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(start, "", id))
                if (response.unrecognized || response.toProposalAction() != null) return@forEach
                val plan = response.toExecutableAction()
                val (decided, candidate) = emulateJudgeOnce(start, plan)
                val rejected = emulateAllOrNothing(start, plan)
                val now = SpatialSpecReducer.reduce(start, plan)
                // fidelity of the emulation: when the current code applied every step, both final states agree
                val currentAppliedEverything = plan.steps.none { it == SpatialAction.ResetWorkspace } &&
                    candidate != null && rejected.startsWith("APPLIED")
                if (currentAppliedEverything) {
                    emulationChecked++
                    if (!sameGeometry(candidate!!, now)) emulationMismatch++
                }
                p(
                    "d1-final: $label $id -> final-state rule: $decided || step-by-step replay: $rejected || " +
                        "current code: decision=${now.intentLog.firstOrNull()?.decision} variant=${now.designVariant} " +
                        "explode=${now.explodeFactor} yaw=${now.turntableYawDeg} scale=${now.assemblyScale} " +
                        "pitch=${now.turntablePitchDeg} iso=${now.isolatedPartIds} fits=${TableFitPlanner.fitsAt(now)} " +
                        "headline=${now.copilotHeadline.take(60)}"
                )
            }
        }
        p("d1-final: emulation checked against the reducer on $emulationChecked fully applied plans, mismatches=$emulationMismatch")
        assertEquals("the hand-built candidate must equal the reducer result when every step was applied", 0, emulationMismatch)
    }

    /**
     * D1 in the nominal room right after the nominal ALPHA step: preset 4 "Simulate Rev B Fix". Its final
     * state (Rev B, 35 %, -18 deg) fits the table, so the plan must be applied as a whole. The code under
     * review refuses the variant switch at an intermediate state and still announces "Rev B Verified".
     */
    @Test
    fun d_c1_revBPresetAfterAlphaMustLeaveTheModelInRevB() {
        val start = G3Fixtures.confirmProposal(livingSeated(), "diagnose case ALPHA")
        val plan = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(start, "", CopilotScenarioId.SIMULATE_REV_B_MITIGATION)
        ).toExecutableAction()
        val after = SpatialSpecReducer.reduce(start, plan)
        val entry = after.intentLog.first()
        p("revb-after-alpha: start ${describe(start)}")
        p("revb-after-alpha: after variant=${after.designVariant} advisories=${after.auditSummary.warningParts} ${describe(after)}")
        p("revb-after-alpha: headline=${after.copilotHeadline} | advisory=${after.copilotAdvisory}")
        p(
            "revb-after-alpha: intent decision=${entry.decision} resultingVariant=${entry.resultingVariant} " +
                "resultingAdvisories=${entry.resultingAdvisories} statements=${entry.dslStatements}"
        )
        p("revb-after-alpha: final-state rule -> ${emulateJudgeOnce(start, plan).first}")
        assertTrue(
            "an APPLIED Rev B preset must leave the model in Rev B (variant=${after.designVariant}, headline=${after.copilotHeadline})",
            entry.decision != "APPLIED" || after.designVariant == DesignVariant.REV_B_MITIGATED
        )
        assertEquals("the final state of the preset fits, so the plan is applied", "APPLIED", entry.decision)
        assertEquals(0.35f, after.explodeFactor, 0.006f)
        assertEquals(-18f, after.turntableYawDeg, 0.6f)
        assertTrue(TableFitPlanner.fitsAt(after))
    }

    /** Step-by-step replay, kept for the record (rejected rule): see v_d1_expectedOutcomePerRoomAndPreset. */
    @Test
    fun v_d1_allOrNothingRuleOutcomePerRoomAndPreset() {
        val living = livingSeated()
        val livingAlpha = G3Fixtures.confirmProposal(living, "diagnose case ALPHA")
        val livingBeta = G3Fixtures.confirmProposal(livingAlpha, "diagnose case BETA")
        val bed = bedroomSeated()
        val bedAlpha = G3Fixtures.confirmProposal(bed)
        listOf(
            "living@native" to living,
            "living+ALPHA" to livingAlpha,
            "living+ALPHA+BETA" to livingBeta,
            "bedroom@seat" to bed,
            "bedroom+ALPHA" to bedAlpha
        ).forEach { (label, start) ->
            p("d1-rule: $label start ${describe(start)}")
            CopilotScenarioId.values().forEach { id ->
                val response = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(start, "", id))
                if (response.unrecognized || response.toProposalAction() != null) return@forEach
                val plan = response.toExecutableAction()
                val outcome = emulateAllOrNothing(start, plan)
                val now = SpatialSpecReducer.reduce(start, plan)
                p(
                    "d1-rule: $label $id -> $outcome | current code: decision=${now.intentLog.firstOrNull()?.decision} " +
                        "explode=${now.explodeFactor} yaw=${now.turntableYawDeg} scale=${now.assemblyScale} " +
                        "pitch=${now.turntablePitchDeg} iso=${now.isolatedPartIds} fits=${TableFitPlanner.fitsAt(now)}"
                )
            }
        }
    }
}
