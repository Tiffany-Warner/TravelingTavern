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
    fun `a copy of SillyTavern's question mark is no portrait, also with slightly other colors`() = runTest {
        pictures.colors[IVY] = { at -> stripes(at) + 0x030303 }
        assertEquals(true, repository.isPlaceholder(IVY))
    }

    @Test
    fun `a portrait of the same average color is one`() = runTest {
        pictures.colors[IVY] = { 0xFF808080.toInt() }
        assertEquals(false, repository.isPlaceholder(IVY))
    }

    @Test
    fun `each portrait's color is looked at once, one that can't be loaded again`() = runTest {
        assertNull(repository.tint(IVY))
        pictures.colors[IVY] = { 0xFF336699.toInt() }
        val tint = repository.tint(IVY)
        pictures.asked.clear()
        assertEquals(tint, repository.tint(IVY))
        assertEquals(emptyList<String>(), pictures.asked)
    }

    @Test
    fun `without the question mark to compare with, nobody knows whether it is one`() = runTest {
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
