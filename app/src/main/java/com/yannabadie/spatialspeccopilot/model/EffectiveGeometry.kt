package com.yannabadie.spatialspeccopilot.model

/**
 * Single source of truth for the geometry currently inspected: variant baseline or active
 * computed case, plus the manual avionics displacement. The computed diagnosis engine and the
 * live inspector/pins/header/export all evaluate this same [GeometryCaseSpec].
 */
object EffectiveGeometry {
    fun variantCase(variant: DesignVariant): GeometryCaseSpec {
        val parts = PartId.entries.map { id ->
            val spec = SpatialSpecCatalog.requirePart(id, variant)
            PartBoxSpec(
                partId = id,
                centerMeters = spec.basePosition,
                sizeMeters = spec.dimensionsMeters
            )
        }
        return GeometryCaseSpec(
            caseId = "BASELINE_${variant.shortCode}",
            title = "${variant.shortCode} baseline geometry",
            description = "${variant.description} Physical USDZ AABB boxes with 30/25 mm requirements.",
            parts = parts,
            rules = GeometryBaseCatalog.baseRules,
            mitigations = GeometryBaseCatalog.baseMitigations
        )
    }

    fun caseForState(state: SpatialSpecState): GeometryCaseSpec {
        val base = state.activeGeometryCase ?: variantCase(state.designVariant)
        if (state.manualAvionicsOffsetXMeters == 0f && state.manualAvionicsOffsetYMeters == 0f) {
            return base
        }
        val parts = base.parts.map { part ->
            if (part.partId == PartId.AVIONICS_BAY) {
                part.copy(
                    centerMeters = part.centerMeters + Vec3(
                        state.manualAvionicsOffsetXMeters,
                        state.manualAvionicsOffsetYMeters,
                        0f
                    )
                )
            } else {
                part
            }
        }
        return base.copy(parts = parts)
    }

    /** Box centres including the explosion vector; used for table-footprint fit checks. */
    fun explodedParts(caseSpec: GeometryCaseSpec, explodeFactor: Float): List<PartBoxSpec> {
        val clamped = explodeFactor.coerceIn(0f, 1f)
        return caseSpec.parts.map { part ->
            val spec = SpatialSpecCatalog.requirePart(part.partId, DesignVariant.REV_A_BASELINE)
            part.copy(centerMeters = part.centerMeters + spec.explosionVector * clamped)
        }
    }
}
