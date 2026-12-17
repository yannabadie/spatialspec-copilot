package com.yannabadie.spatialspeccopilot.scene

/**
 * Last real HMD pose converted into SpatialView content coordinates. Used by the surface
 * probe/classifier so the 2.5 m table-range rule starts from the user's eyes, not from the
 * stage origin. Falls back to (0, 0) until the first HMD sample arrives.
 */
class ViewerPoseTracker {
    @Volatile
    var contentXMeters: Float = 0f
    @Volatile
    var contentYMeters: Float = 1.64f
    @Volatile
    var contentZMeters: Float = 0f
    @Volatile
    var poseAvailable: Boolean = false
}
