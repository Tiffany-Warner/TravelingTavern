package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.pictures.PhotoStore
import com.tiffles.travelingtavern.data.remote.PictureDownloader
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class PhonePictureRepositoryImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val logged = mutableListOf<String>()
    private var download: (File) -> Unit = { it.writeText("picture") }
    private var phoneRefuses = false
    private val photos = mutableListOf<Pair<String, String>>()
    private val clipboard = mutableListOf<File>()

    private val downloader = object : PictureDownloader {
        override suspend fun download(path: String, file: File) = this@PhonePictureRepositoryImplTest.download(file)
    }
    private val store = object : PhotoStore {
        override suspend fun add(file: File, name: String) {
            if (phoneRefuses) throw SecurityException("no")
            photos += name to file.readText()
        }

        override suspend fun putOnClipboard(file: File) {
            if (phoneRefuses) throw SecurityException("no")
            clipboard += file
        }
    }
    private val repository by lazy { PhonePictureRepositoryImpl(downloader, store, folder.root) }

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } answers { logged += secondArg<String>(); 0 }
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun leftOver() = folder.root.walk().filter { it.isFile }.map { it.name }.toList()

    @Test
    fun `a saved picture is with the photos under its own name, and nothing is left in the app`() = runTest {
        assertTrue(repository.savePhoto("/user/images/Theo/tt-picture-1.jpg"))
        assertEquals(listOf("tt-picture-1.jpg" to "picture"), photos)
        assertEquals(emptyList<String>(), leftOver())
    }

    @Test
    fun `a picture that doesn't arrive or isn't taken is not saved, and its path is not logged`() = runTest {
        download = {
            it.writeText("half")
            throw IOException("/user/images/Theo/tt-picture-1.jpg")
        }
        assertFalse(repository.savePhoto("/user/images/Theo/tt-picture-1.jpg"))
        download = { it.writeText("picture") }
        phoneRefuses = true
        assertFalse(repository.savePhoto("/user/images/Theo/tt-picture-1.jpg"))
        assertEquals(emptyList<Pair<String, String>>(), photos)
        assertEquals(emptyList<String>(), leftOver())
        assertEquals(2, logged.size)
        assertFalse(logged.any { "Theo" in it || "tt-picture" in it })
    }

    @Test
    fun `a copied picture replaces the one before`() = runTest {
        assertTrue(repository.copy("/user/images/Theo/tt-picture-1.jpg"))
        assertTrue(repository.copy("/user/images/Theo/tt-picture-2.jpg"))
        assertEquals(listOf("tt-picture-1.jpg", "tt-picture-2.jpg"), clipboard.map { it.name })
        assertEquals(PhotoStore.CLIPBOARD_FOLDER, clipboard.last().parentFile?.name)
        assertEquals(listOf("tt-picture-2.jpg"), leftOver())
    }

    @Test
    fun `a copy that fails leaves the one before on the clipboard`() = runTest {
        repository.copy("/user/images/Theo/tt-picture-1.jpg")
        download = { throw IOException() }
        assertFalse(repository.copy("/user/images/Theo/tt-picture-2.jpg"))
        assertEquals(listOf("tt-picture-1.jpg"), leftOver())
    }
}
