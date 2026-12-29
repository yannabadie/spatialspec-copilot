package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.wholeRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WholeRequestTest {
    @Test
    fun aRequestThatFitsInTheFieldIsNotRepeated() {
        assertNull(wholeRequest(""))
        assertNull(wholeRequest("   "))
        assertNull(wholeRequest("Slice Y 60% on LiDAR"))
        assertNull(wholeRequest("x".repeat(34)))
    }

    @Test
    fun aLongerRequestIsWrittenOutWordForWord() {
        val request = "Our wide-angle LiDAR needs at least 110 mm of vertical clearance above the avionics bay."
        assertEquals("“$request”", wholeRequest("  $request "))
        assertEquals("“${"x".repeat(35)}”", wholeRequest("x".repeat(35)))
        assertEquals("“${"x".repeat(27)}”", wholeRequest("x".repeat(27), visible = 26))
    }
}
