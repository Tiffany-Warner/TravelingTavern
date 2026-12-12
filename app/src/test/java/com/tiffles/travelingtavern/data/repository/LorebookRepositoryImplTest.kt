package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.media.PictureEncoder
import com.tiffles.travelingtavern.data.media.PictureShape
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.entry
import com.tiffles.travelingtavern.domain.model.lorebooks.ChatLorebook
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
import io.mockk.verify
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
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
    private val repository = LorebookRepositoryImpl(bridge, client, holder, pictures)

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

    private val readyMessage = """{"v":1,"type":"ready"}"""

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
    fun `a chat lorebook write sends the chat and the book (null removes), and maps busy`() = runTest {
        coEvery { client.setChatLorebook(any(), "Mara.png", "Mara - 1", "Eldoria") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }
        coEvery { client.setChatLorebook(any(), "Mara.png", "Mara - 1", null) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"busy"}""")
        }
        coEvery { client.setChatLorebook(any(), "Mara.png", "Mara - 2", "Eldoria") } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":false,"error":"failed"}""")
        }

        assertTrue(repository.setChatLorebook("Mara.png", "Mara - 1", "Eldoria").isSuccess)
        assertEquals(LorebookFailure.Busy, failureOf(repository.setChatLorebook("Mara.png", "Mara - 1", null)))
        assertEquals(LorebookFailure.Failed, failureOf(repository.setChatLorebook("Mara.png", "Mara - 2", "Eldoria")))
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
    fun `reloadPage waits for the new page's ready, not the old page's`() = runTest {
        answer(readyMessage)
        assertTrue("the old page is still ready", bridge.isReady.value)

        val reloaded = async { repository.reloadPage() }
        runCurrent()

        verify(exactly = 1) { holder.retry() }
        assertTrue(reloaded.isActive)

        answer(readyMessage)
        assertTrue(reloaded.await())
    }

    @Test
    fun `reloadPage with no ready page within the bound is false`() = runTest {
        val reloaded = async { repository.reloadPage() }

        advanceTimeBy(LorebookRepositoryImpl.PAGE_READY_TIMEOUT + 1.milliseconds)

        assertEquals(false, reloaded.await())
    }

    @Test
    fun `pageReady emits on every ready, nothing for other messages`() = runTest {
        val seen = mutableListOf<Unit>()
        val job = launch { repository.pageReady.collect { seen += it } }
        runCurrent()

        answer(readyMessage)
        answer("""{"v":1,"type":"lorebooks","items":[]}""")
        answer(readyMessage)
        runCurrent()

        assertEquals(2, seen.size)
        job.cancel()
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
        coEvery { client.saveLorebookEntry(any(), any(), any()) } returns true

        val lorebook = async { repository.create("Eldoria") }
        val newEntry = async { repository.saveEntry("Eldoria", entry(uid = null)) }
        val existingEntry = async { repository.saveEntry("Eldoria", entry(uid = 3)) }
        advanceTimeBy(LorebookRepositoryImpl.ACTION_TIMEOUT + 1.milliseconds)

        assertEquals(LorebookFailure.MaybeSaved, failureOf(lorebook.await()))
        assertEquals(LorebookFailure.MaybeSaved, failureOf(newEntry.await()))
        assertEquals(LorebookFailure.Failed, failureOf(existingEntry.await()))
    }

    @Test
    fun `a create refused before sending is a plain failure`() = runTest {
        coEvery { client.createLorebook(any(), any()) } returns false
        coEvery { client.saveLorebookEntry(any(), any(), any()) } returns false

        assertEquals(LorebookFailure.Failed, failureOf(repository.create("Eldoria")))
        assertEquals(LorebookFailure.Failed, failureOf(repository.saveEntry("Eldoria", entry(uid = null))))
    }

    @Test
    fun `saving an entry returns its uid and announces the change`() = runTest {
        val changed = mutableListOf<String>()
        backgroundScope.launch { repository.entriesChanged.collect { changed += it } }
        runCurrent()
        coEvery { client.saveLorebookEntry(any(), "Eldoria", any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true,"uid":5}""")
        }

        val uid = repository.saveEntry("Eldoria", entry(uid = null)).getOrThrow()
        runCurrent()

        assertEquals(5, uid)
        assertEquals(listOf("Eldoria"), changed)
    }

    @Test
    fun `a new entry saved without a uid in the answer returns null, not a made-up uid`() = runTest {
        coEvery { client.saveLorebookEntry(any(), "Eldoria", any()) } coAnswers {
            answer("""{"v":1,"type":"lorebookResult","requestId":"${firstArg<String>()}","ok":true}""")
        }

        assertEquals(null, repository.saveEntry("Eldoria", entry(uid = null)).getOrThrow())
        assertEquals(7, repository.saveEntry("Eldoria", entry(uid = 7)).getOrThrow())
    }

    @Test
    fun `token count comes back, or null on timeout`() = runTest {
        coEvery { client.countTokens(any(), "hello") } coAnswers {
            answer("""{"v":1,"type":"tokenCount","requestId":"${firstArg<String>()}","count":2}""")
        }
        assertEquals(2, repository.countTokens("hello"))

        val silent = async { repository.countTokens("nobody answers") }
        advanceTimeBy(LorebookRepositoryImpl.TOKEN_TIMEOUT + 1.milliseconds)
        assertTrue(silent.await() == null)
    }
}
