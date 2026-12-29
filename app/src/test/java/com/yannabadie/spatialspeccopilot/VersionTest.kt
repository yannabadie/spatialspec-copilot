package com.yannabadie.spatialspeccopilot

import org.junit.Assert.assertEquals
import org.junit.Test

class VersionTest {
    @Test
    fun releaseVersionIs12WithVersionCode3() {
        assertEquals("an installed 1.0 or 1.1 takes it as an update", 3, BuildConfig.VERSION_CODE)
        assertEquals("1.2", BuildConfig.VERSION_NAME)
    }
}
