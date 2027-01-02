package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CreatedCharacter
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.characters.ReminderFrom
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class UnsavedCharacterRepositoryImplTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private val folder by lazy { File(temp.root, "unsaved") }
    private val opened = mutableListOf<String>()
    private var pictures = mapOf("content://1" to byteArrayOf(1, 2, 3), "content://2" to byteArrayOf(4))

    /** A new one each time, as after a restart of the app. */
    private fun repository() = UnsavedCharacterRepositoryImpl(folder, CoroutineScope(SupervisorJob() + Dispatchers.Default)) { uri ->
        opened += uri
        (pictures[uri] ?: throw IOException("gone")).inputStream()
    }

    private val full = CharacterCard(
        name = "Ash ", description = "He said \"hi\" \\ \n{{char}} 🍞", firstMessage = "f", scenario = "s", personality = "p", reminder = "r",
        reminderDepth = "", reminderFrom = ReminderFrom.Character, startInstructions = "si", endInstructions = "ei", notes = "n", tags = "t",
        madeBy = "m", version = "v", exampleChats = listOf("e1", ""), otherGreetings = listOf("g1", "", "g2")
    )
    private val crop = PhotoCrop(0.1f, 0f, 0.9f, 0.8f)

    private fun NewCharacter.pictureBytes() = File(pictureUri!!.removePrefix("file://")).readBytes().toList()

    @Test
    fun `everything typed and a copy of the picture come back after a restart`() = runBlocking {
        repository().run { keep(NewCharacter(full, "content://1", crop, idea = "A \"baker\"")); read() }

        val kept = repository().read()!!
        assertEquals(full, kept.card)
        assertEquals("A \"baker\"", kept.idea)
        assertEquals(crop, kept.pictureCrop)
        assertEquals(listOf<Byte>(1, 2, 3), kept.pictureBytes())
    }

    @Test
    fun `the picture is copied once, and continuing the character keeps that copy`() = runBlocking {
        val first = repository()
        first.keep(NewCharacter(full, "content://1", crop))
        first.keep(NewCharacter(full.copy(name = "Ashley"), "content://1", crop))
        first.read()
        assertEquals(listOf("content://1"), opened)

        val again = repository()
        val continued = again.read()!!
        again.keep(continued.copy(card = full.copy(name = "Bea")))
        assertEquals("Bea", again.read()!!.card.name)
        assertEquals(listOf<Byte>(1, 2, 3), again.read()!!.pictureBytes())
        assertEquals(listOf("content://1"), opened)
    }

    @Test
    fun `another picture replaces the copy, and dropping it leaves only the text`() = runBlocking {
        val repository = repository()
        repository.keep(NewCharacter(full, "content://1", crop))
        repository.keep(NewCharacter(full, "content://2", crop))
        assertEquals(listOf<Byte>(4), repository.read()!!.pictureBytes())
        assertEquals(2, folder.list()!!.size)

        repository.keep(NewCharacter(full))
        assertNull(repository.read()!!.pictureUri)
        assertEquals(1, folder.list()!!.size)
    }

    @Test
    fun `a picture that can't be read doesn't cost the text`() = runBlocking {
        val repository = repository()
        repository.keep(NewCharacter(full, "content://gone", crop))
        assertEquals(NewCharacter(full), repository.read())
    }

    @Test
    fun `a blank form and a delete remove the stored character, in the order they were asked for`() = runBlocking {
        val repository = repository()
        repository.keep(NewCharacter(full))
        repository.keep(NewCharacter(CharacterCard(name = " ", exampleChats = listOf("{{user}}: \n{{char}}: "))))
        assertNull(repository.read())
        repository.keep(NewCharacter(full))
        repository.delete()
        assertNull(repository.read())
        assertFalse(folder.exists())
        repository.delete()
        repository.keep(NewCharacter(full))
        assertEquals(full, repository.read()!!.card)
    }

    @Test
    fun `a character isn't offered while it is being saved, and is kept when the save fails`() = runBlocking {
        val repository = repository()
        val failed = repository.whileSaving(NewCharacter(full, "content://1", crop)) {
            assertNull(repository.read())
            repository.keep(NewCharacter(CharacterCard()))
            repository.delete()
            Result.failure(IOException("no"))
        }
        assertTrue(failed.isFailure)
        val kept = repository.read()!!
        assertEquals(full, kept.card)
        assertEquals(listOf<Byte>(1, 2, 3), kept.pictureBytes())

        val created = CreatedCharacter("Ash.png")
        assertEquals(created, repository.whileSaving(kept) { Result.success(created) }.getOrNull())
        assertNull(repository.read())
        assertFalse(folder.exists())
    }

    @Test
    fun `a restored character that was created without its picture isn't offered again, and its picture stays`() = runBlocking {
        repository().run { keep(NewCharacter(full, "content://1", crop)); read() }
        val repository = repository()
        val continued = repository.read()!!
        repository.whileSaving(continued) { Result.success(CreatedCharacter("Ash.png", isPictureSaved = false)) }
        // In order: the picture is looked at only once the save's own clean-up is over.
        repository.whileSaving(continued) {
            assertEquals(listOf<Byte>(1, 2, 3), continued.pictureBytes())
            Result.success(CreatedCharacter("Ash.png", isPictureSaved = false))
        }
        assertNull(repository.read())
        assertFalse(folder.exists())
    }

    @Test
    fun `a newer unsaved character is kept, whether the save of the first one works or not`() = runBlocking {
        val newer = NewCharacter(CharacterCard(name = "Bea"))
        listOf(Result.success(CreatedCharacter("Ash.png")), Result.failure(IOException("no"))).forEach { answer ->
            val repository = repository()
            repository.whileSaving(NewCharacter(full, "content://1", crop)) {
                repository.keep(newer)
                answer
            }
            assertEquals(newer, repository.read())
        }
    }

    @Test
    fun `Android closing the app during a save leaves the character to be offered`() = runBlocking {
        val closed = repository()
        closed.whileSaving(NewCharacter(full)) {
            assertNull(closed.read())
            assertEquals(full, repository().read()?.card)
            Result.success(CreatedCharacter("Ash.png"))
        }
        assertNull(closed.read())
    }

    @Test
    fun `a broken file counts as none and is deleted`() = runBlocking {
        repository().run { keep(NewCharacter(full)); read() }
        val file = folder.listFiles()!!.single()
        file.writeText(file.readText().dropLast(20))

        assertNull(repository().read())
        assertFalse(folder.exists())
    }

    @Test
    fun `a half-written file beside it is ignored`() = runBlocking {
        repository().run { keep(NewCharacter(full)); read() }
        File(folder, "character.json.tmp").writeText("{")
        assertTrue(repository().read()!!.card == full)
    }
}
