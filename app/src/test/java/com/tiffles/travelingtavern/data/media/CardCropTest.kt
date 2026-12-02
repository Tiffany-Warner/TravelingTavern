package com.tiffles.travelingtavern.data.media

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardCropTest {

    @Test
    fun `a square picture is scaled to cover 512 by 768 and cropped at the sides`() {
        assertEquals(CardCrop(scaledWidth = 768, scaledHeight = 768, left = 128, top = 0), CardCrop.of(1024, 1024))
    }

    @Test
    fun `a tall picture is cropped at the top and bottom`() {
        assertEquals(CardCrop(scaledWidth = 512, scaledHeight = 1536, left = 0, top = 384), CardCrop.of(1000, 3000))
    }

    @Test
    fun `a 2 by 3 picture is only scaled`() {
        assertEquals(CardCrop(scaledWidth = 512, scaledHeight = 768, left = 0, top = 0), CardCrop.of(1024, 1536))
        assertEquals(CardCrop(scaledWidth = 512, scaledHeight = 768, left = 0, top = 0), CardCrop.of(512, 768))
    }

    @Test
    fun `a small picture is scaled up`() {
        assertEquals(CardCrop(scaledWidth = 512, scaledHeight = 768, left = 0, top = 0), CardCrop.of(256, 384))
    }

    @Test
    fun `odd sizes still cover the card and keep the crop inside the picture`() {
        listOf(1001 to 1501, 333 to 777, 4032 to 3024, 1 to 1, 3000 to 7).forEach { (width, height) ->
            val crop = CardCrop.of(width, height)
            assertTrue("$width x $height: $crop", crop.scaledWidth >= CardCrop.WIDTH && crop.scaledHeight >= CardCrop.HEIGHT)
            assertTrue("$width x $height: $crop", crop.left >= 0 && crop.left + CardCrop.WIDTH <= crop.scaledWidth)
            assertTrue("$width x $height: $crop", crop.top >= 0 && crop.top + CardCrop.HEIGHT <= crop.scaledHeight)
        }
    }

    @Test
    fun `a framed 2 by 3 part is cut out and scaled to the card`() {
        // 600 x 900 parts of a 1200 x 1200 picture: top left, then bottom right.
        assertEquals(CardCrop(scaledWidth = 1024, scaledHeight = 1024, left = 0, top = 0), CardCrop.of(1200, 1200, PhotoCrop(0f, 0f, 0.5f, 0.75f)))
        assertEquals(CardCrop(scaledWidth = 1024, scaledHeight = 1024, left = 512, top = 256), CardCrop.of(1200, 1200, PhotoCrop(0.5f, 0.25f, 1f, 1f)))
    }

    @Test
    fun `framed parts at odd sizes still cover the card and stay inside the picture`() {
        val framings = listOf(PhotoCrop(0f, 0f, 0.3f, 0.6f), PhotoCrop(0.7f, 0.4f, 1f, 1f), PhotoCrop(0.2f, 0.1f, 0.8f, 0.95f))
        listOf(1001 to 1501, 333 to 777, 4032 to 3024, 3 to 5).forEach { (width, height) ->
            framings.forEach { framing ->
                val crop = CardCrop.of(width, height, framing)
                assertTrue("$width x $height $framing: $crop", crop.scaledWidth >= CardCrop.WIDTH && crop.scaledHeight >= CardCrop.HEIGHT)
                assertTrue("$width x $height $framing: $crop", crop.left >= 0 && crop.left + CardCrop.WIDTH <= crop.scaledWidth)
                assertTrue("$width x $height $framing: $crop", crop.top >= 0 && crop.top + CardCrop.HEIGHT <= crop.scaledHeight)
            }
        }
    }
}
