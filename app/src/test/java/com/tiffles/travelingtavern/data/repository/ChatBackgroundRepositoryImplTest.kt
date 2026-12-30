package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.media.BackgroundPictures
import com.tiffles.travelingtavern.data.media.UnreadablePicture
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackground
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackgroundResult
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ChatBackgroundRepositoryImplTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private val folder by lazy { File(temp.root, "backgrounds") }
    private var cutFails: IOException? = null

    /** A picture is its address as text; a part of it has the part's left edge behind it. */
    private val pictures = object : BackgroundPictures {
        override suspend fun copy(uri: String, file: File): Float {
            if ("broken" in uri) throw UnreadablePicture()
            file.writeText(uri)
            return 1.5f
        }

        override suspend fun cut(original: File, crop: PhotoCrop, file: File): Float {
            file.writeText("half")
            cutFails?.let { throw it }
            file.writeText("${original.readText()}@${crop.left}")
            return crop.left
        }
    }

    /** A new one each time, as after a restart of the app. */
    private suspend fun repository() = ChatBackgroundRepositoryImpl(folder, pictures, CoroutineScope(Dispatchers.Default)).also {
        it.start()
        it.backgrounds.filterNotNull().first()
    }

    private val crop = PhotoCrop(0.25f, 0f, 0.75f, 1f)
    private val other = PhotoCrop(0.5f, 0f, 1f, 1f)
    private fun text(uri: String) = File(uri.removePrefix("file://")).readText()
    private fun files() = folder.listFiles().orEmpty().map { it.name }.toSet()
    private suspend fun ChatBackgroundRepositoryImpl.of(id: String): ChatBackground? = backgrounds.filterNotNull().first()[id]

    @Test
    fun `a chosen picture and its part come back after a restart`() = runBlocking {
        assertEquals(ChatBackgroundResult.Saved, repository().set("Ivy.png", "content://1", crop))
        val kept = repository().of("Ivy.png")!!
        assertEquals(listOf("content://1@0.25", "content://1"), listOf(text(kept.pictureUri), text(kept.originalUri)))
        assertEquals(crop, kept.crop)
        assertEquals(1.5f, kept.originalAspect)
        assertEquals(0.25f, kept.brightness)
    }

    @Test
    fun `another part is cut from the whole picture, under a new name, and the old part goes`() = runBlocking {
        val repository = repository().apply { set("Ivy.png", "content://1", crop) }
        val before = repository.of("Ivy.png")!!
        assertEquals(ChatBackgroundResult.Saved, repository.recrop("Ivy.png", other))
        val after = repository.of("Ivy.png")!!
        assertEquals(before.originalUri, after.originalUri)
        assertNotEquals(before.pictureUri, after.pictureUri)
        assertEquals("content://1@0.5", text(after.pictureUri))
        assertEquals("measured again", 0.5f, after.brightness)
        assertEquals("the list and two pictures", 3, files().size)
    }

    @Test
    fun `a new picture takes the place of the one before, and leaves other characters alone`() = runBlocking {
        val repository = repository()
        repository.set("Ivy.png", "content://1", crop)
        repository.set("Bob.png", "content://bob", crop)
        repository.set("Ivy.png", "content://2", crop)
        assertEquals("content://2", text(repository.of("Ivy.png")!!.originalUri))
        assertEquals("content://bob", text(repository.of("Bob.png")!!.originalUri))
        assertEquals(5, files().size)
    }

    @Test
    fun `when a picture can't be read or saved the one before stays, and nothing half made is left`() = runBlocking {
        val repository = repository().apply { set("Ivy.png", "content://1", crop) }
        val before = repository.of("Ivy.png")
        val filesBefore = files()
        assertEquals(ChatBackgroundResult.Unreadable, repository.set("Ivy.png", "content://broken", crop))
        cutFails = IOException("full")
        assertEquals(ChatBackgroundResult.NotSaved, repository.set("Ivy.png", "content://2", crop))
        assertEquals(ChatBackgroundResult.NotSaved, repository.recrop("Ivy.png", other))
        assertEquals(before, repository.of("Ivy.png"))
        assertEquals(filesBefore, files())
        assertEquals(before, repository().of("Ivy.png"))
    }

    @Test
    fun `removing deletes both files, only this character's`() = runBlocking {
        val repository = repository()
        repository.set("Ivy.png", "content://1", crop)
        repository.set("Bob.png", "content://bob", crop)
        assertTrue(repository.remove("Ivy.png"))
        assertNull(repository.of("Ivy.png"))
        assertEquals(3, files().size)
        assertTrue("one that has none", repository.remove("Ann.png"))
        assertNull(repository().of("Ivy.png"))
        assertEquals("content://bob", text(repository().of("Bob.png")!!.originalUri))
    }

    @Test
    fun `a file that is gone means no background, and a new one can be chosen`() = runBlocking {
        repository().run {
            set("Ivy.png", "content://1", crop)
            File(of("Ivy.png")!!.pictureUri.removePrefix("file://")).delete()
        }
        val repository = repository()
        assertNull(repository.of("Ivy.png"))
        assertEquals(ChatBackgroundResult.Saved, repository.set("Ivy.png", "content://2", crop))
        assertEquals("content://2", text(repository.of("Ivy.png")!!.originalUri))
    }

    @Test
    fun `a damaged list counts as empty`() = runBlocking {
        folder.mkdirs()
        File(folder, "backgrounds.json").writeText("{\"Ivy")
        assertEquals(emptyMap<String, ChatBackground>(), repository().backgrounds.value)
    }

    @Test
    fun `a list that can't be read now is never written over`() = runBlocking {
        // A folder in the list's place can't be read as a file.
        File(folder, "backgrounds.json/x").mkdirs()
        val repository = ChatBackgroundRepositoryImpl(folder, pictures, CoroutineScope(Dispatchers.Default))
        assertEquals(ChatBackgroundResult.NotSaved, repository.set("Ivy.png", "content://1", crop))
        assertFalse(repository.remove("Ivy.png"))
        assertNull(repository.backgrounds.value)
        assertTrue(File(folder, "backgrounds.json/x").exists())
    }
}
