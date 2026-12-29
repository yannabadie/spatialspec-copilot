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

    /**
     * Single box for one part of a case: case centre and case dimensions plus the requested
     * explosion vector. Used by the planner, rendering and the final table-fit check so a custom
     * case cannot be evaluated on nominal boxes in one path and case boxes in another.
     */
    fun boxFor(
        caseSpec: GeometryCaseSpec,
        partId: PartId,
        explodeFactor: Float = 0f,
        designVariant: DesignVariant = DesignVariant.REV_A_BASELINE
    ): PartBoxSpec {
        val fallback = SpatialSpecCatalog.requirePart(partId, designVariant)
        val part = caseSpec.parts.firstOrNull { it.partId == partId }
            ?: PartBoxSpec(partId, fallback.basePosition, fallback.dimensionsMeters)
        val spec = SpatialSpecCatalog.requirePart(partId, designVariant)
        return part.copy(
            centerMeters = part.centerMeters + spec.explosionVector * explodeFactor.coerceIn(0f, 1f)
        )
    }

    fun boxFor(
        state: SpatialSpecState,
        partId: PartId,
        explodeFactor: Float = state.explodeFactor
    ): PartBoxSpec = boxFor(
        caseSpec = caseForState(state),
        partId = partId,
        explodeFactor = explodeFactor,
        designVariant = state.designVariant
    )
}
