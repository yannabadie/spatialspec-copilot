package com.yannabadie.spatialspeccopilot.scene

import com.yannabadie.spatialspeccopilot.model.Vec3
import kotlin.math.abs

/** What the table search compares between two versions of a surface. Metres. */
internal data class SurfaceReading(val position: Vec3, val size: Vec3, val isTable: Boolean) {
    /** A surface that turns out to be a table counts once; labels that come and go afterwards do not. */
    fun differsFrom(reference: SurfaceReading): Boolean =
        (isTable && !reference.isTable) || farApart(position, reference.position) || farApart(size, reference.size)

    private fun farApart(a: Vec3, b: Vec3): Boolean = maxOf(abs(a.x - b.x), abs(a.y - b.y), abs(a.z - b.z)) > CHANGE_METERS

    companion object {
        const val CHANGE_METERS = 0.02f
    }
}

/**
 * Surfaces seen during one search, by anchor UUID, and when a table among them last changed. The kept anchor is always the last one received.
 *
 * A headset refines its surfaces all the time. Only a new table, a removed one, or one whose place or size has moved by more than two
 * centimetres since its last change restarts the calm window: small corrections do not, unless they add up. Walls, floors and furniture
 * never do: the search waits for a table and for nothing else.
 */
internal class ObservedSurfaces<T : Any>(
    private val clockMs: () -> Long,
    private val readingOf: (T) -> SurfaceReading
) {
    private val anchors = LinkedHashMap<String, T>()
    private val references = HashMap<String, SurfaceReading>()
    private val gone = HashSet<String>()

    /** Zero until a first surface is seen, a table or not. */
    var firstSeenMs: Long = 0L
        @Synchronized get
        private set

    /** Zero until a first table is seen. */
    var lastTableChangeMs: Long = 0L
        @Synchronized get
        private set

    val values: List<T>
        @Synchronized get() = anchors.values.toList()

    val ids: Set<String>
        @Synchronized get() = anchors.keys.toSet()

    /** From an event of the system: added, updated or loaded. */
    @Synchronized
    fun received(id: String, anchor: T) {
        gone -= id
        keep(id, anchor)
    }

    /** From the list of all anchors, which may have been read just before a removal. */
    @Synchronized
    fun listed(id: String, anchor: T) {
        if (id !in gone) keep(id, anchor)
    }

    @Synchronized
    fun removed(id: String) {
        gone += id
        anchors -= id
        if (references.remove(id)?.isTable == true) lastTableChangeMs = clockMs()
    }

    private fun keep(id: String, anchor: T) {
        if (firstSeenMs == 0L) firstSeenMs = clockMs()
        anchors[id] = anchor
        val reading = readingOf(anchor)
        val reference = references[id]
        if (reference == null || reading.differsFrom(reference)) {
            val isTable = reading.isTable || reference?.isTable == true
            references[id] = reading.copy(isTable = isTable)
            if (isTable) lastTableChangeMs = clockMs()
        }
    }
}

/**
 * Says when a table search may read its anchors, and stop if the module can stand on one of the tables.
 *
 * The planes of a room come first, its meshes a few seconds later. A plane that carries the label of a table can be one of its sides, and the
 * plane of an oval table is the rectangle around it: only the mesh gives the top and its edge. The anchors are read [calmMs] after the last
 * change of a table, or after the first mesh, and once for each of these changes. The search does not wait for the meshes longer than
 * [meshPatienceMs].
 */
internal class SearchCalm(private val startedMs: Long, private val calmMs: Long, private val meshPatienceMs: Long) {
    private var readMs = 0L

    /** [meshes]: null when the search does not read them. */
    fun reached(nowMs: Long, planes: ObservedSurfaces<*>, meshes: ObservedSurfaces<*>?): Boolean {
        val lastTableChangeMs = maxOf(planes.lastTableChangeMs, meshes?.lastTableChangeMs ?: 0L)
        if (lastTableChangeMs == 0L) return false
        if (meshes != null && meshes.firstSeenMs == 0L && nowMs - startedMs < meshPatienceMs) return false
        val calmSinceMs = maxOf(lastTableChangeMs, meshes?.firstSeenMs ?: 0L)
        if (nowMs - calmSinceMs < calmMs || calmSinceMs == readMs) return false
        readMs = calmSinceMs
        return true
    }
}
