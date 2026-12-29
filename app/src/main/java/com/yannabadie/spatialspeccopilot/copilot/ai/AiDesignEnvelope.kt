package com.yannabadie.spatialspeccopilot.copilot.ai

import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis

object AiDesignEnvelope {
    fun range(level: DesignLevel, part: PartId, axis: SectionAxis): ClosedFloatingPointRange<Double> = when (part) {
        PartId.AVIONICS_BAY -> when (level) {
            DesignLevel.BRACKET_ONLY -> if (axis == SectionAxis.X_LATERAL) -12.0..0.0 else 0.0..0.0
            DesignLevel.ALLOW_REDESIGN -> when (axis) {
                SectionAxis.X_LATERAL -> -90.0..90.0
                SectionAxis.Y_AXIAL -> -70.0..100.0
                SectionAxis.Z_FORE_AFT -> 0.0..0.0
            }
        }
        PartId.LIDAR_DOME -> if (axis == SectionAxis.Y_AXIAL) 0.0..8.0 else 0.0..0.0
        PartId.BASE_RING, PartId.CORE_MANIFOLD, PartId.THERMAL_RADIATOR -> 0.0..0.0
    }

    fun contains(level: DesignLevel, move: AiMove): Boolean = SectionAxis.entries.all { axis ->
        val allowed = range(level, move.partId, axis)
        move.on(axis) >= allowed.start - 1e-6 && move.on(axis) <= allowed.endInclusive + 1e-6
    }
}
