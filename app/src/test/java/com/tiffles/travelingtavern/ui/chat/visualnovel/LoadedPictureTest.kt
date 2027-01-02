package com.tiffles.travelingtavern.ui.chat.visualnovel

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class LoadedPictureTest {

    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()

    @Test
    fun `blurring a picture of one color changes nothing`() {
        val red = IntArray(12) { 0xFFAA1005.toInt() }
        assertArrayEquals(red, averaged(red, 4, 3))
    }

    @Test
    fun `blurring spreads a bright spot to its direct neighbors only`() {
        val spot = IntArray(25) { if (it == 12) white else black }
        val blurred = averaged(spot, 5, 5)
        val gray = 0xFF1C1C1C.toInt()
        listOf(6, 7, 8, 11, 12, 13, 16, 17, 18).forEach { assertEquals("$it", gray, blurred[it]) }
        listOf(0, 4, 20, 24, 10).forEach { assertEquals("$it", black, blurred[it]) }
    }
}
