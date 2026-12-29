package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class G4Cause1PlacementTest {
    private val tolerance = 0.0005f

    private fun decisionFor(row: String, id: CopilotScenarioId): String {
        val expected = mapOf(
            "living@native" to mapOf(
                CopilotScenarioId.FULL_CLEARANCE_AUDIT to "APPLIED",
                CopilotScenarioId.ISOLATE_CRITICAL_GAPS to "APPLIED",
                CopilotScenarioId.AVIONICS_THERMAL_SECTION to "APPLIED",
                CopilotScenarioId.SIMULATE_REV_B_MITIGATION to "APPLIED",
                CopilotScenarioId.NOMINAL_STAGE_RESET to "APPLIED"
            ),
            "living+ALPHA" to mapOf(
                CopilotScenarioId.FULL_CLEARANCE_AUDIT to "APPLIED",
                CopilotScenarioId.ISOLATE_CRITICAL_GAPS to "APPLIED",
                CopilotScenarioId.AVIONICS_THERMAL_SECTION to "APPLIED",
                CopilotScenarioId.SIMULATE_REV_B_MITIGATION to "APPLIED",
                CopilotScenarioId.NOMINAL_STAGE_RESET to "APPLIED"
            ),
            "living+ALPHA+BETA" to mapOf(
                CopilotScenarioId.FULL_CLEARANCE_AUDIT to "APPLIED",
                CopilotScenarioId.ISOLATE_CRITICAL_GAPS to "APPLIED",
                CopilotScenarioId.AVIONICS_THERMAL_SECTION to "APPLIED",
                CopilotScenarioId.SIMULATE_REV_B_MITIGATION to "APPLIED",
                CopilotScenarioId.NOMINAL_STAGE_RESET to "APPLIED"
            ),
            "bedroom@seat" to mapOf(
                CopilotScenarioId.FULL_CLEARANCE_AUDIT to "REFUSED",
                CopilotScenarioId.ISOLATE_CRITICAL_GAPS to "REFUSED",
                CopilotScenarioId.AVIONICS_THERMAL_SECTION to "REFUSED",
                CopilotScenarioId.SIMULATE_REV_B_MITIGATION to "REFUSED",
                CopilotScenarioId.NOMINAL_STAGE_RESET to "APPLIED"
            ),
            "bedroom+ALPHA" to mapOf(
                CopilotScenarioId.FULL_CLEARANCE_AUDIT to "REFUSED",
                CopilotScenarioId.ISOLATE_CRITICAL_GAPS to "REFUSED",
                CopilotScenarioId.AVIONICS_THERMAL_SECTION to "REFUSED",
                CopilotScenarioId.SIMULATE_REV_B_MITIGATION to "REFUSED",
                CopilotScenarioId.NOMINAL_STAGE_RESET to "APPLIED"
            )
        )
        return expected.getValue(row).getValue(id)
    }

    /**
     * The first button a judge pressed on arrival answered « OVERFLOW REFUSED »: 75% did not fit where the module stood, 55% did. A scenario
     * opens the module as wide as the table allows at this place, its own number at most.
     */
    @Test
    fun aScenarioPressedOnArrivalIsNotRefused() {
        val table = G4Fixtures.realLiving()
        val reduced = mutableSetOf<CopilotScenarioId>()
        var applied = 0
        for (degrees in 0 until 360 step 15) for (away in listOf(0.6f, 0.9f, 1.4f, 2.0f)) {
            val angle = Math.toRadians(degrees.toDouble())
            val seen = SpatialSpecState().copy(surfaceCandidates = listOf(table)).let {
                SpatialSpecReducer.reduce(
                    it,
                    SpatialAction.UpdateViewerPose(table.centerXMeters + away * Math.sin(angle).toFloat(), table.centerZMeters + away * Math.cos(angle).toFloat(), true)
                )
            }
            val arrived = SpatialSpecReducer.reduce(seen, SpatialAction.SnapToSurface())
            for (id in CopilotScenarioId.entries) {
                val plan = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(arrived, "", id)).toExecutableAction()
                val after = SpatialSpecReducer.reduce(arrived, plan)
                val what = "$id, $degrees deg, $away m: ${after.copilotHeadline} | ${after.copilotAdvisory}"
                if (after.intentLog.first().decision == "REFUSED") {
                    // At one end of the table not even the closed module fits, in Rev B: the refusal has no opening to offer.
                    assertFalse(what, "explode <=" in after.copilotAdvisory)
                    continue
                }
                applied++
                assertTrue(what, TableFitPlanner.fitsAt(after))
                val asked = plan.steps.filterIsInstance<SpatialAction.SetExplodeFactor>().singleOrNull()?.factor ?: continue
                assertTrue(what, after.explodeFactor <= asked)
                if (after.explodeFactor < asked) {
                    reduced += id
                    assertFalse("$what: no wider", TableFitPlanner.fitsAt(after, explodeFraction = after.explodeFactor + 0.011f))
                }
                // Every percentage written is the one on the table, or the place of the cut.
                val written = Regex("""(\d+)%""").findAll("${after.copilotHeadline} ${after.copilotAdvisory}").map { it.groupValues[1].toInt() }.toSet()
                assertTrue("$what: $written", written.contains(Math.round(after.explodeFactor * 100)) && (written - Math.round(after.explodeFactor * 100) - 50).isEmpty())
            }
        }
        assertTrue("$applied of 480, $reduced", applied > 460 && CopilotScenarioId.ISOLATE_CRITICAL_GAPS in reduced)
        val simulator = G4Fixtures.livingSeated()
        val gaps = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(simulator, "", CopilotScenarioId.ISOLATE_CRITICAL_GAPS)).toExecutableAction()
        val opened = SpatialSpecReducer.reduce(simulator, gaps)
        assertEquals(0.55f, opened.explodeFactor, 1e-4f)
        assertTrue(opened.copilotHeadline, "Explode 55%, all this table allows here" in opened.copilotHeadline)
        // A number typed by the judge is not changed behind their back: the refusal says what fits.
        val typed = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(simulator, "Explode assembly to 75% with yaw -28 and show the tightest gap")).toExecutableAction()
        val refused = SpatialSpecReducer.reduce(simulator, typed)
        assertEquals("${typed.steps} -> ${refused.copilotHeadline}", "REFUSED", refused.intentLog.first().decision)
        assertTrue(refused.copilotAdvisory, "explode <= 55%" in refused.copilotAdvisory)
    }

    @Test
    fun presetOutcomeTableMatchesD1Specification() {
        val probeStates = mapOf(
            "living@native" to G4Fixtures.livingSeated(),
            "living+ALPHA" to G3Fixtures.confirmProposal(G4Fixtures.livingSeated(), "diagnose case ALPHA"),
            "living+ALPHA+BETA" to G3Fixtures.confirmProposal(
                G3Fixtures.confirmProposal(G4Fixtures.livingSeated(), "diagnose case ALPHA"),
                "diagnose case BETA"
            ),
            "bedroom@seat" to G4Fixtures.bedroomSeated(),
            "bedroom+ALPHA" to G3Fixtures.confirmProposal(G4Fixtures.bedroomSeated())
        )
        val rows = listOf("living@native", "living+ALPHA", "living+ALPHA+BETA", "bedroom@seat", "bedroom+ALPHA")
        rows.forEach { row ->
            val start = probeStates.getValue(row)
            CopilotScenarioId.entries.forEach { id ->
                val expected = decisionFor(row, id)
                val plan = OfflineGeometryCopilotClient().evaluate(
                    SpatialCopilotRequest.fromState(start, "", id)
                ).toExecutableAction()
                val after = SpatialSpecReducer.reduce(start, plan)
                val entry = after.intentLog.first()
                assertEquals("D1 table $row/$id decision (${G4Fixtures.describe(after)})", expected, entry.decision)
                if (expected == "REFUSED") {
                    assertTrue("$row/$id refused must keep previous geometry", G4Fixtures.sameGeometry(start, after))
                    assertEquals("Refused · nothing was changed", after.copilotHeadline)
                    assertTrue("$row/$id refused statements must be empty: ${entry.dslStatements}", entry.dslStatements.isEmpty())
                    assertEquals("$row/$id refused must not append mutations", start.dslCommandLog, after.dslCommandLog)
                    assertNotNull("$row/$id refused must carry the guard message", after.tableFitRefusalMessage)
                } else {
                    val stateChanged = !G4Fixtures.sameGeometry(start, after) ||
                        after.dslCommandLog != start.dslCommandLog ||
                        after.selectedPartId != start.selectedPartId ||
                        after.showClearanceZones != start.showClearanceZones ||
                        after.showMeasurementPins != start.showMeasurementPins
                    if (stateChanged) {
                        assertTrue(
                            "$row/$id APPLIED state change must journal at least one applied statement",
                            entry.dslStatements.isNotEmpty()
                        )
                    }
                    if (!plan.steps.contains(SpatialAction.ResetWorkspace)) {
                        assertTrue(
                            "$row/$id applied must fit or not increase overflow: ${G4Fixtures.describe(after)}",
                            TableFitPlanner.fitsAt(after) || G4Fixtures.overflow(after) <= G4Fixtures.overflow(start) + tolerance
                        )
                    } else {
                        assertTrue(
                            "$row/$id applied reset overflow stays within the reset reference: ${G4Fixtures.describe(after)}",
                            TableFitPlanner.fitsAt(after) || after.tableFitRefusalMessage != null
                        )
                    }
                    assertTrue(
                        "$row/$id APPLIED statements must only list real mutations: ${entry.dslStatements}",
                        entry.dslStatements.all { stmt ->
                            when {
                                stmt.startsWith("SET_YAW(") -> {
                                    val v = Regex("""SET_YAW\(([-0-9.]+)\)""").find(stmt)!!.groupValues[1].toFloat()
                                    kotlin.math.abs(after.turntableYawDeg - v) <= 0.6f
                                }
                                stmt.startsWith("SET_EXPLODE(") -> {
                                    val v = Regex("""SET_EXPLODE\(([-0-9.]+)\)""").find(stmt)!!.groupValues[1].toFloat()
                                    kotlin.math.abs(after.explodeFactor - v) <= 0.006f
                                }
                                stmt.startsWith("SET_VARIANT(") -> {
                                    val v = stmt.substringAfter("SET_VARIANT(").substringBefore(")")
                                    v == after.designVariant.name
                                }
                                stmt.startsWith("SET_SCALE(") -> {
                                    val v = Regex("""SET_SCALE\(([-0-9.]+)x\)""").find(stmt)!!.groupValues[1].toFloat()
                                    kotlin.math.abs(after.assemblyScale - v) <= 0.006f
                                }
                                else -> true
                            }
                        }
                    )
                }
            }
        }
    }

    @Test
    fun freePromptWithScaleStepIsJudgedOnceAllOrNothing() {
        val start = G4Fixtures.bedroomSeated()
        val response = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(start, "scale to 1.65")
        )
        val plan = response.toExecutableAction()
        assertTrue("free prompt must carry an explicit scale step: ${plan.steps}", plan.steps.any {
            it is SpatialAction.SetAssemblyScale || it is SpatialAction.ScaleAssemblyBy
        })
        val after = SpatialSpecReducer.reduce(start, plan)
        val entry = after.intentLog.first()
        assertEquals("REFUSED", entry.decision)
        assertEquals("Refused · nothing was changed", after.copilotHeadline)
        assertTrue("refused free prompt must keep state", G4Fixtures.sameGeometry(start, after))
        assertTrue("refused free prompt statements empty", entry.dslStatements.isEmpty())
        assertEquals("refused free prompt stamps nothing", start.dslCommandLog, after.dslCommandLog)
        assertFalse("refused free prompt leaves table fit message", after.tableFitRefusalMessage.isNullOrBlank())
    }

    @Test
    fun freePromptWithSeatStepUsesSeatingRule() {
        val table = G3Fixtures.table(1.564f, 0.927f, contour = true)
        val floating = G3Fixtures.seated(table).copy(
            surfacePlacementMode = SurfacePlacementMode.FLOATING_STAGE,
            surfaceViewerPoseAvailable = true
        )
        val response = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(floating, "snap to surface")
        )
        val plan = response.toExecutableAction()
        assertTrue("free prompt must carry a seat step: ${plan.steps}", plan.steps.any {
            it is SpatialAction.SnapToSurface || it is SpatialAction.FloatInStage ||
                it is SpatialAction.SelectSurfaceCandidate
        })
        val after = SpatialSpecReducer.reduce(floating, plan)
        assertEquals("APPLIED", after.intentLog.first().decision)
        assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, after.surfacePlacementMode)
        assertTrue("seated free prompt must be visible and fit: ${G4Fixtures.describe(after)}",
            TableFitPlanner.fitsAt(after) || after.tableFitRefusalMessage == "SURFACE FIT REFUSED · the displayed view overflows the detected TABLE.")
    }

    @Test
    fun resetWhileSeatedKeepsLockedPitchAndValidatesSeatedPlacement() {
        var seated: SpatialSpecState? = null
        for (depthMm in 360..520 step 5) {
            val t = G3Fixtures.table(0.65f, depthMm / 1000f, cx = 0f, cz = -0.4f, contour = false)
            val s = SpatialSpecReducer.reduce(
                G3Fixtures.seated(t).copy(surfaceViewerPoseAvailable = false),
                SpatialAction.SnapToSurface(t)
            )
            if (TableFitPlanner.fitsAt(s)) {
                seated = s
                break
            }
        }
        val start = seated!!
        val reset = SpatialSpecReducer.reduce(start, SpatialAction.ResetWorkspace)
        assertEquals("D4 seated reset must lock pitch to 0 deg", 0f, reset.turntablePitchDeg, 0.001f)
        assertTrue("D4 reset must fit here: ${G4Fixtures.describe(reset)}", TableFitPlanner.fitsAt(reset))
        assertNull(reset.tableFitRefusalMessage)
    }

    @Test
    fun scaleDownReducingAnExistingOverflowIsAccepted() {
        val narrow = G3Fixtures.table(0.65f, 0.31f, cx = 0f, cz = 0f, contour = false)
        var s = SpatialSpecReducer.reduce(
            G3Fixtures.seated(narrow).copy(surfaceViewerPoseAvailable = false, turntableYawDeg = 0f),
            SpatialAction.SnapToSurface(narrow)
        )
        val initialOverflow = G4Fixtures.overflow(s)
        assertTrue("seat must already overflow", initialOverflow > tolerance)
        repeat(2) { s = SpatialSpecReducer.reduce(s, SpatialAction.ScaleAssemblyBy(0.88f)) }
        assertEquals(0.7744f, s.assemblyScale, 0.001f)
        assertTrue("scale down reducing overflow must be accepted and fit", TableFitPlanner.fitsAt(s))
    }

    @Test
    fun propertyPPlacementRuleAcrossStatesAndAllActions() {
        val failures = ArrayList<String>()
        val environmentWaiting = ArrayList<String>()
        G4Fixtures.propertyStates().forEach { (stateLabel, start) ->
            val beforeOverflow = G4Fixtures.overflow(start)
            G4Fixtures.representativeActions(start).forEach { spec ->
                val action = spec.action
                val after = SpatialSpecReducer.reduce(start, action)
                val afterOverflow = G4Fixtures.overflow(after)
                val native = after.surfacePlacementMode == SurfacePlacementMode.DEVICE_SPATIAL_SURFACE &&
                    after.detectedSurface.isDetected
                if (native && afterOverflow > tolerance && after.tableFitRefusalMessage == null) {
                    val msg = "$stateLabel ${action.toDslString()} overflow=$afterOverflow without refusal message"
                    if (spec.placement == G4PlacementClass.ENVIRONMENT) environmentWaiting += msg else failures += msg
                }
                val refused = after.tableFitRefusalMessage != null && G4Fixtures.sameGeometry(start, after)
                when (spec.placement) {
                    G4PlacementClass.GUARDED -> {
                        if (!refused) {
                            val grows = afterOverflow > beforeOverflow + tolerance
                            if (grows) failures += "$stateLabel ${action.toDslString()} guarded grew overflow $beforeOverflow -> $afterOverflow"
                            if (!TableFitPlanner.fitsAt(after) && beforeOverflow <= tolerance) {
                                failures += "$stateLabel ${action.toDslString()} guarded did not fit from fitting state: ${G4Fixtures.describe(after)}"
                            }
                        } else if (after.tableFitRefusalMessage.isNullOrBlank()) {
                            failures += "$stateLabel ${action.toDslString()} refused without message"
                        }
                    }
                    G4PlacementClass.SEATING -> {
                        if (native && afterOverflow > tolerance) {
                            val expected = "SURFACE FIT REFUSED · the displayed view overflows the detected TABLE."
                            if (after.tableFitRefusalMessage != expected) {
                                failures += "$stateLabel ${action.toDslString()} seating overflow message=${after.tableFitRefusalMessage} expected=$expected"
                            }
                        }
                    }
                    G4PlacementClass.ENVIRONMENT -> Unit
                    G4PlacementClass.OTHER -> Unit
                }
            }
        }
        if (environmentWaiting.isNotEmpty()) {
            println("ENV_WAITING_LIST: " + environmentWaiting.joinToString(" | "))
        }
        assertTrue(
            "property P violations (${failures.size}):\n" + failures.take(30).joinToString("\n"),
            failures.isEmpty()
        )
    }
}
