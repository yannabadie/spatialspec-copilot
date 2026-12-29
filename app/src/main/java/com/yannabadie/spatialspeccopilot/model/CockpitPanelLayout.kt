package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

enum class CockpitPanelId {
    HEADER,
    VERDICT,
    ONBOARDING,
    SIGN_OFF,
    GAZE_BAR,
    INSPECTOR,
    COPILOT
}

data class CockpitBasis(
    val fx: Float,
    val fy: Float,
    val fz: Float,
    val rX: Float,
    val rZ: Float,
    val uX: Float,
    val uY: Float,
    val uZ: Float,
    val dist3: Float,
    val dp: Float,
    val k: Float,
    val center: Vec3
)

/** Place of a side panel, the point whose viewing angle it takes, and its scale. */
data class SidePanelPlacement(
    val position: Vec3,
    val aim: Vec3,
    val scale: Float
)

/** Where the head is and where it looks, in stage space. */
data class HeadPose(val position: Vec3, val forward: Vec3)

/**
 * What the places of the panels depend on, apart from the head: where the module stands, whether it sits on a table, and whether Gemini's
 * card is open, to be read.
 */
data class CockpitLayout(val pivot: Vec3, val seated: Boolean, val reading: Boolean = false)

/** Place of a panel, its pitch, yaw and roll in degrees, and its scale. */
data class PanelPlace(val position: Vec3, val euler: Triple<Float, Float, Float>, val scale: Float)

/**
 * Screen-aware cockpit basis and default panel rotations. Keeps a unit horizontal right vector
 * and a unit up vector even when the viewer is directly above (or nearly above) the pivot.
 */
object CockpitPanelLayout {
    private const val MIN_DISTANCE_M = 0.25f
    private const val HORIZONTAL_EPSILON = 0.0001f
    private const val CARD_FORWARD_METERS = 0.06f

    /** Growth of the copilot panel while Gemini's card is open: its text has to be read, not only seen. */
    const val READING_ZOOM = 1.9f

    fun basis(
        viewerX: Float,
        viewerEyeY: Float,
        viewerZ: Float,
        pivot: Vec3,
        viewerForward: Vec3 = Vec3(0f, 0f, -1f)
    ): CockpitBasis {
        val vx = pivot.x - viewerX
        val vy = pivot.y - viewerEyeY
        val vz = pivot.z - viewerZ
        val rawDist3 = sqrt(vx * vx + vy * vy + vz * vz)
        val dist3 = rawDist3.coerceAtLeast(MIN_DISTANCE_M)
        val fx: Float
        val fy: Float
        val fz: Float
        if (rawDist3.isFinite() && rawDist3 > 0.0001f) {
            fx = vx / rawDist3
            fy = vy / rawDist3
            fz = vz / rawDist3
        } else {
            val fallbackLength = sqrt(
                viewerForward.x * viewerForward.x +
                    viewerForward.y * viewerForward.y +
                    viewerForward.z * viewerForward.z
            )
            if (fallbackLength.isFinite() && fallbackLength > 0.0001f) {
                fx = viewerForward.x / fallbackLength
                fy = viewerForward.y / fallbackLength
                fz = viewerForward.z / fallbackLength
            } else {
                fx = 0f
                fy = 0f
                fz = -1f
            }
        }

        val horizontal = hypot(vx, vz)
        val rX: Float
        val rZ: Float
        if (horizontal > HORIZONTAL_EPSILON) {
            rX = -vz / horizontal
            rZ = vx / horizontal
        } else {
            val forwardHorizontal = hypot(viewerForward.x, viewerForward.z)
            if (forwardHorizontal > HORIZONTAL_EPSILON) {
                // Right-handed screen right for the horizontal heading, perpendicular to it.
                rX = -viewerForward.z / forwardHorizontal
                rZ = viewerForward.x / forwardHorizontal
            } else {
                rX = 1f
                rZ = 0f
            }
        }
        val uX = -rZ * fy
        val uY = rZ * fx - rX * fz
        val uZ = rX * fy
        val dp = max(0.55f, dist3 - 0.22f)
        val k = dp / 1.99f * 0.90f
        val center = Vec3(
            viewerX + fx * dp,
            viewerEyeY + fy * dp,
            viewerZ + fz * dp
        )
        return CockpitBasis(
            fx = fx,
            fy = fy,
            fz = fz,
            rX = rX,
            rZ = rZ,
            uX = uX,
            uY = uY,
            uZ = uZ,
            dist3 = dist3,
            dp = dp,
            k = k,
            center = center
        )
    }

    fun viewPoint(basis: CockpitBasis, rightOffsetDp: Float, upOffsetDp: Float): Vec3 {
        val r = rightOffsetDp * basis.dp
        val u = upOffsetDp * basis.dp
        return basis.center + Vec3(
            basis.rX * r + basis.uX * u,
            basis.uY * u,
            basis.rZ * r + basis.uZ * u
        )
    }

    /** Pitch, yaw and roll in degrees that turn a panel at [aim] towards the viewer. */
    fun facingEuler(viewerX: Float, viewerEyeY: Float, viewerZ: Float, aim: Vec3): Triple<Float, Float, Float> {
        val tx = viewerX - aim.x
        val ty = viewerEyeY - aim.y
        val tz = viewerZ - aim.z
        val horiz = hypot(tx, tz).coerceAtLeast(0.02f)
        val yaw = Math.toDegrees(atan2(tx.toDouble(), tz.toDouble())).toFloat()
        val pitch = Math.toDegrees(atan2(-ty.toDouble(), horiz.toDouble())).toFloat()
        return Triple(pitch, yaw, 0f)
    }

    /**
     * Seated place of the inspector (left) and the copilot (right). Both take the angle of the point
     * between them. When each one faced the viewer from its own place, looking down at a table made
     * them lean about 20 degrees on screen, in opposite directions.
     *
     * With [reading], the copilot grows by [READING_ZOOM] and moves out by as much as its left edge needs to stay
     * clear of the sign.
     */
    fun seatedSidePanel(panel: CockpitPanelId, basis: CockpitBasis, reading: Boolean = false): SidePanelPlacement {
        val large = reading && panel == CockpitPanelId.COPILOT
        val (rightOffsetDp, maxScale) = when (panel) {
            CockpitPanelId.INSPECTOR -> -0.46f to 1.55f
            CockpitPanelId.COPILOT -> (if (large) 0.51f else 0.46f) to 1.45f
            else -> error("$panel is not a side panel")
        }
        return SidePanelPlacement(
            position = viewPoint(basis, rightOffsetDp, 0.02f),
            aim = viewPoint(basis, 0f, 0.02f),
            scale = (maxScale * basis.k).coerceIn(0.35f, maxScale) * (if (large) READING_ZOOM else 1f)
        )
    }

    /**
     * Place of every panel. On a table, they are arranged around the module as the eye sees it and turned to the eye, so [head] alone moves
     * them. In the air, and while the head is unknown, they keep their usual places and go where the module goes.
     */
    fun places(layout: CockpitLayout, head: HeadPose?): Map<CockpitPanelId, PanelPlace> =
        if (layout.seated && head != null) placesAroundTheModule(layout, head) else usualPlaces(layout)

    /**
     * Screen-aware seated cockpit: the sign, the panels and the command bar around the module, on the axis of the view and at a size that
     * goes with the distance, so that the whole workspace can be read without stepping back.
     */
    private fun placesAroundTheModule(layout: CockpitLayout, head: HeadPose): Map<CockpitPanelId, PanelPlace> {
        val eye = head.position
        val basis = basis(eye.x, eye.y, eye.z, layout.pivot, head.forward)
        val k = basis.k
        fun facing(position: Vec3, scale: Float, aim: Vec3 = position) =
            PanelPlace(position, facingEuler(eye.x, eye.y, eye.z, aim), scale)
        fun centered(upOffsetDp: Float, scale: Float) = facing(viewPoint(basis, 0f, upOffsetDp), scale)
        fun side(panel: CockpitPanelId) =
            seatedSidePanel(panel, basis, layout.reading).let { facing(it.position, it.scale, it.aim) }
        val signScale = (1.02f * basis.dp).coerceIn(0.60f, 2.40f)
        return mapOf(
            CockpitPanelId.HEADER to centered(0.52f, (1.50f * k * 0.92f).coerceIn(0.32f, 1.50f)),
            CockpitPanelId.VERDICT to centered(0.315f, signScale),
            CockpitPanelId.ONBOARDING to centered(0.28f, (1.45f * k).coerceIn(0.35f, 1.45f)),
            // The sign-off card stands in for the sign, which is hidden while it is open: same scale, a little higher.
            CockpitPanelId.SIGN_OFF to centered(0.30f, signScale),
            CockpitPanelId.INSPECTOR to side(CockpitPanelId.INSPECTOR),
            CockpitPanelId.COPILOT to side(CockpitPanelId.COPILOT),
            CockpitPanelId.GAZE_BAR to centered(-0.38f, (1.60f * k * 0.90f).coerceIn(0.34f, 1.60f))
        )
    }

    /**
     * Place of a dimension card: [CARD_FORWARD_METERS] in front of its [point] and turned to the eye. Like the side panels, the two cards
     * take the angle of the module, so that they do not lean in opposite directions. Without a [head] they face the front of the stage.
     */
    fun card(point: Vec3, pivot: Vec3, head: HeadPose?): PanelPlace {
        val euler = head?.position?.let { facingEuler(it.x, it.y, it.z, pivot) } ?: Triple(0f, 0f, 0f)
        val yaw = Math.toRadians(euler.second.toDouble())
        val front = Vec3(sin(yaw).toFloat(), 0f, cos(yaw).toFloat())
        return PanelPlace(point + front * CARD_FORWARD_METERS, euler, scale = 1f)
    }

    private fun usualPlaces(layout: CockpitLayout): Map<CockpitPanelId, PanelPlace> {
        val moved = layout.pivot - Vec3(
            SceneSurfaceCatalog.FLOATING_PIVOT_X,
            SceneSurfaceCatalog.FLOATING_PIVOT_Y,
            SceneSurfaceCatalog.FLOATING_PIVOT_Z
        )
        fun place(panel: CockpitPanelId, x: Float, y: Float, scale: Float) =
            panel to PanelPlace(Vec3(x, y, -1.48f) + moved, defaultEuler(panel), scale)
        val centered = mapOf(
            place(CockpitPanelId.HEADER, -0.02f, 2.05f, scale = 1.50f),
            place(CockpitPanelId.VERDICT, -0.02f, 1.84f, scale = 1.15f),
            place(CockpitPanelId.ONBOARDING, -0.02f, 1.85f, scale = 1.45f),
            place(CockpitPanelId.SIGN_OFF, -0.02f, 1.88f, scale = 1.45f)
        )
        return centered + if (layout.seated) {
            mapOf(
                place(CockpitPanelId.INSPECTOR, -0.80f, 1.43f, scale = 1.55f),
                place(CockpitPanelId.COPILOT, 0.68f, 1.43f, scale = 1.45f),
                place(CockpitPanelId.GAZE_BAR, -0.02f, 1.10f, scale = 1.60f)
            )
        } else {
            mapOf(
                place(CockpitPanelId.INSPECTOR, -0.64f, 1.43f, scale = 1.44f),
                place(CockpitPanelId.COPILOT, 0.46f, 1.39f, scale = 1.45f),
                // The bar sits below the bottom row of the copilot panel and the foot of the module.
                place(CockpitPanelId.GAZE_BAR, -0.02f, 0.86f, scale = 1.60f)
            )
        }
    }

    /**
     * Whether the banner and the two side panels are drawn. They can only be put away while the module sits on a
     * table: the chip that brings them back exists only there, so a floating or lost table shows them again.
     */
    fun sidePanelsShown(asked: Boolean, seated: Boolean): Boolean = asked || !seated

    fun defaultEuler(panel: CockpitPanelId): Triple<Float, Float, Float> = when (panel) {
        CockpitPanelId.HEADER -> Triple(8f, 0f, 0f)
        CockpitPanelId.VERDICT -> Triple(4f, 0f, 0f)
        CockpitPanelId.ONBOARDING -> Triple(7f, 0f, 0f)
        CockpitPanelId.SIGN_OFF -> Triple(6f, 0f, 0f)
        CockpitPanelId.GAZE_BAR -> Triple(-8f, 0f, 0f)
        CockpitPanelId.INSPECTOR -> Triple(0f, 18f, 0f)
        CockpitPanelId.COPILOT -> Triple(0f, -18f, 0f)
    }
}
