package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Hysteresis state for the active gaze guide shown after the assembly is seated. A new seating starts from a new state. */
data class LookDownGuideState(
    val visible: Boolean = false,
    val horizontalSinceMs: Long? = null,
    val tableSeen: Boolean = false
)

/** Placement and orientation (degrees, PICO Spatial Euler order) of the gaze-anchored guide panel. */
data class LookDownGuidePose(
    val center: Vec3,
    val yawDegrees: Float,
    val pitchDegrees: Float
)

/**
 * Pure rule for the non-blocking "Look down at your table" guide.
 *
 * The guide is only eligible after the assembly is seated on a detected surface, in front of the person. It appears
 * after the gaze stays above -15° (too horizontal) for one second, then hides as soon as the
 * pitch reaches -22° (hysteresis band -15°..-22° prevents flicker). The viewer has then seen the
 * table: the guide does not come back until the model is seated again. The panel is anchored
 * 1.2 m along the gaze, rotated 12° below the gaze axis, and faces the viewer.
 */
object LookDownGuidePolicy {
    const val SHOW_ABOVE_PITCH_DEGREES: Float = -15f
    const val HIDE_AT_OR_BELOW_PITCH_DEGREES: Float = -22f
    const val HORIZONTAL_DWELL_MS: Long = 1000L
    const val PANEL_DISTANCE_METERS: Float = 1.2f
    const val PANEL_DROP_ANGLE_DEGREES: Float = 12f
    const val PANEL_WIDTH_DP: Float = 420f
    const val PANEL_HEIGHT_DP: Float = 84f
    const val PANEL_SCALE: Float = 1f
    const val GUIDE_TEXT: String = "Look down at your table"
    /** Table centre below this downward angle is considered below the horizontal view. */
    const val TABLE_BELOW_VIEW_DOWN_ANGLE_DEGREES: Float = 32f
    const val MIN_HORIZONTAL_DISTANCE_M: Float = 0.05f
    private const val IN_FRONT_COSINE: Float = 0.5f

    fun downAngleDegrees(
        eyeHeightMeters: Float,
        tableTopY: Float,
        viewerXMeters: Float,
        viewerZMeters: Float,
        tableCenterXMeters: Float,
        tableCenterZMeters: Float
    ): Float {
        val horizontalDistance = hypot(
            (tableCenterXMeters - viewerXMeters).toDouble(),
            (tableCenterZMeters - viewerZMeters).toDouble()
        ).coerceAtLeast(MIN_HORIZONTAL_DISTANCE_M.toDouble())
        val eyeAboveTable = (eyeHeightMeters - tableTopY).coerceAtLeast(0f)
        return Math.toDegrees(
            atan2(eyeAboveTable.toDouble(), horizontalDistance)
        ).toFloat()
    }

    /** The guide for this head: the model is seated, on a table that is below the view and in front of the person. */
    fun next(
        current: LookDownGuideState,
        nowMs: Long,
        state: SpatialSpecState,
        head: HeadPose,
        poseAvailable: Boolean,
        pitchDegrees: Float
    ): LookDownGuideState {
        val table = state.detectedSurface
        val below = downAngleDegrees(
            eyeHeightMeters = head.position.y,
            tableTopY = table.elevationYMeters,
            viewerXMeters = head.position.x,
            viewerZMeters = head.position.z,
            tableCenterXMeters = table.centerXMeters,
            tableCenterZMeters = table.centerZMeters
        ) > TABLE_BELOW_VIEW_DOWN_ANGLE_DEGREES
        return update(
            current = current,
            nowMs = nowMs,
            isSeated = state.isSurfaceLocked && below && isInFront(head, table),
            isSurfaceDetected = table.isDetected,
            poseAvailable = poseAvailable,
            pitchDegrees = pitchDegrees
        )
    }

    /** Within 60° of where the head points: further round, looking down shows the floor. Over the table, every look down is a look at it. */
    private fun isInFront(head: HeadPose, table: DetectedHorizontalSurface): Boolean {
        val dx = table.centerXMeters - head.position.x
        val dz = table.centerZMeters - head.position.z
        if (abs(dx) <= table.widthMeters / 2f && abs(dz) <= table.depthMeters / 2f) return true
        return head.forward.x * dx + head.forward.z * dz > IN_FRONT_COSINE * hypot(head.forward.x, head.forward.z) * hypot(dx, dz)
    }

    fun update(
        current: LookDownGuideState,
        nowMs: Long,
        isSeated: Boolean,
        isSurfaceDetected: Boolean,
        poseAvailable: Boolean,
        pitchDegrees: Float,
        dwellMs: Long = HORIZONTAL_DWELL_MS
    ): LookDownGuideState {
        if (!isSeated || !isSurfaceDetected || !poseAvailable || !pitchDegrees.isFinite()) {
            return LookDownGuideState(tableSeen = current.tableSeen)
        }
        if (current.tableSeen || pitchDegrees <= HIDE_AT_OR_BELOW_PITCH_DEGREES) {
            return LookDownGuideState(tableSeen = true)
        }
        if (current.visible) return current
        if (pitchDegrees <= SHOW_ABOVE_PITCH_DEGREES) {
            return LookDownGuideState()
        }
        val horizontalSince = current.horizontalSinceMs ?: nowMs
        return if (nowMs - horizontalSince >= dwellMs) {
            LookDownGuideState(visible = true, horizontalSinceMs = horizontalSince)
        } else {
            LookDownGuideState(visible = false, horizontalSinceMs = horizontalSince)
        }
    }

    /** Pitch in degrees: 0 = horizontal, negative = looking down, positive = looking up. */
    fun pitchDegreesFromForward(forward: Vec3): Float {
        val length = sqrt(forward.x * forward.x + forward.y * forward.y + forward.z * forward.z)
        if (!length.isFinite() || length <= 1e-4f) return Float.NaN
        val sinPitch = (forward.y / length).coerceIn(-1f, 1f)
        return Math.toDegrees(asin(sinPitch.toDouble())).toFloat()
    }

    /**
     * Places the panel 1.2 m from [eye] along the gaze direction rotated 12° downward around
     * the viewer's horizontal right axis, then orients it to face [eye].
     */
    fun panelPose(eye: Vec3, forward: Vec3): LookDownGuidePose? {
        val length = sqrt(forward.x * forward.x + forward.y * forward.y + forward.z * forward.z)
        if (!length.isFinite() || length <= 1e-4f) return null
        val fx = forward.x / length
        val fy = forward.y / length
        val fz = forward.z / length
        val horizontalLength = hypot(fx, fz)
        val rX: Float
        val rZ: Float
        if (horizontalLength <= 1e-4f) {
            rX = 1f
            rZ = 0f
        } else {
            rX = -fz / horizontalLength
            rZ = fx / horizontalLength
        }
        // Up vector of an upright gaze frame: cross(right, forward).
        val uX = -rZ * fy
        val uY = rZ * fx - rX * fz
        val uZ = rX * fy
        val dropRad = Math.toRadians(PANEL_DROP_ANGLE_DEGREES.toDouble())
        val cosDrop = cos(dropRad).toFloat()
        val sinDrop = sin(dropRad).toFloat()
        val dirX = fx * cosDrop - uX * sinDrop
        val dirY = fy * cosDrop - uY * sinDrop
        val dirZ = fz * cosDrop - uZ * sinDrop
        val center = Vec3(
            eye.x + dirX * PANEL_DISTANCE_METERS,
            eye.y + dirY * PANEL_DISTANCE_METERS,
            eye.z + dirZ * PANEL_DISTANCE_METERS
        )
        val tx = eye.x - center.x
        val ty = eye.y - center.y
        val tz = eye.z - center.z
        val horiz = hypot(tx, tz).coerceAtLeast(0.01f)
        val yaw = Math.toDegrees(atan2(tx.toDouble(), tz.toDouble())).toFloat()
        val pitch = Math.toDegrees(atan2(-ty.toDouble(), horiz.toDouble())).toFloat()
        return LookDownGuidePose(center = center, yawDegrees = yaw, pitchDegrees = pitch)
    }
}
