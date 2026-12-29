package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.scene.ObservedSurfaces
import com.yannabadie.spatialspeccopilot.scene.SearchCalm
import com.yannabadie.spatialspeccopilot.scene.SurfaceReading
import org.junit.Assert.assertEquals
import org.junit.Test

/** A real headset refines its surfaces all the time: the search must still end 1.5 s after the last real change of a table. */
class ObservedSurfacesTest {
    private data class Surface(val version: Int, val x: Float = 0f, val width: Float = 1.5f, val isTable: Boolean = true)

    private var now = 0L
    private val seen = ObservedSurfaces<Surface>({ now }) { SurfaceReading(Vec3(it.x, 0.5f, 0f), Vec3(it.width, 0f, 0.9f), it.isTable) }

    private fun at(ms: Long, step: () -> Unit): Long {
        now = ms; step(); return seen.lastTableChangeMs
    }

    @Test
    fun aSurfaceRefinedAllTheTimeDoesNotRestartTheCalmWindow() {
        assertEquals("nothing seen yet", 0L, seen.lastTableChangeMs)
        assertEquals("a new surface", 500L, at(500L) { seen.received("table", Surface(0)) })
        for (i in 1..140) at(500L + i * 100L) { seen.received("table", Surface(i, x = if (i % 2 == 0) 0.008f else -0.008f, width = 1.5f + 0.0001f * i)) }
        assertEquals("fourteen seconds of small updates", 500L, seen.lastTableChangeMs)
        assertEquals("the kept anchor is the last one received", listOf(140), seen.values.map { it.version })
    }

    @Test
    fun aRealChangeRestartsIt() {
        at(100L) { seen.received("table", Surface(0)) }
        assertEquals("moved by 3 cm", 200L, at(200L) { seen.received("table", Surface(1, x = 0.03f)) })
        assertEquals("grown by 3 cm", 300L, at(300L) { seen.received("table", Surface(2, x = 0.03f, width = 1.53f)) })
        assertEquals("another table", 400L, at(400L) { seen.listed("desk", Surface(0)) })
        at(450L) { seen.received("board", Surface(0, isTable = false)) }
        assertEquals("a surface that turns out to be a table", 500L, at(500L) { seen.received("board", Surface(1)) })
        at(510L) { seen.received("board", Surface(2, isTable = false)) }
        assertEquals("a label that comes and goes counts once", 500L, at(520L) { seen.received("board", Surface(3)) })
        // Slow drift: no single step is long, the sum is.
        for (i in 1..5) at(500L + i * 100L) { seen.received("table", Surface(2 + i, x = 0.03f + 0.005f * i, width = 1.53f)) }
        assertEquals("half a centimetre at a time also counts, once it adds up", 1000L, seen.lastTableChangeMs)
    }

    @Test
    fun wallsAndFurnitureDoNotHoldTheSearch() {
        at(100L) { seen.received("wall", Surface(0, isTable = false)) }
        assertEquals("no table yet", 0L, seen.lastTableChangeMs)
        at(200L) { seen.received("table", Surface(0)) }
        for (i in 1..70) at(200L + i * 200L) {
            seen.received("wall", Surface(i, x = 0.05f * i, isTable = false))
            seen.received("chair $i", Surface(0, isTable = false))
            seen.removed("chair ${i - 1}")
        }
        assertEquals("fourteen seconds of real changes, none of a table", 200L, seen.lastTableChangeMs)
    }

    @Test
    fun aSurfaceTheSystemRemovesIsNoLongerACandidate() {
        at(100L) { seen.received("table", Surface(0)) }
        at(100L) { seen.received("ghost", Surface(0)) }
        assertEquals(900L, at(900L) { seen.removed("ghost") })
        assertEquals("a removal of an unknown surface changes nothing", 900L, at(950L) { seen.removed("other") })
        // A list read just before the removal must not bring it back; a new event may.
        at(1000L) { seen.listed("ghost", Surface(1)) }
        assertEquals(1, seen.values.size)
        assertEquals(1100L, at(1100L) { seen.received("ghost", Surface(2)) })
        assertEquals(2, seen.values.size)
    }

    // --- when the search stops -----------------------------------------------------------------------------------------------------------

    /** A table that the module can stand on; the side of a table carries the same label. */
    private val tabletop = Surface(0)
    private val side = Surface(0, width = 0.02f)
    private val wall = Surface(0, isTable = false)
    private var readings = 0

    /** One search as the app runs it, every 50 ms from 1000 to 16 000: what arrives in the planes and in the meshes, and when it stops. */
    private fun search(meshesExpected: Boolean = true, planes: Map<Long, Surface> = emptyMap(), meshes: Map<Long, Surface> = emptyMap()): Long? {
        val reading = { it: Surface -> SurfaceReading(Vec3(it.x, 0.5f, 0f), Vec3(it.width, 0f, 0.9f), it.isTable) }
        val flat = ObservedSurfaces({ now }, reading); val solid = ObservedSurfaces({ now }, reading)
        val calm = SearchCalm(startedMs = 1_000L, calmMs = 1_500L, meshPatienceMs = 8_000L)
        readings = 0
        for (ms in 1_000L..16_000L step 50L) {
            now = ms
            planes.filterKeys { it <= ms }.forEach { (at, plane) -> flat.listed("plane $at", plane) }
            meshes.filterKeys { it <= ms }.forEach { (at, mesh) -> solid.listed("mesh $at", mesh) }
            if (calm.reached(ms, flat, solid.takeIf { meshesExpected })) {
                readings++
                if ((flat.values + solid.values).any { it.isTable && it.width > 0.2f }) return ms
            }
        }
        return null
    }

    @Test
    fun aTableLabelOnASideDoesNotEndTheSearch() {
        // The bedroom of the emulator: three planes labelled TABLE, none of them the top of the table, then the mesh, more than 1.5 s later.
        assertEquals("the mesh gives the table", 7_300L, search(planes = mapOf(3_000L to side), meshes = mapOf(5_800L to tabletop)))
        assertEquals("without a mesh, the search goes on to its end", null, search(planes = mapOf(3_000L to side)))
        assertEquals("the same when no mesh is asked", null, search(meshesExpected = false, planes = mapOf(3_000L to side)))
        assertEquals("a top that comes after the sides ends it", 9_500L, search(meshesExpected = false, planes = mapOf(3_000L to side, 8_000L to tabletop)))
    }

    @Test
    fun theSearchWaitsForTheMeshesWhichGiveTheEdge() {
        // The living room: its plane is the rectangle around an oval table.
        assertEquals("the table is a plane first, then a mesh", 7_300L, search(planes = mapOf(3_000L to tabletop), meshes = mapOf(5_800L to tabletop)))
        assertEquals("the first mesh is a wall, the table follows", 8_500L, search(planes = mapOf(3_000L to tabletop), meshes = mapOf(5_800L to wall, 7_000L to tabletop)))
        assertEquals("the meshes hold no table: the plane is kept", 7_300L, search(planes = mapOf(3_000L to tabletop), meshes = mapOf(5_800L to wall)))
        assertEquals("the meshes come first", 4_500L, search(planes = mapOf(3_000L to tabletop), meshes = mapOf(2_000L to tabletop)))
    }

    @Test
    fun theWaitForTheMeshesHasALimit() {
        assertEquals("no mesh ever comes", 9_000L, search(planes = mapOf(3_000L to tabletop)))
        assertEquals("a table seen just before the limit still gets its calm", 10_300L, search(planes = mapOf(8_800L to tabletop)))
        assertEquals("only planes are asked", 4_500L, search(meshesExpected = false, planes = mapOf(3_000L to tabletop)))
        assertEquals("a room without a table", null, search(planes = mapOf(3_000L to wall), meshes = mapOf(5_800L to wall)))
    }

    @Test
    fun theAnchorsAreReadOnceForEachStateOfTheTables() {
        search(planes = mapOf(3_000L to side), meshes = mapOf(5_800L to side))
        assertEquals("nothing changed after the meshes", 1, readings)
        search(planes = mapOf(3_000L to side), meshes = mapOf(5_800L to side, 9_000L to tabletop))
        assertEquals("then a tabletop came", 2, readings)
    }
}
