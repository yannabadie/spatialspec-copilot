package com.yannabadie.spatialspeccopilot.scene

import com.yannabadie.spatialspeccopilot.model.HeadPose
import com.yannabadie.spatialspeccopilot.model.Vec3

/**
 * Last real HMD pose converted into SpatialView content coordinates. Used by the surface
 * probe/classifier so the 2.5 m table-range rule starts from the user's eyes, not from the
 * stage origin. Falls back to (0, 0) until the first HMD sample arrives.
 *
 * It holds every sample, and it is not Compose state: what follows the head reads it here, so that a moving head
 * draws nothing else again.
 */
class ViewerPoseTracker {
    @Volatile
    var contentXMeters: Float = 0f
    @Volatile
    var contentYMeters: Float = 1.64f
    @Volatile
    var contentZMeters: Float = 0f
    /** Where the eyes look. A sample without a usable rotation keeps the last one. */
    @Volatile
    var forward: Vec3 = Vec3(0f, 0f, -1f)
    /** Degrees below (negative) or above the horizon, NaN while the headset gives no usable rotation. */
    @Volatile
    var pitchDegrees: Float = Float.NaN
    @Volatile
    var poseAvailable: Boolean = false

    /** The head of the last sample. It stays there while the pose is lost: [poseAvailable] tells. */
    val head: HeadPose
        get() = HeadPose(Vec3(contentXMeters, contentYMeters, contentZMeters), forward)
}
