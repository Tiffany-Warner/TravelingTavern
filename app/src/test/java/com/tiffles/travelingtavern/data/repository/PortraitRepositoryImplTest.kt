package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.media.SmallPictures
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.domain.model.appearance.pictureTint
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortraitRepositoryImplTest {

    /** Each address has one color; [MARK] and its copies have stripes. */
    private class Pictures(val colors: MutableMap<String, (Int) -> Int>) : SmallPictures {
        val asked = mutableListOf<String>()
        override suspend fun colorsOf(url: String, width: Int, height: Int): IntArray? {
            asked += url
            return colors[url]?.let { color -> IntArray(width * height, color) }
        }
    }

    private val stripes = { at: Int -> if (at % 2 == 0) 0xFF404040.toInt() else 0xFFC0C0C0.toInt() }
    private val pictures = Pictures(mutableMapOf(MARK to stripes))
    private val repository = PortraitRepositoryImpl(pictures)

    @Test
    fun `the tint comes from the average color`() = runTest {
        pictures.colors[IVY] = { at -> if (at % 2 == 0) 0xFFFF0000.toInt() else 0xFF640000.toInt() }
        assertEquals(pictureTint(Rgb(177, 0, 0)), repository.tint(IVY))
        assertEquals("the question mark isn't needed for it", listOf(IVY), pictures.asked)
    }

    @Test
    fun `SillyTavern's question mark is recognized as no portrait, even with slightly different colors`() = runTest {
        pictures.colors[IVY] = { at -> stripes(at) + 0x030303 }
        assertEquals(true, repository.isPlaceholder(IVY))
    }

    @Test
    fun `a real portrait with the same average color as the question mark is still a portrait`() = runTest {
        pictures.colors[IVY] = { 0xFF808080.toInt() }
        assertEquals(false, repository.isPlaceholder(IVY))
    }

    @Test
    fun `a portrait's color is worked out once, and tried again when the picture couldn't be loaded`() = runTest {
        assertNull(repository.tint(IVY))
        pictures.colors[IVY] = { 0xFF336699.toInt() }
        val tint = repository.tint(IVY)
        pictures.asked.clear()
        assertEquals(tint, repository.tint(IVY))
        assertEquals(emptyList<String>(), pictures.asked)
    }

    @Test
    fun `when the question mark can't be loaded, whether a portrait is one stays unknown`() = runTest {
        pictures.colors[IVY] = stripes
        pictures.colors.remove(MARK)
        assertNull(repository.isPlaceholder(IVY))
        pictures.colors[MARK] = stripes
        assertEquals(true, repository.isPlaceholder(IVY))
    }

    private companion object {
        const val IVY = "http://192.0.2.1:8000/characters/Ivy.png?t=1"
        const val MARK = "http://192.0.2.1:8000/img/ai4.png"
    }
}
