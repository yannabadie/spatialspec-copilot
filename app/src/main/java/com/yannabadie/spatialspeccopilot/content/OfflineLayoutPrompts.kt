package com.yannabadie.spatialspeccopilot.content

import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.GeometryBaseCatalog
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import java.util.Locale

/** Requests that the buttons of the offline drawer send. */
internal object OfflineLayoutPrompts {
    /** Measures the plan that is on the table, as it is. */
    const val THIS_LAYOUT = "diagnose case LAYOUT"

    /**
     * The same plan with one value changed. It starts from the plan that is proposed, unless it was refused, otherwise from the one on the
     * table. The offline program adds the move made by hand to what it is asked: it is left out here.
     */
    fun step(state: SpatialSpecState, opticsMm: Int = 0, rule1Mm: Int = 0, rule2Mm: Int = 0): String {
        val from = state.applicableProposal?.caseSpec ?: EffectiveGeometry.caseForState(state)
        val bay = from.part(PartId.AVIONICS_BAY).centerMeters
        val optics = from.part(PartId.LIDAR_DOME).centerMeters
        fun required(rule: String) = from.rules.first { it.id == rule }.requiredMm
        return String.format(
            Locale.US,
            "diagnose case CUSTOM avn_dx_mm=%.1f avn_dy_mm=%.1f opt_x_mm=%.1f opt_y_mm=%.1f required_r1_mm=%.1f required_r2_mm=%.1f",
            (bay.x - state.manualAvionicsOffsetXMeters) * 1000f,
            (bay.y - state.manualAvionicsOffsetYMeters) * 1000f,
            optics.x * 1000f,
            optics.y * 1000f + opticsMm,
            required(GeometryBaseCatalog.RULE_AVN_CORE_ID) + rule1Mm,
            required(GeometryBaseCatalog.RULE_OPT_AVN_ID) + rule2Mm
        )
    }
}
