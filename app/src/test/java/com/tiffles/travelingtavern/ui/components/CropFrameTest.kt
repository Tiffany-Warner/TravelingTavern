package com.tiffles.travelingtavern.ui.components

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import org.junit.Assert.assertEquals
import org.junit.Test

class CropFrameTest {

    private val frameAspect = 4f / 3f
    private val tall = 3f / 4f

    private fun assertCrop(expected: PhotoCrop, actual: PhotoCrop) {
        assertEquals(expected.left, actual.left, DELTA)
        assertEquals(expected.top, actual.top, DELTA)
        assertEquals(expected.right, actual.right, DELTA)
        assertEquals(expected.bottom, actual.bottom, DELTA)
    }

    @Test
    fun `a 4 by 3 picture at the start keeps all of it`() {
        assertCrop(PhotoCrop.Full, CropFrame().crop(4f / 3f, frameAspect))
    }

    @Test
    fun `a tall picture at the start keeps a centered 4 by 3 band`() {
        // Visible height: (3/4) / (4/3) = 0.5625 of the picture.
        assertCrop(PhotoCrop(0f, 0.21875f, 1f, 0.78125f), CropFrame().crop(tall, frameAspect))
    }

    @Test
    fun `dragging down shows the top, and stops at the picture's edge`() {
        val frame = CropFrame().moved(dx = 0f, dy = 10_000f, frameWidth = 400f, imageAspect = tall, frameAspect = frameAspect)

        assertCrop(PhotoCrop(0f, 0f, 1f, 0.5625f), frame.crop(tall, frameAspect))
    }

    @Test
    fun `a drag moves the picture by the same distance on screen`() {
        // Frame 400 x 300 px shows 0.5625 of the picture's height: 300 px = 0.5625.
        val frame = CropFrame().moved(dx = 0f, dy = -30f, frameWidth = 400f, imageAspect = tall, frameAspect = frameAspect)

        assertEquals(0.5f + 30f * 0.5625f / 300f, frame.centerY, DELTA)
    }

    @Test
    fun `zooming in keeps a smaller part around the same center`() {
        val frame = CropFrame().zoomed(2f, 4f / 3f, frameAspect)

        assertCrop(PhotoCrop(0.25f, 0.25f, 0.75f, 0.75f), frame.crop(4f / 3f, frameAspect))
    }

    @Test
    fun `zoom stays between 1 and the maximum`() {
        assertEquals(1f, CropFrame().zoomed(0.2f, tall, frameAspect).zoom, DELTA)
        assertEquals(CropFrame.MAX_ZOOM, CropFrame().zoomed(100f, tall, frameAspect).zoom, DELTA)
    }

    @Test
    fun `zooming out near an edge pulls the frame back inside the picture`() {
        val zoomedIn = CropFrame(zoom = 4f, centerX = 0.9f, centerY = 0.9f)

        val crop = zoomedIn.zoomed(0.25f, 4f / 3f, frameAspect).crop(4f / 3f, frameAspect)

        assertCrop(PhotoCrop.Full, crop)
    }

    private companion object {
        const val DELTA = 1e-4f
    }
}
