package com.yannabadie.spatialspeccopilot.content

import android.util.Log
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.yannabadie.spatialspeccopilot.model.EdgeMark
import com.yannabadie.spatialspeccopilot.model.EdgeMarks
import com.yannabadie.spatialspeccopilot.model.GapMark
import com.yannabadie.spatialspeccopilot.model.HeadPose
import com.yannabadie.spatialspeccopilot.model.MainScene
import com.yannabadie.spatialspeccopilot.model.MainScreenLayout
import com.yannabadie.spatialspeccopilot.model.MarkShapes
import com.yannabadie.spatialspeccopilot.model.MarkTone
import com.yannabadie.spatialspeccopilot.model.ModuleFrame
import com.yannabadie.spatialspeccopilot.model.PastPiece
import com.yannabadie.spatialspeccopilot.model.PartBoxSpec
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

private const val TAG = "SpatialSpecStage"

/** A line from a label to the point that it speaks of. */
internal data class Thread(val from: Vec3, val to: Vec3)

/**
 * The marks of the screen without the engineer's tools, drawn where the rules of the model put them: the two gaps on the module, the ring at its
 * foot, the invitation to pull the box and, when the table refuses a place, its usable line, the wall, the red piece and the arrow.
 *
 * Everything is a block, moved, stretched and turned, except a few shapes made once. Only the red piece changes its shape.
 */
internal class MainMarksRig(pivot: Entity, content: SpatialViewContent) {
    private val onModule = root("main_marks").also { pivot.addChild(it) }
    private val inRoom = root("main_edge_marks").also { content.addEntity(it) }
    private val threads = root("main_threads").also { content.addEntity(it) }

    private val block = MeshResource.createBox(Vector3(1f, 1f, 1f), 0.0005f)
    private val blocks: Map<MarkTone, List<ModelEntity>> = MarkTone.entries.associateWith { tone ->
        val material = if (tone == MarkTone.WRONG_GLASS) glass(RED, 0.55f) else solid(COLORS.getValue(tone))
        List(BLOCKS.getValue(tone)) { ModelEntity(block, material).also { onModule.addChild(it) } }
    }
    private val heads = listOf(Vec3(1f, 0f, 0f), Vec3(-1f, 0f, 0f)).associateWith { way ->
        shape(MarkShapes.arrowHead(way, 0.016f), solid(RED), "arrow_head")?.also { onModule.addChild(it) }
    }
    private val chevrons = List(3) { k -> shape(MarkShapes.chevron(), glass(WHITE, 0.98f - 0.26f * k), "pull_$k")?.also { onModule.addChild(it) } }
    private val ring = ModelEntity(MeshResource.createTorus(MainScreenLayout.RING_RADIUS + 0.0055f, MainScreenLayout.RING_RADIUS - 0.0055f), solid(WHITE)).also { onModule.addChild(it) }

    /** Where the foot touches the table: without it the module seems to float. */
    private val shadow = List(4) { k ->
        ModelEntity(MeshResource.createCylinder(0.0003f, 0.150f - 0.007f * k), glass(BLACK, 0.12f)).also {
            it.place(Vec3(0f, FOOT + 0.0004f * (k + 1), 0f))
            onModule.addChild(it)
        }
    }

    private val dashMaterial = glass(WHITE, 0.6f)
    private val dashes = List(DASHES) { ModelEntity(block, dashMaterial).under(inRoom) }
    private val wall = List(WALL) { WallRig(glass(RED, 0.3f), glass(LIGHT_RED, 1f), glass(RED, 1f)) }
    private val arrow = shape(MarkShapes.slideArrow(), solid(WHITE), "slide_arrow")?.under(inRoom)
    private val hand = root("slide_hand").also { inRoom.addChild(it) }.also { parent ->
        shape(MarkShapes.hand(grown = true), solid(INK), "hand_outline")?.let(parent::addChild)
        shape(MarkShapes.hand(), solid(WHITE), "hand")?.let(parent::addChild)
    }
    private val pieceMaterial = solid(RED)
    private var piece: ModelEntity? = null
    private var pieceMesh: MeshResource? = null
    private var drawnPieces: List<PastPiece> = emptyList()
    private var dashedTable: DetectedHorizontalSurface? = null
    private val lines = List(3) { ModelEntity(block, solid(WHITE)).also { threads.addChild(it) } }

    private inner class WallRig(val glass: UnlitMaterial, val light: UnlitMaterial, val foot: UnlitMaterial) {
        val sheet = ModelEntity(block, glass).under(inRoom)
        val top = ModelEntity(block, light).under(inRoom)
        val bottom = ModelEntity(block, foot).under(inRoom)
    }

    /** Nothing of all this stands among the engineer's tools. */
    fun hide() {
        onModule.enabled = false
        inRoom.enabled = false
        threads.enabled = false
    }

    fun show(gaps: List<GapMark>, scene: MainScene, invites: Boolean, onTable: Boolean) {
        onModule.enabled = true
        val all = gaps.flatMap { it.blocks }.groupBy { it.tone }
        for ((tone, pool) in blocks) {
            val wanted = all[tone].orEmpty()
            pool.forEachIndexed { index, entity ->
                val mark = wanted.getOrNull(index)
                entity.enabled = mark != null
                if (mark != null) entity.place(mark.center, mark.size)
            }
        }
        val arrows = gaps.flatMap { it.arrows }
        for ((way, head) in heads) {
            val arrow = arrows.firstOrNull { it.way == way }
            head?.enabled = arrow != null
            if (arrow != null) head?.place(arrow.tip)
        }
        val box: PartBoxSpec = scene.box
        chevrons.forEachIndexed { k, chevron ->
            chevron?.enabled = invites
            chevron?.place(box.centerMeters + Vec3(-box.sizeMeters.x * 0.5f - 0.0535f - 0.030f * k, -0.01f, 0f))
        }
        ring.enabled = scene.edge != null
        ring.place(Vec3(0f, FOOT + 0.004f, 0f))
        shadow.forEach { it.enabled = onTable }
        edge(scene)
    }

    private fun edge(scene: MainScene) {
        val mark = scene.edge
        val table = scene.table
        inRoom.enabled = mark != null && table != null
        if (mark == null || table == null) return
        val low = table.elevationYMeters + 0.005f
        if (dashedTable != table) {
            dashedTable = table
            val wanted = EdgeMarks.dashes(table)
            dashes.forEachIndexed { index, dash ->
                val (a, b) = wanted.getOrNull(index) ?: return@forEachIndexed run { dash.enabled = false }
                dash.enabled = true
                dash.lay(Vec3(a.x, low, a.z), Vec3(b.x, low, b.z), 0.005f, 0.001f)
            }
        }
        wall.forEachIndexed { index, rig ->
            val part = mark.wall.getOrNull(index)
            listOf(rig.sheet, rig.top, rig.bottom).forEach { it.enabled = part != null }
            if (part == null) return@forEachIndexed
            val high = mark.wallTop - low
            fun at(y: Float) = Vec3(part.from.x, y, part.from.z) to Vec3(part.to.x, y, part.to.z)
            at(low + high * 0.5f).let { (a, b) -> rig.sheet.lay(a, b, 0.001f, high) }
            at(mark.wallTop).let { (a, b) -> rig.top.lay(a, b, 0.003f, 0.003f) }
            at(low).let { (a, b) -> rig.bottom.lay(a, b, 0.006f, 0.002f) }
            rig.glass.setOpacity(0.30f * part.strength)
            rig.light.setOpacity(part.strength)
            rig.foot.setOpacity(part.strength)
        }
        redPiece(mark)
        val way = MainScreenLayout.arrow(scene)
        arrow?.enabled = way != null
        hand.enabled = way != null
        if (way == null) return
        val direction = way.tip - way.from
        arrow?.place(way.from + Vec3(0f, 0.007f, 0f), yawDegrees = yawAlong(direction))
    }

    /** The hand stands on the ring, turned to the eye. It moves with the panels, so also when only the head has moved. */
    fun face(scene: MainScene, head: HeadPose?) {
        val way = MainScreenLayout.arrow(scene) ?: return
        val eye = head?.position ?: return
        val at = way.from + Vec3(0f, 0.034f, 0f)
        val back = eye - at
        hand.components[TransformComponent::class.java]?.apply {
            setPosition(at.toVector3())
            val (pitch, yaw, roll) = ModuleFrame.eulerAlong(back)
            setEulerAngles(EulerAngles(pitch, yaw, roll))
        }
    }

    /** One line for each label that is shown. */
    fun tie(ties: List<Thread>) {
        threads.enabled = ties.isNotEmpty()
        lines.forEachIndexed { index, line ->
            val tie = ties.getOrNull(index)
            line.enabled = tie != null
            if (tie == null) return@forEachIndexed
            val way = tie.to - tie.from
            val length = sqrt(way.x * way.x + way.y * way.y + way.z * way.z)
            val (pitch, yaw, roll) = ModuleFrame.eulerAlong(way)
            line.components[TransformComponent::class.java]?.apply {
                setPosition(((tie.from + tie.to) * 0.5f).toVector3())
                setEulerAngles(EulerAngles(pitch, yaw, roll))
                setScaleVector(Vector3(THREAD, THREAD, length))
            }
        }
    }

    private fun redPiece(mark: EdgeMark) {
        if (mark.pieces == drawnPieces) return
        drawnPieces = mark.pieces
        val model = meshModel(mark.pieces.flatMap(MarkShapes::piece))
        if (model == null) {
            piece?.enabled = false
            return
        }
        runCatching {
            val mesh = pieceMesh
            if (mesh == null) {
                pieceMesh = MeshResource.createWithMeshModel(model, null, "past_the_edge").also { piece = ModelEntity(it, pieceMaterial).under(inRoom) }
            } else {
                mesh.replaceWithMeshModel(model, null)
                piece?.enabled = true
            }
        }.onFailure { Log.w(TAG, "MARKS the red piece could not be drawn: ${it.message}") }
    }

    /** A shape made once. The headset may refuse it: the mark is then missing, and the words beside it still say the same. */
    private fun shape(triangles: List<Vec3>, material: UnlitMaterial, name: String): ModelEntity? = runCatching {
        ModelEntity(MeshResource.createWithMeshModel(meshModel(triangles)!!, null, name), material).apply { setName(name) }
    }.onFailure { Log.w(TAG, "MARKS $name could not be made: ${it.message}") }.getOrNull()

    private fun meshModel(triangles: List<Vec3>): MeshModel? =
        if (triangles.size < 3) null else MeshModel(triangles.map { it.toVector3() }, triangles.indices.toList())

    private fun root(name: String) = Entity().apply {
        setName(name)
        enabled = false
    }

    private fun ModelEntity.under(parent: Entity): ModelEntity = also {
        // The panels are drawn over the lines on the table, as with the outline of the table.
        it.components.set(SortAsUIElementComponent(-1.0f))
        parent.addChild(it)
    }

    private fun ModelEntity.place(at: Vec3, size: Vec3? = null, yawDegrees: Float = 0f) {
        components[TransformComponent::class.java]?.apply {
            setPosition(at.toVector3())
            setEulerAngles(EulerAngles(0f, yawDegrees, 0f))
            if (size != null) setScaleVector(size.toVector3())
        }
    }

    /** A block that goes from one point to another of the same height. */
    private fun ModelEntity.lay(a: Vec3, b: Vec3, width: Float, height: Float) =
        place((a + b) * 0.5f, Vec3(hypot(b.x - a.x, b.z - a.z), height, width), yawAlong(b - a))

    /** The turn that takes the x axis along [way], as for the segments of the outline of the table. */
    private fun yawAlong(way: Vec3): Float = Math.toDegrees(atan2(-way.z.toDouble(), way.x.toDouble())).toFloat()

    private fun solid(color: Color4) = UnlitMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(color)
        setCullingMode(MaterialCullingMode.NONE)
    }

    private fun glass(color: Color4, opacity: Float) = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(color)
        setOpacity(opacity)
        setDepthWrite(false)
        setCullingMode(MaterialCullingMode.NONE)
    }

    private fun Vec3.toVector3() = Vector3(x, y, z)

    private companion object {
        val RED = Color4(0.78f, 0.12f, 0.12f, 1f)
        val LIGHT_RED = Color4(1f, 0.50f, 0.50f, 1f)
        val GREEN = Color4(0.06f, 0.66f, 0.34f, 1f)
        val WHITE = Color4(1f, 1f, 1f, 1f)
        val INK = Color4(0.08f, 0.08f, 0.09f, 1f)
        val BLACK = Color4(0f, 0f, 0f, 1f)
        val COLORS = mapOf(MarkTone.WRONG_GLASS to RED, MarkTone.WRONG_EDGE to LIGHT_RED, MarkTone.WRONG to RED, MarkTone.RIGHT to GREEN, MarkTone.NEEDED to WHITE)

        /** The most blocks of each kind that the two gaps ever need. A test counts them. */
        val BLOCKS = MAIN_MARK_BLOCKS
        const val FOOT = -0.190f
        const val THREAD = 0.0026f
        const val DASHES = EdgeMarks.MOST_DASHES
        const val WALL = 14
    }
}

/** How many blocks the stage keeps ready. */
internal val MAIN_MARK_BLOCKS = mapOf(MarkTone.WRONG_GLASS to 2, MarkTone.WRONG_EDGE to 26, MarkTone.WRONG to 2, MarkTone.RIGHT to 2, MarkTone.NEEDED to 5)
