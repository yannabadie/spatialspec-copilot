package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.GeometryDiagnosisEngine
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.PartConstraint
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClearanceToleranceTest {

    @Test
    fun bayLoweredBy20mmSolverAndPanelAgreeOnPass() {
        val state = SpatialSpecState(manualAvionicsOffsetYMeters = -0.02f)
        val caseSpec = EffectiveGeometry.caseForState(state)
        val r2 = GeometryBaseCatalog.baseRules.first { it.id == GeometryBaseCatalog.RULE_OPT_AVN_ID }
        val finding = GeometryDiagnosisEngine.measureRule(caseSpec, r2)
        // Float rounding leaves the measured gap a hair below 25 mm; both paths must use the
        // same 0.0001 mm tolerance and report PASS.
        assertTrue("expected the rounding edge case", finding.measuredGapMm < 25.0f)
        assertTrue("expected margin inside tolerance", finding.marginMm >= -0.0001f)
        assertEquals(ConstraintStatus.PASS, finding.status)

        val panelConstraint = state.partSpecFor(PartId.LIDAR_DOME).constraints
            .first { it.id == "CLR-OPT-01" }
        assertEquals(finding.measuredGapMm, panelConstraint.measuredMm, 0.0f)
        assertEquals(finding.requiredMm, panelConstraint.requiredMm, 0.0f)
        assertEquals(finding.status, panelConstraint.status)
        assertEquals(ConstraintStatus.PASS, state.liveClearances.optAvn.status)
    }

    @Test
    fun panelConstraintUsesTheSameToleranceAsTheSolver() {
        val atBoundary = PartConstraint(
            id = "T",
            label = "T",
            requiredMm = 25f,
            measuredMm = 24.99992f,
            note = ""
        )
        assertEquals(ConstraintStatus.PASS, atBoundary.status)
        val outside = atBoundary.copy(measuredMm = 24.999f)
        assertEquals(ConstraintStatus.WARNING, outside.status)
        val caseSpec = GeometryBaseCatalog.baseParts.let { parts ->
            com.yannabadie.spatialspeccopilot.model.GeometryCaseSpec(
                caseId = "TOL",
                title = "Tolerance",
                description = "",
                parts = parts,
                rules = GeometryBaseCatalog.baseRules
            )
        }
        val finding = GeometryDiagnosisEngine.measureRule(
            caseSpec,
            GeometryBaseCatalog.baseRules.first { it.id == GeometryBaseCatalog.RULE_OPT_AVN_ID }
        )
        assertEquals(finding.status, ConstraintStatus.WARNING)
    }
}
