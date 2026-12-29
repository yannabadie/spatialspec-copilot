package com.yannabadie.spatialspeccopilot.model

/**
 * The layout on the table, named by what last moved it.
 *
 * @property moved false only for an untouched catalogue revision.
 * @property label "Rev A", "Rev A, moved by hand", "Rev A, moved by Gemini" or "Rev A, offline case ALPHA".
 * @property marginWord the word written before the margins of a moved layout.
 */
data class ActiveLayout(val moved: Boolean, val label: String, val marginWord: String)

/** Shared by the sign-off card and by the line under the revision buttons, so that both name the same layout. */
object ActiveLayoutPolicy {
    fun describe(state: SpatialSpecState): ActiveLayout {
        val revision = state.designVariant.plainName
        val byHand = state.manualAvionicsOffsetXMeters != 0f || state.manualAvionicsOffsetYMeters != 0f
        val applied = state.activeGeometryCase
            ?.takeUnless { isSameLayout(it, EffectiveGeometry.variantCase(state.designVariant)) }
        if (applied == null) {
            return if (byHand) {
                ActiveLayout(moved = true, label = "$revision, moved by hand", marginWord = "now")
            } else {
                ActiveLayout(moved = false, label = revision, marginWord = "")
            }
        }
        // Applying a plan clears the manual offset: a hand move on top of a plan always came after it.
        val byGemini = state.intentLog.any {
            it.decision == "APPLIED" && it.caseId == state.activeGeometryCaseId && it.ai != null
        }
        val source = if (byGemini) "moved by Gemini" else "offline case ${applied.caseId}"
        return ActiveLayout(
            moved = true,
            label = "$revision, $source" + if (byHand) " + hand" else "",
            marginWord = when {
                byHand -> "now"
                byGemini -> "approved"
                else -> "case ${applied.caseId}"
            }
        )
    }

    /** Text of a revision button: the gaps to fix in the untouched revision, or "moved" once the layout on the table left it. */
    fun revisionButton(state: SpatialSpecState, revision: DesignVariant): String = when {
        revision == state.designVariant && describe(state).moved -> "${revision.plainName}, moved"
        revision == DesignVariant.REV_A_BASELINE -> "Rev A · 2 to fix"
        else -> "Rev B · 0 to fix"
    }

    /** Each of the two gaps that are measured belongs to one part. Behind "5/5 PASS", then "5 of 5 parts clear", people looked for five measures. */
    fun gapsRight(passingParts: Int, totalParts: Int): String = "${2 - (totalParts - passingParts)} of 2 gaps right"

    /** What was checked, written under [gapsRight]. */
    const val CHECKED_GAPS = "${GapNames.CABLE} · ${GapNames.LIDAR}"

    /** The layout on the table and its parts, under the two revision buttons. A moved layout says "moved" there and on its button. */
    fun revisionLine(state: SpatialSpecState): String {
        val layout = state.designVariant.plainName + if (describe(state).moved) ", moved" else ""
        return "$layout · ${gapsRight(state.auditSummary.passingParts, state.auditSummary.totalParts)}"
    }

    private fun isSameLayout(applied: GeometryCaseSpec, revision: GeometryCaseSpec): Boolean =
        applied.parts.toSet() == revision.parts.toSet() &&
            applied.rules.associate { it.id to it.requiredMm }
                .let { required -> revision.rules.all { required[it.id] == it.requiredMm } }
}
