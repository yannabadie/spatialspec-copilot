package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The panels of the screen without the engineer's tools, and their sizes in dp. The height of the card follows what is written on it. */
enum class MainPanel(val widthDp: Float, val heightDp: Float) {
    SIGN(SceneSignLayout.WIDTH_DP, SceneSignLayout.PANEL_HEIGHT_DP),
    CARD(356f, 240f),
    CABLE_LABEL(180f, 86f),
    LIDAR_LABEL(170f, 86f),
    PULL(72f, 38f),
    EDGE_LABEL(200f, 68f),
    SLIDE(360f, 38f)
}

/** The places that the card can take: on the table beside the module, or hanging beside it when the table is small or far. */
enum class CardSpot { TABLE_RIGHT, TABLE_FAR_RIGHT, TABLE_LEFT, TABLE_FAR_LEFT, BESIDE_RIGHT, BESIDE_LEFT }

/** What stands around the module and must stay in view. Points are in the room. */
data class MainScene(
    val frame: ModuleFrame,
    /** The table under the module. None in the air. */
    val table: DetectedHorizontalSurface?,
    /** The black box as it is drawn, or as an open answer would put it. */
    val box: PartBoxSpec,
    val parts: List<PartBoxSpec>,
    val cardHeightDp: Float = MainPanel.CARD.heightDp,
    val signed: Boolean = true,
    val labels: Boolean = true,
    val invites: Boolean = false,
    val edge: EdgeMark? = null
)

/** The convex outline of something as the eye sees it, in tangents of the angles from the middle of the view. */
class Seen(points: List<Pair<Float, Float>>) {
    val outline: List<Pair<Float, Float>> = hull(points.sortedWith(compareBy({ it.first }, { it.second })))

    /** Whether the two outlines touch, or stand closer than [margin]: no straight line passes between them. */
    fun touches(other: Seen, margin: Float = 0f): Boolean = (sides(outline) + sides(other.outline)).none { (x, y) ->
        val mine = outline.map { it.first * x + it.second * y }
        val its = other.outline.map { it.first * x + it.second * y }
        mine.max() + margin < its.min() || its.max() + margin < mine.min()
    }

    private fun sides(shape: List<Pair<Float, Float>>) = shape.indices.mapNotNull { i ->
        val (ax, ay) = shape[i]
        val (bx, by) = shape[(i + 1) % shape.size]
        val length = hypot(bx - ax, by - ay)
        if (length < 1e-6f) null else -(by - ay) / length to (bx - ax) / length
    }

    private fun hull(sorted: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        fun half(points: List<Pair<Float, Float>>) = points.fold(emptyList<Pair<Float, Float>>()) { kept, p ->
            var line = kept
            while (line.size >= 2 && line[line.size - 2].let { a -> line.last().let { b -> (b.first - a.first) * (p.second - a.second) - (b.second - a.second) * (p.first - a.first) } } <= 0f) line = line.dropLast(1)
            line + p
        }
        return half(sorted).dropLast(1) + half(sorted.reversed()).dropLast(1)
    }
}

/** Where the arrow of « Slide the whole module this way » lies on the table: from the ring at the foot of the module to its tip. */
data class SlideArrow(val from: Vec3, val tip: Vec3)

/**
 * The places of the sign, the card and the labels, for the eye that looks at them. All the panels take one heading, from the eye to the table, as
 * papers on a desk do: seen together, they are level. Each one is tilted to the eye and grows with its distance.
 */
object MainScreenLayout {
    private const val METERS_PER_DP = 0.0008f
    private const val SIGN_PER_METER = 1.02f
    private const val CARD_PER_METER = 1.2f
    private const val LABEL_PER_METER = 1.45f
    private const val PILL_PER_METER = 1.25f

    /** The ring at the foot of the module, and the arrow that starts from it. */
    const val RING_RADIUS = 0.168f
    const val ARROW_LENGTH = 0.235f

    /** The card on the table, from the middle of the table: this far to the side, and its lower edge this near to the person. */
    private const val CARD_ASIDE = 0.36f
    private const val CARD_FAR_ASIDE = 0.48f
    private const val CARD_NEAR = 0.02f
    private const val CARD_ABOVE = 0.02f
    private const val ABOVE_TABLE = 0.01f
    private const val STEP = 0.02f
    private const val STEPS = 14
    private const val SMALLEST_HALF_TABLE = 0.30f
    private const val FARTHEST_READER = 1.30f

    /** Beside the module, with no sign over it: how far under the middle of the module a tall card has its foot. About where the short ones end. */
    private const val LOWEST_FOOT = 0.145f

    /** In the air, before the head is known or while it wanders: the panels face someone who stands where the app opened. */
    private val STANDING_EYE = Vec3(0f, 1.5f, 0f)

    /** What the eye sees around a point: from the middle to the right and up, then the depth. Level with [desk], the level view of the table. */
    private class View(val eye: Vec3, at: Vec3, desk: View? = null) {
        private val way = (at - eye).let { if (length(it) < 0.05f) Vec3(0f, 0f, -1f) else it * (1f / length(it)) }
        val distance = max(length(at - eye), 0.25f)

        /** From the table to the person, level. Right over the table, there is no such way: the front of the stage is taken. */
        val toPerson: Vec3 = desk?.toPerson ?: hypot(way.x, way.z).let { if (it < 0.02f) Vec3(0f, 0f, 1f) else Vec3(-way.x / it, 0f, -way.z / it) }
        private val level = Vec3(toPerson.z, 0f, -toPerson.x)
        val right = (level - way * dot(level, way)).let { it * (1f / length(it)) }
        val up = cross(right, way)

        fun seen(p: Vec3): Triple<Float, Float, Float> = (p - eye).let { d -> max(dot(d, way), 0.05f).let { z -> Triple(dot(d, right) / z, dot(d, up) / z, z) } }
        fun at(x: Float, y: Float, depth: Float): Vec3 = eye + (way + right * x + up * y) * depth
    }

    /** The arrow of a refused place. It starts at the ring, on the side where the module has to go. */
    fun arrow(scene: MainScene): SlideArrow? {
        val way = scene.edge?.way ?: return null
        val table = scene.table ?: return null
        val foot = Vec3(scene.frame.pivot.x, table.elevationYMeters, scene.frame.pivot.z)
        val direction = Vec3(way.x, 0f, way.z)
        val from = foot + direction * (RING_RADIUS * scene.frame.scale + 0.006f)
        return SlideArrow(from, from + direction * ARROW_LENGTH)
    }

    /** The places of everything that is shown, with the card at [spot]. */
    fun places(scene: MainScene, head: HeadPose?, spot: CardSpot): Map<MainPanel, PanelPlace> {
        val pivot = scene.frame.pivot
        val eye = head?.position ?: STANDING_EYE + (pivot - FLOATING_PIVOT)
        val middle = middle(scene)
        val desk = View(eye, middle)
        val view = View(eye, pivot, desk)
        val places = linkedMapOf<MainPanel, PanelPlace>()
        val around = (module(scene, view) + listOfNotNull(arrowSeen(scene, view))).toMutableList()
        fun put(panel: MainPanel, asked: Vec3, perMeter: Float) {
            // Seen at the same place, but nearer to the eye when it would dip into the table.
            val half = panel.heightDp * METERS_PER_DP * perMeter * length(asked - eye) * 0.5f
            val floor = scene.table?.let { it.elevationYMeters + ABOVE_TABLE + half * 0.8f }
            val position = if (floor == null || panel == MainPanel.CARD || asked.y >= floor || eye.y <= floor) asked else eye + (asked - eye) * ((eye.y - floor) / (eye.y - asked.y))
            places[panel] = PanelPlace(position, facing(desk, position), perMeter * max(length(position - eye), 0.45f))
        }
        /** At this place, or as far up or down from there as it takes to touch nothing. */
        fun putClear(panel: MainPanel, x: Float, y: Float, depth: Float, perMeter: Float, up: Boolean) {
            for (step in 0..STEPS) {
                put(panel, view.at(x, y + (if (up) STEP else -STEP) * step, depth), perMeter)
                val seen = seen(view, panel, places.getValue(panel), panel.heightDp)
                if (step == STEPS || around.none { it.touches(seen, GAP) }) return Unit.also { around += seen }
            }
        }
        if (scene.invites) {
            put(MainPanel.PULL, scene.frame.toRoom(scene.box.centerMeters + Vec3(-scene.box.sizeMeters.x * 0.5f - 0.105f, -0.01f, 0.065f)), PILL_PER_METER)
            around += seen(view, MainPanel.PULL, places.getValue(MainPanel.PULL), MainPanel.PULL.heightDp)
        }
        // The labels stand on the side of the box that is away from the column.
        val (boxX, boxY, boxZ) = view.seen(scene.frame.toRoom(scene.box.centerMeters))
        val side = if (boxX <= 0f) -1f else 1f
        if (scene.labels) {
            putClear(MainPanel.LIDAR_LABEL, boxX + side * 0.165f, boxY + 0.17f, boxZ - 0.13f, LABEL_PER_METER, up = true)
            putClear(MainPanel.CABLE_LABEL, boxX + side * 0.13f, boxY - 0.19f, boxZ - 0.14f, LABEL_PER_METER, up = false)
        }
        scene.edge?.let { edge ->
            val (x, y, z) = view.seen(edge.tip)
            putClear(MainPanel.EDGE_LABEL, x + side * 0.04f, y + 0.085f, z - 0.06f, LABEL_PER_METER, up = true)
        }
        arrow(scene)?.let { arrow ->
            // Under the tip. When the arrow goes away from the person, behind the module, the words come down in front of the foot.
            val (tipX, tipY, tipZ) = view.seen(arrow.tip)
            putClear(MainPanel.SLIDE, tipX, tipY - 0.05f, tipZ, PILL_PER_METER, up = false)
        }
        if (scene.signed) putClear(MainPanel.SIGN, 0f, 0.315f, view.distance - 0.22f, SIGN_PER_METER, up = true)
        val sign = if (scene.signed) around.removeAt(around.lastIndex) else null
        put(MainPanel.CARD, card(scene, view, desk, middle, spot, around, sign), CARD_PER_METER)
        return places
    }

    private fun middle(scene: MainScene): Vec3 = scene.table?.let { Vec3(it.centerXMeters, it.elevationYMeters, it.centerZMeters) } ?: scene.frame.pivot

    private fun viewOfTheModule(scene: MainScene, head: HeadPose) = View(head.position, scene.frame.pivot, View(head.position, middle(scene)))

    private fun card(scene: MainScene, view: View, desk: View, middle: Vec3, spot: CardSpot, others: List<Seen>, sign: Seen?): Vec3 {
        val (aside, onTable) = when (spot) {
            CardSpot.TABLE_RIGHT -> CARD_ASIDE to true
            CardSpot.TABLE_FAR_RIGHT -> CARD_FAR_ASIDE to true
            CardSpot.TABLE_LEFT -> -CARD_ASIDE to true
            CardSpot.TABLE_FAR_LEFT -> -CARD_FAR_ASIDE to true
            CardSpot.BESIDE_RIGHT -> 0.42f to false
            CardSpot.BESIDE_LEFT -> -0.42f to false
        }
        if (!onTable) {
            // Off everything that stands around the module on that side, and under the sign. Without one a tall card rises: its buttons stay over the table.
            val half = Pair(MainPanel.CARD.widthDp, scene.cardHeightDp).let { (width, height) -> width * METERS_PER_DP * CARD_PER_METER * 0.5f to height * METERS_PER_DP * CARD_PER_METER * 0.5f }
            val there = others.flatMap { it.outline }.map { it.first }
            val x = if (aside > 0f) max(aside, there.max() + half.first + 0.02f) else min(aside, there.min() - half.first - 0.02f)
            val y = if (sign == null) max(0.06f, half.second - LOWEST_FOOT) else min(0.06f, sign.outline.minOf { it.second } - half.second - 0.04f)
            return view.at(x, y, view.distance - 0.10f)
        }
        val near = desk.toPerson
        val foot = middle + desk.right * aside + near * CARD_NEAR
        // It leans back until it faces the eye, and its lower edge stays just above the table. Where its middle is depends on how much it leans.
        var center = foot
        repeat(4) {
            val back = desk.eye - center
            val half = scene.cardHeightDp * METERS_PER_DP * CARD_PER_METER * length(back) * 0.5f
            val rise = atan2(back.y, max(dot(back, near), 0.05f))
            center = foot + Vec3(0f, CARD_ABOVE + half * cos(rise), 0f) + near * (-half * sin(rise))
        }
        return center
    }

    /**
     * The place of the card: the one it has as long as nothing is hidden there, or the first that hides nothing. A table that is small, or far
     * from the person, does not carry it.
     */
    fun spot(scene: MainScene, head: HeadPose?, before: CardSpot?): CardSpot {
        val eye = head?.position ?: return CardSpot.BESIDE_RIGHT
        val table = scene.table ?: return CardSpot.BESIDE_RIGHT
        val near = length(Vec3(table.centerXMeters, table.elevationYMeters, table.centerZMeters) - eye) <= FARTHEST_READER
        val large = minOf(table.widthMeters, table.depthMeters) * 0.5f >= SMALLEST_HALF_TABLE
        val spots = CardSpot.entries.filter { (near && large) || it == CardSpot.BESIDE_RIGHT || it == CardSpot.BESIDE_LEFT }
        val free = spots.filter { hides(scene, head, it) == 0 }
        return before?.takeIf { it in free } ?: free.firstOrNull() ?: spots.minBy { hides(scene, head, it) }
    }

    /** How many of the other things the card would touch at this place, as the eye sees them. */
    fun hides(scene: MainScene, head: HeadPose, spot: CardSpot): Int {
        val panels = seen(scene, head, spot)
        val card = panels.getValue(MainPanel.CARD)
        return ((panels - MainPanel.CARD).values + module(scene, head) + listOfNotNull(arrowSeen(scene, head))).count { card.touches(it, GAP) }
    }

    private const val GAP = 0.008f

    /** The panels as the eye sees them. */
    fun seen(scene: MainScene, head: HeadPose, spot: CardSpot): Map<MainPanel, Seen> {
        val view = viewOfTheModule(scene, head)
        return places(scene, head, spot).mapValues { (panel, place) -> seen(view, panel, place, if (panel == MainPanel.CARD) scene.cardHeightDp else panel.heightDp) }
    }

    /** The parts of the module as the eye sees them, with the box of an open answer. */
    fun module(scene: MainScene, head: HeadPose): List<Seen> = module(scene, viewOfTheModule(scene, head))

    /** The arrow on the table, with the width of its head. */
    fun arrowSeen(scene: MainScene, head: HeadPose): Seen? = arrowSeen(scene, viewOfTheModule(scene, head))

    private fun seen(view: View, panel: MainPanel, place: PanelPlace, heightDp: Float): Seen {
        val turned = ModuleFrame(place.position, place.euler.second, place.euler.first, place.scale * METERS_PER_DP)
        return seen(view, listOf(-0.5f, 0.5f).flatMap { x -> listOf(-0.5f, 0.5f).map { y -> turned.toRoom(Vec3(x * panel.widthDp, y * heightDp, 0f)) } })
    }

    private fun module(scene: MainScene, view: View): List<Seen> = (scene.parts + scene.box).map { part ->
        seen(view, listOf(-0.5f, 0.5f).flatMap { x -> listOf(-0.5f, 0.5f).flatMap { y -> listOf(-0.5f, 0.5f).map { z ->
            scene.frame.toRoom(part.centerMeters + Vec3(part.sizeMeters.x * x, part.sizeMeters.y * y, part.sizeMeters.z * z))
        } } })
    }

    private fun arrowSeen(scene: MainScene, view: View): Seen? = arrow(scene)?.let { (from, tip) ->
        val across = cross(tip - from, Vec3(0f, 1f, 0f)).let { it * (0.07f / length(it)) }
        seen(view, listOf(from + across, from - across, tip + across, tip - across))
    }

    private fun seen(view: View, points: List<Vec3>): Seen = Seen(points.map { p -> view.seen(p).let { it.first to it.second } })

    /** Pitch and yaw of a panel: the heading of the desk, and the tilt that turns it to the eye. */
    private fun facing(desk: View, position: Vec3): Triple<Float, Float, Float> {
        val back = desk.eye - position
        val pitch = -Math.toDegrees(atan2(back.y.toDouble(), max(dot(back, desk.toPerson), 0.05f).toDouble())).toFloat()
        return Triple(pitch, Math.toDegrees(atan2(desk.toPerson.x.toDouble(), desk.toPerson.z.toDouble())).toFloat(), 0f)
    }

    private val FLOATING_PIVOT = Vec3(SceneSurfaceCatalog.FLOATING_PIVOT_X, SceneSurfaceCatalog.FLOATING_PIVOT_Y, SceneSurfaceCatalog.FLOATING_PIVOT_Z)

    private fun dot(a: Vec3, b: Vec3): Float = a.x * b.x + a.y * b.y + a.z * b.z
    private fun cross(a: Vec3, b: Vec3): Vec3 = Vec3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
    private fun length(v: Vec3): Float = sqrt(dot(v, v))
}
