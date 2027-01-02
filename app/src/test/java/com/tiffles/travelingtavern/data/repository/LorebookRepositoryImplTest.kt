package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.media.PictureEncoder
import com.tiffles.travelingtavern.data.media.PictureShape
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.FakeLastingSaves
import com.tiffles.travelingtavern.domain.entry
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.lorebooks.ChatLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.DeletableLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookUse
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LorebookRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val encoded = mutableListOf<Pair<String, PictureShape>>()
    private var encodedPhoto: String? = "data:image/jpeg;base64,AAAA"
    private val pictures = PictureEncoder { uri, shape -> encoded += uri to shape; encodedPhoto }
    private val holder: WebViewHolder = mockk(relaxed = true)
    private val repository = LorebookRepositoryImpl(bridge, client, holder, pictures, FakeLastingSaves())

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    /** Delivers [json]; true, as a sent command returns. */
    private fun answer(json: String): Boolean {
        bridge.onRawMessage(json)
        return true
    }

    private fun failureOf(result: Result<*>) = (result.exceptionOrNull() as LorebookException).failure

    private val crop = PhotoCrop(left = 0.1f, top = 0f, right = 0.9f, bottom = 0.8f)

    @Test
    fun `entries come from the answer with the same request ID`() = runTest {
        coEvery { client.requestLorebook(any(), "Eldoria") } coAnswers {
            val id = firstArg<String>()
            answer("""{"v":1,"type":"lorebookEntries","requestId":"other","name":"Eldoria","entries":[]}""")
            answer("""{"v":1,"type":"lorebookEntries","requestId":"$id","name":"Eldoria","entries":[{"uid":2,"title":"t","keys":["a"],"content":"c","enabled":false}]}""")
        }

        val entries = repository.entries("Eldoria").getOrThrow()

        assertEquals(listOf(entry(uid = 2, title = "t", keywords = listOf("a"), content = "c", enabled = false)), entries)
    }

    @Test
    fun `adding a card's lorebook says whether it is a retry and has 30 seconds`() = runTest {
        coEvery { client.addCardLorebook(any(), "Wren.png", true) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true,"name":"Wren's Lorebook"}""")
        }
        coEvery { client.addCardLorebook(any(), "Wren.png", false) } returns true

        assertTrue(repository.addCardLorebook("Wren.png", again = true).isSuccess)
        val before = currentTime
        assertTrue(repository.addCardLorebook("Wren.png", again = false).isFailure)
        assertEquals(30_000L, currentTime - before)
        repository.stopAddingCardLorebook()
        coVerify(exactly = 1) { client.stopCardLorebook() }
    }

    @Test
    fun `bridge errors map to failures`() = runTest {
        coEvery { client.requestLorebook(any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"notFound"}""")
        }
        coEvery { client.createLorebook(any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"exists"}""")
        }
        coEvery { client.deleteLorebook(any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"failed"}""")
        }

        assertEquals(LorebookFailure.NotFound, failureOf(repository.entries("Gone")))
        assertEquals(LorebookFailure.NameTaken, failureOf(repository.create("Eldoria")))
        assertEquals(LorebookFailure.Failed, failureOf(repository.delete("Eldoria")))
    }

    @Test
    fun `a tie sends the character, the lorebook and the direction, and maps the answer`() = runTest {
        coEvery { client.setCharacterLorebook(any(), "Mara.png", "Eldoria", true) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }
        coEvery { client.setCharacterLorebook(any(), "Gone.png", "Eldoria", false) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"notFound"}""")
        }
        coEvery { client.setCharacterLorebook(any(), "Elias.png", "Eldoria", true) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"failed"}""")
        }

        assertTrue(repository.setCharacterLorebook("Eldoria", "Mara.png", tied = true).isSuccess)
        assertEquals(LorebookFailure.NotFound, failureOf(repository.setCharacterLorebook("Eldoria", "Gone.png", tied = false)))
        assertEquals(LorebookFailure.Failed, failureOf(repository.setCharacterLorebook("Eldoria", "Elias.png", tied = true)))
    }

    @Test
    fun `a Primary untie sends the character and the lorebook, and maps the answer`() = runTest {
        coEvery { client.untiePrimaryLorebook(any(), "Mara.png", "Eldoria") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }
        coEvery { client.untiePrimaryLorebook(any(), "Gone.png", "Eldoria") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"notFound"}""")
        }
        coEvery { client.untiePrimaryLorebook(any(), "Elias.png", "Eldoria") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"failed"}""")
        }

        assertTrue(repository.untiePrimaryLorebook("Eldoria", "Mara.png").isSuccess)
        assertEquals(LorebookFailure.NotFound, failureOf(repository.untiePrimaryLorebook("Eldoria", "Gone.png")))
        assertEquals(LorebookFailure.Failed, failureOf(repository.untiePrimaryLorebook("Eldoria", "Elias.png")))
    }

    @Test
    fun `a chat lorebook read maps the book, the Memory Books flag and a chat that isn't open`() = runTest {
        coEvery { client.requestChatLorebook(any(), "Mara.png", "Mara - 1") } coAnswers {
            answer("""{"v":1,"type":"chatLorebook","requestId":"${firstArg<String>()}","ok":true,"name":"Eldoria","memoryBooks":true}""")
        }
        coEvery { client.requestChatLorebook(any(), "Mara.png", "Mara - 2") } coAnswers {
            answer("""{"v":1,"type":"chatLorebook","requestId":"${firstArg<String>()}","ok":false,"error":"notFound"}""")
        }

        assertEquals(ChatLorebook("Eldoria", memoryBooksSavesHere = true), repository.chatLorebook("Mara.png", "Mara - 1").getOrThrow())
        assertEquals(LorebookFailure.NotFound, failureOf(repository.chatLorebook("Mara.png", "Mara - 2")))
    }

    @Test
    fun `a chat lorebook read that failed is Failed`() = runTest {
        coEvery { client.requestChatLorebook(any(), "Mara.png", "Mara - 1") } coAnswers {
            answer("""{"v":1,"type":"chatLorebook","requestId":"${firstArg<String>()}","ok":false,"error":"failed"}""")
        }

        assertEquals(LorebookFailure.Failed, failureOf(repository.chatLorebook("Mara.png", "Mara - 1")))
    }

    @Test
    fun `a chat's lorebook can be deleted too only when the page says that nothing else uses it`() = runTest {
        val chat = ChatRef("Mara.png", "Mara - 1")
        suspend fun found(fields: String): DeletableLorebook {
            coEvery { client.requestDeletableLorebook(any(), "Mara.png", "Mara - 1") } coAnswers {
                answer("""{"v":1,"type":"deletableLorebook","requestId":"${firstArg<String>()}",$fields}""")
            }
            return repository.deletableLorebook(chat)
        }

        assertEquals(DeletableLorebook.None, found(""""ok":true"""))
        assertEquals(DeletableLorebook.Unused("Harbor", 9, 2), found(""""ok":true,"name":"Harbor","memories":9,"otherEntries":2"""))
        assertEquals(DeletableLorebook.InUse("Harbor", LorebookUse.OtherChat), found(""""ok":true,"name":"Harbor","usedBy":"chat""""))
        assertEquals(DeletableLorebook.Unknown, found(""""ok":true,"name":"Harbor","usedBy":"somethingNew""""))
        assertEquals(DeletableLorebook.Unknown, found(""""ok":false"""))

        coEvery { client.requestDeletableLorebook(any(), any(), any()) } returns true
        assertEquals("no answer in time", DeletableLorebook.Unknown, repository.deletableLorebook(chat))
    }

    @Test
    fun `an unused lorebook is deleted only when the page says so`() = runTest {
        coEvery { client.deleteUnusedLorebook(any(), "Harbor") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }
        coEvery { client.deleteUnusedLorebook(any(), "Shared") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"failed"}""")
        }

        assertTrue(repository.deleteUnused("Harbor").isSuccess)
        assertEquals(LorebookFailure.Failed, failureOf(repository.deleteUnused("Shared")))
    }

    @Test
    fun `a chat lorebook write sends the chat and the book (null removes), and maps busy and loading`() = runTest {
        coEvery { client.setChatLorebook(any(), "Mara.png", "Mara - 1", "Eldoria") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }
        coEvery { client.setChatLorebook(any(), "Mara.png", "Mara - 1", null) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"busy"}""")
        }
        coEvery { client.setChatLorebook(any(), "Mara.png", "Mara - 2", "Eldoria") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"failed"}""")
        }
        coEvery { client.setChatLorebook(any(), "Mara.png", "Mara - 3", "Eldoria") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"loading"}""")
        }

        assertTrue(repository.setChatLorebook("Mara.png", "Mara - 1", "Eldoria").isSuccess)
        assertEquals(LorebookFailure.Busy, failureOf(repository.setChatLorebook("Mara.png", "Mara - 1", null)))
        assertEquals(LorebookFailure.Failed, failureOf(repository.setChatLorebook("Mara.png", "Mara - 2", "Eldoria")))
        assertEquals(LorebookFailure.ChatLoading, failureOf(repository.setChatLorebook("Mara.png", "Mara - 3", "Eldoria")))
    }

    @Test
    fun `create returns the saved name`() = runTest {
        coEvery { client.createLorebook(any(), "Kingdoms/North") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true,"name":"KingdomsNorth"}""")
        }

        assertEquals("KingdomsNorth", repository.create("Kingdoms/North").getOrThrow())
    }

    @Test
    fun `a picture is sent as stored, and removing sends null`() = runTest {
        coEvery { client.setLorebookPicture(any(), any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }

        assertTrue(repository.setPicture("Eldoria", LorebookPicture.Character("Bob.png")).isSuccess)
        assertTrue(repository.setPicture("Eldoria", null).isSuccess)

        coVerify { client.setLorebookPicture(any(), "Eldoria", match { it.toString() == """{"type":"character","avatar":"Bob.png"}""" }) }
        coVerify { client.setLorebookPicture(any(), "Eldoria", JsonNull) }
    }

    @Test
    fun `a picture SillyTavern didn't keep is a failure`() = runTest {
        coEvery { client.setLorebookPicture(any(), any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"failed"}""")
        }

        assertEquals(LorebookFailure.Failed, failureOf(repository.setPicture("Eldoria", null)))
    }

    @Test
    fun `a photo is cropped and shrunk, then uploaded and saved by the bridge`() = runTest {
        coEvery { client.setLorebookPhoto(any(), any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }

        assertTrue(repository.setPhoto("Eldoria", "content://picked/1", crop).isSuccess)

        assertEquals(listOf("content://picked/1" to PictureShape.Region(crop)), encoded)
        coVerify { client.setLorebookPhoto(any(), "Eldoria", "data:image/jpeg;base64,AAAA") }
    }

    @Test
    fun `a photo that can't be read is a failure and nothing is sent`() = runTest {
        encodedPhoto = null

        assertEquals(LorebookFailure.Failed, failureOf(repository.setPhoto("Eldoria", "content://picked/1", crop)))
        coVerify(exactly = 0) { client.setLorebookPhoto(any(), any(), any()) }
    }

    @Test
    fun `a photo for a lorebook deleted elsewhere is NotFound`() = runTest {
        coEvery { client.setLorebookPhoto(any(), any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"notFound"}""")
        }

        assertEquals(LorebookFailure.NotFound, failureOf(repository.setPhoto("Eldoria", "content://picked/1", crop)))
    }

    @Test
    fun `a photo with no answer in time is Failed, after the longer bound`() = runTest {
        coEvery { client.setLorebookPhoto(any(), any(), any()) } returns true
        val result = async { repository.setPhoto("Eldoria", "content://picked/1", crop) }

        advanceTimeBy(LorebookRepositoryImpl.PICTURE_TIMEOUT + 1.milliseconds)
        assertTrue(result.isActive)
        advanceTimeBy(LorebookRepositoryImpl.PHOTO_TIMEOUT)

        assertEquals(LorebookFailure.Failed, failureOf(result.await()))
    }

    @Test
    fun `no answer in time is Failed`() = runTest {
        val result = async { repository.setGlobal("Eldoria", true) }

        advanceTimeBy(LorebookRepositoryImpl.ACTION_TIMEOUT + 1.milliseconds)

        assertEquals(LorebookFailure.Failed, failureOf(result.await()))
    }

    @Test
    fun `a create with no answer in time may have saved (B2)`() = runTest {
        coEvery { client.createLorebook(any(), any()) } returns true
        coEvery { client.saveLorebookEntry(any(), any(), any(), any()) } returns true

        val lorebook = async { repository.create("Eldoria") }
        val newEntry = async { repository.saveEntry("Eldoria", entry(uid = null), loaded = null) }
        val existingEntry = async { repository.saveEntry("Eldoria", entry(uid = 3), loaded = null) }
        advanceTimeBy(LorebookRepositoryImpl.ACTION_TIMEOUT + 1.milliseconds)

        assertEquals(LorebookFailure.MaybeSaved, failureOf(lorebook.await()))
        assertEquals(LorebookFailure.MaybeSaved, failureOf(newEntry.await()))
        assertEquals(LorebookFailure.Failed, failureOf(existingEntry.await()))
    }

    @Test
    fun `a create refused before sending is a plain failure`() = runTest {
        coEvery { client.createLorebook(any(), any()) } returns false
        coEvery { client.saveLorebookEntry(any(), any(), any(), any()) } returns false

        assertEquals(LorebookFailure.Failed, failureOf(repository.create("Eldoria")))
        assertEquals(LorebookFailure.Failed, failureOf(repository.saveEntry("Eldoria", entry(uid = null), loaded = null)))
    }

    @Test
    fun `saving an entry returns its uid and announces the change`() = runTest {
        val changed = mutableListOf<String>()
        backgroundScope.launch { repository.entriesChanged.collect { changed += it } }
        runCurrent()
        coEvery { client.saveLorebookEntry(any(), "Eldoria", any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true,"uid":5}""")
        }

        val uid = repository.saveEntry("Eldoria", entry(uid = null), loaded = null).getOrThrow()
        runCurrent()

        assertEquals(5, uid)
        assertEquals(listOf("Eldoria"), changed)
    }

    @Test
    fun `a clear sends the uids and announces the change only when it worked`() = runTest {
        val changed = mutableListOf<String>()
        backgroundScope.launch { repository.entriesChanged.collect { changed += it } }
        runCurrent()
        coEvery { client.clearLorebookEntries(any(), "Eldoria", listOf(0, 4)) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }
        coEvery { client.clearLorebookEntries(any(), "Kingdoms", any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"failed"}""")
        }

        assertTrue(repository.clearEntries("Eldoria", listOf(0, 4)).isSuccess)
        assertEquals(LorebookFailure.Failed, failureOf(repository.clearEntries("Kingdoms", listOf(1))))
        runCurrent()

        assertEquals(listOf("Eldoria"), changed)
    }

    @Test
    fun `a new entry saved without a uid in the answer returns null, not a made-up uid`() = runTest {
        coEvery { client.saveLorebookEntry(any(), "Eldoria", any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }

        assertEquals(null, repository.saveEntry("Eldoria", entry(uid = null), loaded = null).getOrThrow())
        assertEquals(7, repository.saveEntry("Eldoria", entry(uid = 7), loaded = null).getOrThrow())
    }

    @Test
    fun `turning a lorebook on or off for all chats sends which way`() = runTest {
        coEvery { client.setLorebookGlobal(any(), any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }

        assertTrue(repository.setGlobal("Harbor", enabled = true).isSuccess)
        assertTrue(repository.setGlobal("Docks", enabled = false).isSuccess)

        coVerify(exactly = 1) { client.setLorebookGlobal(any(), "Harbor", true) }
        coVerify(exactly = 1) { client.setLorebookGlobal(any(), "Docks", false) }
    }

    @Test
    fun `deleting an entry says so to whoever shows the lorebook, but only once it is gone`() = runTest {
        var ok = false
        coEvery { client.deleteLorebookEntry(any(), any(), any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":$ok}""")
        }
        val changed = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.entriesChanged.collect { changed += it } }

        assertTrue(repository.deleteEntry("Harbor", uid = 4, loaded = null).isFailure)
        assertEquals(emptyList<String>(), changed)

        ok = true
        assertTrue(repository.deleteEntry("Harbor", uid = 4, loaded = null).isSuccess)
        assertEquals(listOf("Harbor"), changed)
        coVerify(exactly = 2) { client.deleteLorebookEntry(any(), "Harbor", 4, any()) }
    }

    @Test
    fun `a refresh asks the server and ends with the list, or after 15 seconds`() = runTest {
        coEvery { client.requestLorebooks() } coAnswers { answer("""{"v":1,"type":"lorebooks","items":[]}""") }
        repository.refresh()
        assertEquals(0L, currentTime)

        coEvery { client.requestLorebooks() } returns true
        repository.refresh()
        assertEquals(15_000L, currentTime)
        coVerify(exactly = 2) { client.requestLorebooks() }
    }

    @Test
    fun `an entry saved somewhere else meanwhile is Changed, and the page gets the entry as it was loaded`() = runTest {
        val loaded = entry(uid = 3)
        coEvery { client.saveLorebookEntry(any(), "Eldoria", any(), any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"changed"}""")
        }

        assertEquals(LorebookFailure.Changed, failureOf(repository.saveEntry("Eldoria", loaded.copy(content = "New"), loaded)))

        coVerify { client.saveLorebookEntry(any(), "Eldoria", match { it.content == "New" }, match { it.content == loaded.content }) }
    }

    @Test
    fun `a new entry for a page that never got ready is a plain failure, as nothing was sent`() = runTest {
        bridge.onPageStarted()

        assertEquals(LorebookFailure.Failed, failureOf(repository.saveEntry("Eldoria", entry(uid = null), loaded = null)))

        coVerify(exactly = 0) { client.saveLorebookEntry(any(), any(), any(), any()) }
    }
}
