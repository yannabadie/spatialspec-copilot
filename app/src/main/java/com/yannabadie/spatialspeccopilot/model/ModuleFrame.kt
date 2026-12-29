package com.yannabadie.spatialspeccopilot.model

import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Where a point of the module stands in the room. The headset tilts a node before it turns it, as measured on a capture of the start, where the
 * module does both: `EulerAngles(pitch, yaw, 0)` turns around the vertical of the room.
 */
data class ModuleFrame(val pivot: Vec3, val yawDeg: Float, val pitchDeg: Float, val scale: Float) {
    fun toRoom(local: Vec3): Vec3 {
        val yaw = Math.toRadians(yawDeg.toDouble())
        val pitch = Math.toRadians(pitchDeg.toDouble())
        val (x, y, z) = local * scale
        val tiltedY = y * cos(pitch).toFloat() - z * sin(pitch).toFloat()
        val tiltedZ = y * sin(pitch).toFloat() + z * cos(pitch).toFloat()
        return pivot + Vec3(
            x * cos(yaw).toFloat() + tiltedZ * sin(yaw).toFloat(),
            tiltedY,
            -x * sin(yaw).toFloat() + tiltedZ * cos(yaw).toFloat()
        )
    }

    companion object {
        fun of(state: SpatialSpecState): ModuleFrame = ModuleFrame(
            pivot = state.effectivePivotMeters,
            yawDeg = state.turntableYawDeg,
            pitchDeg = state.turntablePitchDeg,
            scale = SceneSurfaceCatalog.clampScale(state.assemblyScale)
        )

        /** Pitch, yaw and roll that lay the long z axis of a bar along [way]. */
        fun eulerAlong(way: Vec3): Triple<Float, Float, Float> = Triple(
            Math.toDegrees(atan2(-way.y.toDouble(), hypot(way.x, way.z).toDouble())).toFloat(),
            Math.toDegrees(atan2(way.x.toDouble(), way.z.toDouble())).toFloat(),
            0f
        )
    }
}
