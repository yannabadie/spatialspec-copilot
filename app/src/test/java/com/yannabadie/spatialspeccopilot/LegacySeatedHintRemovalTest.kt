package com.yannabadie.spatialspeccopilot

import org.junit.Assert.assertThrows
import org.junit.Test

class LegacySeatedHintRemovalTest {
    @Test
    fun deletedSeatedHintCardAndPolicyAreNoLongerPresent() {
        assertThrows(ClassNotFoundException::class.java) {
            Class.forName("com.yannabadie.spatialspeccopilot.content.SeatedHintCardKt")
        }
        assertThrows(ClassNotFoundException::class.java) {
            Class.forName("com.yannabadie.spatialspeccopilot.model.SeatedViewHintPolicy")
        }
    }
}
