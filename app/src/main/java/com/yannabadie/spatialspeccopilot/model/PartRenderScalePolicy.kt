package com.yannabadie.spatialspeccopilot.model

/**
 * Local scale applied to one part entity. The assembly scale lives on the assembly pivot; the
 * part local scale must stay at the planned size (the section slice fraction is the only
 * allowed local axis reduction).
 */
object PartRenderScalePolicy {
    fun localScale(state: SpatialSpecState, partId: PartId): Vec3 {
        val slice = state.sectionSliceFor(partId)
        val nominal = SpatialSpecCatalog.requirePart(partId, state.designVariant).dimensionsMeters
        val caseSize = EffectiveGeometry.boxFor(state, partId).sizeMeters
        fun ratio(caseAxis: Float, nominalAxis: Float): Float =
            if (nominalAxis > 0f && caseAxis > 0f) caseAxis / nominalAxis else 1f
        val base = Vec3(
            ratio(caseSize.x, nominal.x),
            ratio(caseSize.y, nominal.y),
            ratio(caseSize.z, nominal.z)
        )
        return when (state.sectionAxis) {
            SectionAxis.X_LATERAL -> Vec3(base.x * slice.scaleFraction, base.y, base.z)
            SectionAxis.Y_AXIAL -> Vec3(base.x, base.y * slice.scaleFraction, base.z)
            SectionAxis.Z_FORE_AFT -> Vec3(base.x, base.y, base.z * slice.scaleFraction)
        }
    }
}
