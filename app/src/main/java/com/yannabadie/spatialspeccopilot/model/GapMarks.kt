package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.copilot.GeometryDiagnosisEngine
import java.util.Locale
import kotlin.math.max

/** What a mark is made of. The stage gives each one its colour. */
enum class MarkTone { WRONG_GLASS, WRONG_EDGE, WRONG, RIGHT, NEEDED }

/** A straight block along the axes of the module, in metres. */
data class MarkBlock(val center: Vec3, val size: Vec3, val tone: MarkTone)

/** The head of an arrow. It ends at [tip] and points along [way], an axis of the module. */
data class MarkArrow(val tip: Vec3, val way: Vec3, val length: Float, val tone: MarkTone)

/** The label of a gap: its number, the two parts it is measured between, what it needs. Its thread ends at [point], on the module. */
data class GapLabel(val number: String, val lines: List<String>, val right: Boolean, val point: Vec3)

data class GapMark(val ruleId: String, val right: Boolean, val blocks: List<MarkBlock>, val arrows: List<MarkArrow>, val label: GapLabel)

/**
 * The two gaps, drawn on the module and in its own axes: the dimension between the two parts, red or green, and while it is too small, in red,
 * the slice of the box that stands in the room that the gap needs. Beside the cable gap, in white, the 30 mm that the cable needs.
 */
object GapMarks {
    /** The slices stand out of the box by this much, or the two surfaces would fight for the same pixels. */
    private const val SKIN = 0.0015f
    private const val EDGE = 0.0016f
    private const val BAR = 0.008f
    private const val THIN = 0.0028f
    private const val ARROW_SHAFT = 0.044f
    private const val ARROW_HEAD = 0.016f

    /** The cable gap, then the LiDAR gap. None when the module is open, cut, reduced to a few parts, or refused at this place. */
    fun of(state: SpatialSpecState): List<GapMark> {
        if (!state.isWhole || state.refusedHere) return emptyList()
        val answer = state.pendingProposal?.takeIf { it.ai != null }
        if (answer != null) return answer.caseSpec?.let { case -> marks(case, state.designVariant, answer.ai) }.orEmpty()
        return marks(EffectiveGeometry.caseForState(state), state.designVariant, null)
    }

    private fun marks(case: GeometryCaseSpec, variant: DesignVariant, answer: AiProvenance?): List<GapMark> {
        fun box(id: PartId) = EffectiveGeometry.boxFor(case, id, 0f, variant)
        val rules = GeometryBaseCatalog.baseRules.associateWith { base -> case.rules.firstOrNull { it.id == base.id } ?: base }
        fun gap(id: String): Gap {
            val rule = rules.entries.first { it.key.id == id }.value
            val asked = answer?.rules.orEmpty()
                .filter { setOf(it.partA, it.partB) == setOf(rule.partA, rule.partB) && it.axis == rule.axis }
                .maxOfOrNull { it.minGapMm.toFloat() }
            val needed = max(rule.requiredMm, asked ?: 0f)
            val finding = GeometryDiagnosisEngine.measureRule(case, rule.copy(requiredMm = needed))
            return Gap(id, finding.measuredGapMm, needed, finding.status == ConstraintStatus.PASS, askedMore = asked != null && asked > rule.requiredMm)
        }
        val cable = gap(GeometryBaseCatalog.RULE_AVN_CORE_ID)
        val lidar = gap(GeometryBaseCatalog.RULE_OPT_AVN_ID)
        val bay = box(PartId.AVIONICS_BAY)
        // With an open answer the box shown here is not there yet: only the dimensions are drawn.
        val slices = answer == null
        return listOf(cableMark(cable, lidar, bay, box(PartId.CORE_MANIFOLD), slices, answer != null), lidarMark(lidar, bay, box(PartId.LIDAR_DOME), slices, answer != null))
    }

    private data class Gap(val ruleId: String, val mm: Float, val neededMm: Float, val right: Boolean, val askedMore: Boolean) {
        val open: Boolean get() = mm > 0f

        fun label(parts: String, needs: String, short: Boolean, point: Vec3): GapLabel {
            val number = if (open) String.format(Locale.US, "%.1f mm", mm) else "No gap"
            val need = SceneVerdictPolicy.requirementText(neededMm)
            val lines = listOfNotNull(parts, if (!short) "$needs $need" else if (askedMore && !right) "$need wanted" else null)
            return GapLabel(if (right) "✓ $number" else number, lines, right, point)
        }
    }

    private fun cableMark(gap: Gap, lidar: Gap, bay: PartBoxSpec, core: PartBoxSpec, slices: Boolean, short: Boolean): GapMark {
        val low = bay.centerMeters - bay.sizeMeters * 0.5f
        val high = bay.centerMeters + bay.sizeMeters * 0.5f
        val column = core.centerMeters.x - core.sizeMeters.x * 0.5f
        val needEnd = column - gap.neededMm / 1000f
        val y = bay.centerMeters.y + 0.002f
        val z = high.z + BAR * 0.5f + 0.001f
        val under = y - 0.020f
        val blocks = mutableListOf<MarkBlock>()
        val arrows = mutableListOf<MarkArrow>()
        if (slices && !gap.right) {
            // The slice under the LiDAR takes the top of the box: the two do not cover each other.
            val top = if (lidar.right) high.y + SKIN else high.y - (lidar.neededMm - lidar.mm) / 1000f
            blocks += slice(Vec3(needEnd, low.y - SKIN, low.z - SKIN), Vec3(high.x + SKIN, top, high.z + SKIN))
        }
        if (gap.open) {
            for (x in listOf(high.x, column)) blocks += between(Vec3(x, under - 0.008f, z), Vec3(x, y + 0.034f, z), THIN, MarkTone.NEEDED)
            blocks += between(Vec3(high.x, y, z), Vec3(column, y, z), BAR, if (gap.right) MarkTone.RIGHT else MarkTone.WRONG)
            if (!short) {
                blocks += between(Vec3(needEnd, under, z), Vec3(column, under, z), BAR, MarkTone.NEEDED)
                blocks += between(Vec3(needEnd, under - 0.008f, z), Vec3(needEnd, under + 0.008f, z), THIN, MarkTone.NEEDED)
            }
            // Too narrow for arrows inside: they come from outside, as on a drawing.
            if (!gap.right) {
                for ((side, way) in listOf(high.x to 1f, column to -1f)) {
                    arrows += MarkArrow(Vec3(side, y, z), Vec3(way, 0f, 0f), ARROW_HEAD, MarkTone.WRONG)
                    blocks += between(Vec3(side - way * ARROW_SHAFT, y, z), Vec3(side - way * ARROW_HEAD, y, z), BAR * 0.65f, MarkTone.WRONG_EDGE)
                }
            }
        }
        val point = Vec3(if (gap.open) (high.x + column) * 0.5f else high.x, under, z)
        return GapMark(gap.ruleId, gap.right, blocks, arrows, gap.label("box to column", "the cable needs", short, point))
    }

    private fun lidarMark(gap: Gap, bay: PartBoxSpec, lidar: PartBoxSpec, slices: Boolean, short: Boolean): GapMark {
        val low = bay.centerMeters - bay.sizeMeters * 0.5f
        val high = bay.centerMeters + bay.sizeMeters * 0.5f
        val base = lidar.centerMeters.y - lidar.sizeMeters.y * 0.5f
        val x = bay.centerMeters.x
        val z = bay.centerMeters.z
        val blocks = mutableListOf<MarkBlock>()
        if (slices && !gap.right) {
            blocks += slice(Vec3(low.x - SKIN, base - gap.neededMm / 1000f, low.z - SKIN), Vec3(high.x + SKIN, high.y + SKIN, high.z + SKIN))
        }
        if (gap.open) {
            // The level of the LiDAR's foot goes out over the box, and the gap is measured there.
            blocks += between(Vec3(x - 0.012f, base, z), Vec3(lidar.centerMeters.x - lidar.sizeMeters.x * 0.46f, base, z), THIN, MarkTone.NEEDED)
            blocks += between(Vec3(x, high.y, z), Vec3(x, base, z), BAR, if (gap.right) MarkTone.RIGHT else MarkTone.WRONG)
        }
        val point = Vec3(x, if (gap.open) (high.y + base) * 0.5f else high.y, z)
        return GapMark(gap.ruleId, gap.right, blocks, emptyList(), gap.label("box to LiDAR", "needs", short, point))
    }

    /** A see-through slice of the box, and its twelve edges. */
    private fun slice(low: Vec3, high: Vec3): List<MarkBlock> {
        val size = high - low
        val center = (low + high) * 0.5f
        return listOf(MarkBlock(center, size, MarkTone.WRONG_GLASS)) +
            AiGhostPolicy.edges(size, EDGE).map { (place, bar) -> MarkBlock(center + place, bar, MarkTone.WRONG_EDGE) }
    }

    /** A bar of square section between two points that differ along one axis. */
    private fun between(a: Vec3, b: Vec3, width: Float, tone: MarkTone): MarkBlock {
        fun length(d: Float) = if (d == 0f) width else kotlin.math.abs(d)
        return MarkBlock((a + b) * 0.5f, Vec3(length(b.x - a.x), length(b.y - a.y), length(b.z - a.z)), tone)
    }
}
