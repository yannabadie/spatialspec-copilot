package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.model.CockpitBasis
import com.yannabadie.spatialspeccopilot.model.CockpitPanelId
import com.yannabadie.spatialspeccopilot.model.CockpitPanelLayout
import com.yannabadie.spatialspeccopilot.model.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CockpitPanelLayoutRegressionTest {
    @Test
    fun directlyAbovePivotKeepsOrthonormalHorizontalBasis() {
        val basis = CockpitPanelLayout.basis(
            viewerX = 0f,
            viewerEyeY = 2.5f,
            viewerZ = 0f,
            pivot = Vec3(0f, 0.7f, 0f),
            viewerForward = Vec3(0f, -1f, 0f)
        )
        assertEquals(1f, basis.fx * basis.fx + basis.fy * basis.fy + basis.fz * basis.fz, 0.001f)
        assertEquals("right must stay a unit horizontal vector", 1f, hypot(basis.rX, basis.rZ), 0.001f)
        assertEquals(1f, basis.uX * basis.uX + basis.uY * basis.uY + basis.uZ * basis.uZ, 0.001f)
        assertEquals(0f, basis.rX * basis.uX + basis.rZ * basis.uZ, 0.001f)
        assertEquals(0f, basis.rX * basis.fx + basis.rZ * basis.fz, 0.001f)
        val p1 = CockpitPanelLayout.viewPoint(basis, -0.42f, 0.02f)
        val p2 = CockpitPanelLayout.viewPoint(basis, 0.42f, 0.02f)
        val separation = hypot((p1.x - p2.x).toDouble(), (p1.z - p2.z).toDouble())
        assertTrue("panel points must not collapse directly above the pivot", separation > 0.2)
    }

    @Test
    fun nearVerticalViewKeepsBasisUnitLength() {
        val basis = CockpitPanelLayout.basis(
            viewerX = 0f,
            viewerEyeY = 2.5f,
            viewerZ = 0f,
            pivot = Vec3(0.001f, 0.7f, 0.001f),
            viewerForward = Vec3(0f, -1f, 0f)
        )
        assertTrue(abs(hypot(basis.rX, basis.rZ) - 1f) < 0.001f)
        assertTrue(abs(basis.uX * basis.uX + basis.uY * basis.uY + basis.uZ * basis.uZ - 1f) < 0.001f)
    }

    @Test
    fun floatingFoldDefaultsRestoreEveryPanelInitialRotation() {
        assertEquals(Triple(8f, 0f, 0f), CockpitPanelLayout.defaultEuler(CockpitPanelId.HEADER))
        assertEquals(Triple(4f, 0f, 0f), CockpitPanelLayout.defaultEuler(CockpitPanelId.VERDICT))
        assertEquals(Triple(7f, 0f, 0f), CockpitPanelLayout.defaultEuler(CockpitPanelId.ONBOARDING))
        assertEquals(Triple(6f, 0f, 0f), CockpitPanelLayout.defaultEuler(CockpitPanelId.SIGN_OFF))
        assertEquals(Triple(-8f, 0f, 0f), CockpitPanelLayout.defaultEuler(CockpitPanelId.GAZE_BAR))
        assertEquals(Triple(0f, 18f, 0f), CockpitPanelLayout.defaultEuler(CockpitPanelId.INSPECTOR))
        assertEquals(Triple(0f, -18f, 0f), CockpitPanelLayout.defaultEuler(CockpitPanelId.COPILOT))
    }

    private val eye = Vec3(0f, 1.65f, -0.256f)
    private val sidePanels = listOf(CockpitPanelId.INSPECTOR, CockpitPanelId.COPILOT)

    private fun seatedBasis(pivot: Vec3): CockpitBasis =
        CockpitPanelLayout.basis(viewerX = eye.x, viewerEyeY = eye.y, viewerZ = eye.z, pivot = pivot)

    private fun facing(aim: Vec3): Triple<Float, Float, Float> =
        CockpitPanelLayout.facingEuler(eye.x, eye.y, eye.z, aim)

    /**
     * Lean on screen, in degrees, of the horizontal edges of a panel at [position] with rotation [euler],
     * for a head without roll that looks [lookRight] to the right and [lookDown] below the horizon.
     */
    private fun screenLean(
        position: Vec3,
        euler: Triple<Float, Float, Float>,
        lookRight: Double,
        lookDown: Double
    ): Double {
        val r = Math.toRadians(lookRight)
        val d = Math.toRadians(lookDown)
        val forward = doubleArrayOf(sin(r) * cos(d), -sin(d), -cos(r) * cos(d))
        val right = doubleArrayOf(cos(r), 0.0, sin(r))
        val up = doubleArrayOf(sin(r) * sin(d), cos(d), -cos(r) * sin(d))
        fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
        val yaw = Math.toRadians(euler.second.toDouble())
        fun onScreen(step: Double): Pair<Double, Double> {
            val point = doubleArrayOf(
                position.x - eye.x + step * cos(yaw),
                (position.y - eye.y).toDouble(),
                position.z - eye.z - step * sin(yaw)
            )
            val depth = dot(point, forward)
            return dot(point, right) / depth to dot(point, up) / depth
        }
        val (x0, y0) = onScreen(-0.05)
        val (x1, y1) = onScreen(0.05)
        return Math.toDegrees(atan2(y1 - y0, x1 - x0))
    }

    @Test
    fun panelsWithoutAnAimKeepTheirPreviousRotation() {
        val basis = seatedBasis(Vec3(0.12f, 0.73f, -0.93f))
        for (up in listOf(0.52f, 0.315f, 0.28f, 0.24f, 0.02f, -0.38f)) {
            for (right in listOf(-0.42f, 0f, 0.42f)) {
                val p = CockpitPanelLayout.viewPoint(basis, right, up)
                val tx = eye.x - p.x
                val ty = eye.y - p.y
                val tz = eye.z - p.z
                val yaw = Math.toDegrees(atan2(tx.toDouble(), tz.toDouble())).toFloat()
                val pitch = Math.toDegrees(atan2(-ty.toDouble(), hypot(tx, tz).toDouble())).toFloat()
                assertEquals(Triple(pitch, yaw, 0f), facing(p))
            }
        }
    }

    @Test
    fun sidePanelsStandLevelWhenTheViewerLooksDownAtTheAssembly() {
        // Table 45, 54 and 65 degrees below the horizon.
        for (pivotZ in listOf(-1.16f, -0.93f, -0.67f)) {
            val basis = seatedBasis(Vec3(0.12f, 0.73f, pivotZ))
            val lookRight = Math.toDegrees(atan2(basis.fx.toDouble(), -basis.fz.toDouble()))
            val lookDown = Math.toDegrees(kotlin.math.asin(-basis.fy.toDouble()))
            for (panel in sidePanels) {
                val placed = CockpitPanelLayout.seatedSidePanel(panel, basis)
                val before = screenLean(placed.position, facing(placed.position), lookRight, lookDown)
                val after = screenLean(placed.position, facing(placed.aim), lookRight, lookDown)
                assertTrue("$panel leaned $before before", abs(before) > 15.0)
                assertEquals("$panel must stand level", 0.0, after, 0.05)
            }
        }
    }

    @Test
    fun sidePanelsStayUnderSixDegreesWhenTheGazeIsOffTheAssembly() {
        val basis = seatedBasis(Vec3(0.12f, 0.73f, -0.93f))
        for (lookRight in listOf(4.0, 10.0, 16.0)) {
            for (lookDown in listOf(50.0, 54.0, 58.0)) {
                for (panel in sidePanels) {
                    val placed = CockpitPanelLayout.seatedSidePanel(panel, basis)
                    val before = screenLean(placed.position, facing(placed.position), lookRight, lookDown)
                    val after = screenLean(placed.position, facing(placed.aim), lookRight, lookDown)
                    val pose = "$panel, looking $lookRight right and $lookDown down"
                    assertTrue("$pose: $after", abs(after) <= 6.0)
                    assertTrue("$pose: $before before, $after now", abs(after) < abs(before) - 10.0)
                }
            }
        }
    }

    @Test
    fun readingSizeOnlyChangesTheCopilotAndKeepsItLevel() {
        for (distance in listOf(0.5f, 1.0f, 1.5f, 5.0f)) {
            val basis = seatedBasis(Vec3(eye.x, eye.y - distance * 0.6f, eye.z - distance * 0.8f))
            val usual = CockpitPanelLayout.seatedSidePanel(CockpitPanelId.COPILOT, basis)
            val reading = CockpitPanelLayout.seatedSidePanel(CockpitPanelId.COPILOT, basis, reading = true)
            assertEquals(usual.scale * CockpitPanelLayout.READING_ZOOM, reading.scale, 0.0001f)
            assertEquals(CockpitPanelLayout.viewPoint(basis, 0.51f, 0.02f), reading.position)
            assertEquals(usual.aim, reading.aim)
            assertEquals(
                CockpitPanelLayout.seatedSidePanel(CockpitPanelId.INSPECTOR, basis),
                CockpitPanelLayout.seatedSidePanel(CockpitPanelId.INSPECTOR, basis, reading = true)
            )
        }
    }

    @Test
    fun sidePanelsCanOnlyBePutAwayWhileTheModuleIsSeated() {
        assertTrue(CockpitPanelLayout.sidePanelsShown(asked = true, seated = true))
        assertTrue(CockpitPanelLayout.sidePanelsShown(asked = true, seated = false))
        assertTrue(CockpitPanelLayout.sidePanelsShown(asked = false, seated = false))
        assertEquals(false, CockpitPanelLayout.sidePanelsShown(asked = false, seated = true))
    }

    @Test
    fun sidePanelsKeepTheirPlaceAndScaleBounds() {
        val expected = mapOf(
            CockpitPanelId.INSPECTOR to (-0.46f to 1.55f),
            CockpitPanelId.COPILOT to (0.46f to 1.45f)
        )
        for (distance in listOf(0.1f, 0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 5.0f)) {
            val basis = seatedBasis(Vec3(eye.x, eye.y - distance * 0.6f, eye.z - distance * 0.8f))
            for ((panel, spec) in expected) {
                val (right, maxScale) = spec
                val placed = CockpitPanelLayout.seatedSidePanel(panel, basis)
                assertEquals(CockpitPanelLayout.viewPoint(basis, right, 0.02f), placed.position)
                assertEquals(CockpitPanelLayout.viewPoint(basis, 0f, 0.02f), placed.aim)
                assertEquals((maxScale * basis.k).coerceIn(0.35f, maxScale), placed.scale, 0f)
                assertTrue("$panel at $distance m: ${placed.scale}", placed.scale in 0.35f..maxScale)
            }
        }
        val far = seatedBasis(Vec3(eye.x, eye.y - 3f, eye.z - 4f))
        assertEquals(1.55f, CockpitPanelLayout.seatedSidePanel(CockpitPanelId.INSPECTOR, far).scale, 0f)
        assertEquals(1.45f, CockpitPanelLayout.seatedSidePanel(CockpitPanelId.COPILOT, far).scale, 0f)
    }
}
