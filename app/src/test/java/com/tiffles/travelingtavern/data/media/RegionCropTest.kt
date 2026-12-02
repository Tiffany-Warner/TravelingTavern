package com.tiffles.travelingtavern.data.media

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionCropTest {

    @Test
    fun `a whole large picture is scaled so its long edge is 1024`() {
        assertEquals(RegionCrop(1024, 768, 0, 0, 1024, 768), RegionCrop.of(4000, 3000, PhotoCrop.Full, 1024))
    }

    @Test
    fun `a 4 by 3 part of a tall picture keeps that part, its long edge 1024`() {
        val region = RegionCrop.of(3000, 4000, PhotoCrop(left = 0f, top = 0.2f, right = 1f, bottom = 0.7625f), 1024)

        assertEquals(RegionCrop(1024, 1365, 0, 273, 1024, 1041), region)
    }

    @Test
    fun `a small part is kept at its own size, never enlarged`() {
        val region = RegionCrop.of(4000, 3000, PhotoCrop(left = 0.5f, top = 0.5f, right = 0.6f, bottom = 0.6f), 1024)

        assertEquals(RegionCrop(4000, 3000, 2000, 1500, 2400, 1800), region)
    }

    @Test
    fun `a small picture is not enlarged`() {
        assertEquals(RegionCrop(800, 600, 0, 0, 800, 600), RegionCrop.of(800, 600, PhotoCrop.Full, 1024))
    }

    @Test
    fun `a tiny part never rounds to an empty or out-of-bounds rectangle`() {
        val region = RegionCrop.of(3, 3, PhotoCrop(left = 0.99f, top = 0.99f, right = 1f, bottom = 1f), 1024)

        assertTrue(region.left < region.right && region.right <= region.scaledWidth)
        assertTrue(region.top < region.bottom && region.bottom <= region.scaledHeight)
    }
}
