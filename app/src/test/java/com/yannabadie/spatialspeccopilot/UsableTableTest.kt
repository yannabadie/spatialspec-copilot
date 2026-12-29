package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.ProjectedFootprint
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.model.UsableTable
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The line drawn on the table, the red piece and the arrow: all three from the rule that refuses, never from another one. */
class UsableTableTest {
    private val tables = mapOf(
        "living room, measured" to G4Fixtures.realLiving(),
        "living room, corners listed the other way round" to G4Fixtures.realLiving().let { it.copy(contourXZ = it.contourXZ.reversed()) },
        "oval" to AiTestFixtures.table(),
        "rectangle" to AiTestFixtures.table(contour = false),
        "corners all on one line, which say nothing" to AiTestFixtures.table(contour = false).let { it.copy(contourXZ = List(3) { i -> SurfaceContourPoint(it.centerXMeters + 0.1f * i, it.centerZMeters) }) },
        "one corner listed twice" to AiTestFixtures.table().let { it.copy(contourXZ = it.contourXZ + it.contourXZ.last()) },
        "round, bedroom" to AiTestFixtures.roundTable(0.318f, "ROUND")
    )

    /** How far one point is past the usable edge, as the app counts it. */
    private fun past(table: DetectedHorizontalSurface, x: Float, z: Float): Float {
        val point = ProjectedFootprint(0f, 0f, 0f, 0f, listOf(0f to 0f))
        return TableFitPlanner.projectedOffsetOverflow(table, point, x - table.centerXMeters, z - table.centerZMeters)
    }

    private fun area(polygon: List<SurfaceContourPoint>): Double =
        abs(polygon.indices.sumOf { i -> polygon[i].let { a -> polygon[(i + 1) % polygon.size].let { b -> a.x.toDouble() * b.z - b.x.toDouble() * a.z } } }) / 2

    private fun box(x: Float, z: Float, width: Float, depth: Float, turn: Double): List<SurfaceContourPoint> =
        listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1).map { (i, j) ->
            val a = i * width / 2.0
            val b = j * depth / 2.0
            SurfaceContourPoint((x + a * cos(turn) + b * sin(turn)).toFloat(), (z - a * sin(turn) + b * cos(turn)).toFloat())
        }

    private fun contains(polygon: List<SurfaceContourPoint>, x: Float, z: Float): Boolean {
        val sides = polygon.indices.map { i -> polygon[i].let { a -> polygon[(i + 1) % polygon.size].let { b -> (b.x - a.x) * (z - a.z) - (b.z - a.z) * (x - a.x) } } }
        return sides.all { it >= 0f } || sides.all { it <= 0f }
    }

    @Test
    fun theLineOnTheTableIsWhereTheAppBeginsToRefuse() {
        val random = Random(28)
        for ((name, table) in tables) {
            val line = UsableTable.outline(table)
            assertTrue("$name: ${line.size} corners", line.size >= 4)
            for (corner in line) assertEquals("$name: a corner of the line", 0f, past(table, corner.x, corner.z), 0.0002f)
            var inside = 0
            repeat(4000) {
                val x = table.centerXMeters + (random.nextFloat() - 0.5f) * table.widthMeters * 1.3f
                val z = table.centerZMeters + (random.nextFloat() - 0.5f) * table.depthMeters * 1.3f
                val over = past(table, x, z)
                if (over < 0.0003f && over > 0f) return@repeat          // on the line, to a third of a millimetre
                assertEquals("$name at ($x, $z), $over m past", over == 0f, contains(line, x, z))
                if (over == 0f) inside++
            }
            assertTrue("$name: $inside", inside > 400)
        }
    }

    @Test
    fun theRedPieceIsAllThatIsPastTheLineAndNothingElse() {
        val random = Random(12)
        for ((name, table) in tables) {
            var cut = 0
            repeat(400) {
                val shape = box(
                    table.centerXMeters + (random.nextFloat() - 0.5f) * table.widthMeters * 1.2f,
                    table.centerZMeters + (random.nextFloat() - 0.5f) * table.depthMeters * 1.2f, 0.141f, 0.113f, random.nextDouble() * 6.3
                )
                val pieces = UsableTable.outside(shape, table)
                val worst = shape.maxOf { past(table, it.x, it.z) }
                if (worst < 0.0003f) assertTrue("$name: ${pieces.size} pieces, $worst m past", pieces.sumOf(::area) < 1e-6)
                if (worst > 0.001f) assertTrue("$name: nothing red, $worst m past", pieces.isNotEmpty())
                // Every point of the box is either on the usable part or in one piece, and in one only.
                repeat(40) {
                    val a = random.nextFloat()
                    val b = random.nextFloat()
                    val x = shape[0].x + (shape[1].x - shape[0].x) * a + (shape[3].x - shape[0].x) * b
                    val z = shape[0].z + (shape[1].z - shape[0].z) * a + (shape[3].z - shape[0].z) * b
                    val over = past(table, x, z)
                    if (over > 0.0005f) {
                        assertTrue("$name at ($x, $z), $over m past: in no piece", pieces.any { contains(it, x, z) })
                        cut++
                    }
                    if (over == 0f) assertTrue("$name at ($x, $z): red, and yet usable", pieces.none { contains(it, x, z) && area(it) > 1e-7 } || past(table, x + 0.0004f, z) + past(table, x - 0.0004f, z) + past(table, x, z + 0.0004f) + past(table, x, z - 0.0004f) > 0f)
                }
                assertTrue("$name: the pieces overlap", pieces.sumOf(::area) <= area(shape) + 1e-6)
            }
            assertTrue("$name: $cut points past the line", cut > 200)
        }
    }

    /** The arrow shows the shortest way: gone that far, everything is on the usable part; a little less, and it is not. */
    @Test
    fun theArrowIsTheShortestWayBack() {
        val random = Random(4)
        for ((name, table) in tables - "round, bedroom") {
            var ways = 0
            repeat(300) {
                val shape = box(
                    table.centerXMeters + (random.nextFloat() - 0.5f) * table.widthMeters, table.centerZMeters + (random.nextFloat() - 0.5f) * table.depthMeters,
                    0.36f, 0.24f, random.nextDouble() * 6.3
                )
                fun worst(by: Float, x: Float, z: Float) = shape.maxOf { past(table, it.x + x * by, it.z + z * by) }
                val way = UsableTable.wayBack(shape, table)
                if (worst(0f, 0f, 0f) == 0f) return@repeat assertNull("$name: nothing to do", way)
                assertNotNull(name, way)
                assertEquals("$name: a direction", 1f, hypot(way!!.x, way.z), 0.001f)
                assertTrue("$name: ${way.meters} m is enough, ${worst(way.meters, way.x, way.z)} m left", worst(way.meters, way.x, way.z) < 0.0002f)
                assertTrue("$name: less would do", worst(way.meters - 0.002f, way.x, way.z) > 0.0005f)
                for (side in listOf(-0.5, -0.2, 0.2, 0.5)) {
                    val x = (way.x * cos(side) - way.z * sin(side)).toFloat()
                    val z = (way.x * sin(side) + way.z * cos(side)).toFloat()
                    assertTrue("$name: a shorter way at $side", worst(way.meters - 0.001f, x, z) > 0f)
                }
                ways++
            }
            assertTrue("$name: $ways", ways > 60)
        }
        val tooLarge = box(-0.02f, -1.45f, 0.40f, 0.30f, 0.0)
        assertNull("no place of this table holds it", UsableTable.wayBack(tooLarge, tables.getValue("round, bedroom")))
    }

    /** A box that begins exactly on the line is red as a whole; one that ends there has nothing red. */
    @Test
    fun theLineItselfIsStillUsable() {
        val table = AiTestFixtures.table(contour = false).copy(widthMeters = 1.1f, depthMeters = 1.1f, centerXMeters = 0f, centerZMeters = 0f, contourXZ = emptyList())
        assertEquals(0.02, UsableTable.outside(box(0.55f, 0f, 0.1f, 0.2f, 0.0), table).sumOf(::area), 1e-6)
        assertEquals(emptyList<List<SurfaceContourPoint>>(), UsableTable.outside(box(0.45f, 0f, 0.1f, 0.2f, 0.0), table))
        assertEquals("one side on the line, ten centimetres past another", 0.02, UsableTable.outside(box(0.4f, 0.5f, 0.2f, 0.2f, 0.0), table).sumOf(::area), 1e-6)
    }

    @Test
    fun aTableWithNothingUsableHasNoLine() {
        assertEquals(emptyList<SurfaceContourPoint>(), UsableTable.outline(AiTestFixtures.roundTable(0.09f, "SAUCER")))
    }
}
