package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.FakeUnsentTextRepository
import com.tiffles.travelingtavern.domain.model.chats.ChatActionResult
import com.tiffles.travelingtavern.domain.model.chats.LatestActionTap
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.MessageAction
import com.tiffles.travelingtavern.domain.model.chats.SceneAction
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.chats.WrittenForMe
import com.tiffles.travelingtavern.domain.tappedMessage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatSessionRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val unsentTexts = FakeUnsentTextRepository()
    private val repository = ChatSessionRepositoryImpl(bridge, client, unsentTexts, CoroutineScope(Dispatchers.Unconfined))

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    private val kai = ChatRef("Kai.png", "Kai - 1")

    private fun sendWaits(text: String) =
        bridge.onRawMessage("""{"v":1,"type":"sendState","state":"waiting","text":"$text","characterId":"Kai.png","chatFile":"Kai - 1"}""")

    @Test
    fun `a message SillyTavern never took is kept for its chat, in front of what was typed since`() = runTest {
        val untaken = mutableListOf<ChatRef>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.untakenMessages.toList(untaken) }
        sendWaits("Hello?")
        unsentTexts.keep(kai, "And")

        bridge.onRawMessage("""{"v":1,"type":"sendState","state":"failed"}""")

        assertEquals("Hello?\nAnd", unsentTexts.textOf(kai))
        assertEquals(listOf(kai), untaken)
    }

    @Test
    fun `a page that loads again before SillyTavern took the message gives it back too, once`() {
        sendWaits("Hello?")
        bridge.onPageStarted()
        bridge.onPageStarted()
        assertEquals("Hello?", unsentTexts.textOf(kai))
    }

    @Test
    fun `a message SillyTavern took is never given back`() {
        sendWaits("Hello?")
        bridge.onRawMessage("""{"v":1,"type":"sendState","state":"taken"}""")
        bridge.onPageStarted()
        assertEquals("", unsentTexts.textOf(kai))
    }

    /** Answers every messageAction with [json] fields for its own request ID. */
    private fun answerActions(fields: String) {
        coEvery { client.messageAction(any(), any(), any(), any(), any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"other","ok":false,"error":"failed"}""")
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"${firstArg<String>()}",$fields}""")
            true
        }
    }

    @Test
    fun `the page's chat is null while it loads, then follows the open chat once ready`() = runTest {
        val seen = mutableListOf<OpenChat?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.pageChat.toList(seen) }

        bridge.onPageStarted()
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        bridge.onRawMessage("""{"v":1,"type":"chatChanged","characterId":"Bob.png","chatFile":"Bob - 1"}""")
        bridge.onPageStarted()

        assertEquals(listOf(null, OpenChat(null, null), OpenChat("Bob.png", "Bob - 1"), null), seen)
    }

    @Test
    fun `an action sends the message's index, date and wire name, and matches its own answer`() = runTest {
        answerActions(""""ok":true,"text":"Hello"""")

        val result = repository.runAction(4, tappedMessage(id = 4).sendDate, MessageAction.Copy, "Bob.png")

        assertEquals(ChatActionResult.Done("Hello"), result)
        coVerify { client.messageAction(any(), 4, tappedMessage(id = 4).sendDate, "copy", "Bob.png") }
    }

    @Test
    fun `stale and busy answers are told apart from failures`() = runTest {
        answerActions(""""ok":false,"error":"stale"""")
        assertEquals(ChatActionResult.Stale, repository.runAction(3, tappedMessage().sendDate, MessageAction.Delete, "Bob.png"))

        answerActions(""""ok":false,"error":"busy"""")
        assertEquals(ChatActionResult.Busy, repository.runAction(3, tappedMessage().sendDate, MessageAction.Edit, "Bob.png"))

        answerActions(""""ok":false,"error":"failed"""")
        assertEquals(ChatActionResult.Failed, repository.runAction(3, tappedMessage().sendDate, MessageAction.Branch, "Bob.png"))
    }

    @Test
    fun `a send matches its own answer and tells not connected apart`() = runTest {
        coEvery { client.sendMessage(any(), "Hi", "Bob.png", any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"other","ok":true}""")
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"${firstArg<String>()}","ok":false,"error":"notConnected"}""")
            true
        }

        assertEquals(ChatActionResult.NotConnected, repository.send("Hi", "Bob.png"))
    }

    @Test
    fun `a send that reached the page is done, a refused one fails at once`() = runTest {
        coEvery { client.sendMessage(any(), "Hi", "Bob.png", any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"${firstArg<String>()}","ok":true}""")
            true
        }
        assertEquals(ChatActionResult.Done(), repository.send("Hi", "Bob.png"))

        coEvery { client.sendMessage(any(), "Hi", "Bob.png", any()) } returns false
        assertEquals(ChatActionResult.Failed, repository.send("Hi", "Bob.png"))
    }

    @Test
    fun `impersonate answers not connected`() = runTest {
        coEvery { client.impersonate(any(), "Bob.png") } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"${firstArg<String>()}","ok":false,"error":"notConnected"}""")
            true
        }

        assertEquals(ChatActionResult.NotConnected, repository.impersonate("Bob.png"))
    }

    @Test
    fun `a scene action names its chat and its kind, and each answer is told apart`() = runTest {
        val chat = ChatRef("Bob.png", "Bob - 1")
        var fields = ""
        coEvery { client.writeScene(any(), any(), any(), any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"other","ok":false,"error":"failed"}""")
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"${firstArg<String>()}",$fields}""")
            true
        }
        val answers = mapOf(
            """"ok":true""" to ChatActionResult.Done(),
            """"ok":false,"error":"stale"""" to ChatActionResult.Stale,
            """"ok":false,"error":"busy"""" to ChatActionResult.Busy,
            """"ok":false,"error":"loading"""" to ChatActionResult.Loading,
            """"ok":false,"error":"notLoaded"""" to ChatActionResult.NotLoaded,
            """"ok":false,"error":"notDeleted"""" to ChatActionResult.OldChatLeft,
            """"ok":false,"error":"notConnected"""" to ChatActionResult.NotConnected
        )
        answers.forEach { (answer, expected) ->
            fields = answer
            assertEquals(expected, repository.writeScene(chat, SceneAction.StirThingsUp))
        }
        repository.writeScene(chat, SceneAction.TheirSide)

        coVerify(exactly = answers.size) { client.writeScene(any(), "Bob.png", "Bob - 1", "stir") }
        coVerify(exactly = 1) { client.writeScene(any(), "Bob.png", "Bob - 1", "side") }
    }

    @Test
    fun `whether a voice note could be asked for is only asked, nothing is started`() = runTest {
        coEvery { client.canWriteScene(any(), any(), any(), any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"${firstArg<String>()}","ok":false,"error":"notConnected"}""")
            true
        }
        assertEquals(ChatActionResult.NotConnected, repository.canWriteScene(ChatRef("Bob.png", "Bob - 1"), SceneAction.VoiceNote))
        coVerify(exactly = 1) { client.canWriteScene(any(), "Bob.png", "Bob - 1", "voice") }
        coVerify(exactly = 0) { client.writeScene(any(), any(), any(), any()) }
    }

    @Test
    fun `a scene action without an answer times out, and a late answer changes nothing`() = runTest {
        var requestId = ""
        coEvery { client.writeScene(any(), any(), any(), any()) } coAnswers { requestId = firstArg(); true }

        assertEquals(ChatActionResult.TimedOut, repository.writeScene(ChatRef("Bob.png", "Bob - 1"), SceneAction.TheirSide))
        assertEquals(ChatSessionRepositoryImpl.ACTION_TIMEOUT.inWholeMilliseconds, testScheduler.currentTime)
        bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"$requestId","ok":true}""")

        coVerify(exactly = 1) { client.writeScene(any(), any(), any(), any()) }
    }

    @Test
    fun `no answer in time is a timeout, not a refusal`() = runTest {
        coEvery { client.sendMessage(any(), "Hi", "Bob.png", any()) } coAnswers { arg<() -> Unit>(3)(); true }
        coEvery { client.messageAction(any(), any(), any(), any(), any()) } returns true

        assertEquals(ChatActionResult.TimedOut, repository.send("Hi", "Bob.png"))
        assertEquals(ChatActionResult.TimedOut, repository.runAction(3, tappedMessage().sendDate, MessageAction.Hide, "Bob.png"))
    }

    @Test
    fun `a send given up before the page has it wasn't sent, one given up right after it may have been`() = runTest {
        coEvery { client.sendMessage(any(), "Hi", "Bob.png", any()) } coAnswers { awaitCancellation() }
        assertEquals(ChatActionResult.NotSent, repository.send("Hi", "Bob.png"))

        coEvery { client.sendMessage(any(), "Hi", "Bob.png", any()) } coAnswers { arg<() -> Unit>(3)(); awaitCancellation() }
        assertEquals(ChatActionResult.TimedOut, repository.send("Hi", "Bob.png"))
    }

    @Test
    fun `what impersonate wrote comes with its chat, and is dropped without one`() = runTest {
        val written = mutableListOf<WrittenForMe>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.impersonations.toList(written) }

        bridge.onRawMessage("""{"v":1,"type":"impersonateReady","text":"I wave.","characterId":"Bob.png","chatFile":"Bob - 1"}""")
        bridge.onRawMessage("""{"v":1,"type":"impersonateReady","text":"We wave.","characterId":null,"chatFile":"A group"}""")

        assertEquals(listOf(WrittenForMe(ChatRef("Bob.png", "Bob - 1"), "I wave.")), written)
    }

    @Test
    fun `restart asks SillyTavern to delete the current chat`() = runTest {
        coEvery { client.newChat(any(), true, "Bob.png") } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"${firstArg<String>()}","ok":true}""")
            true
        }

        assertEquals(ChatActionResult.Done(), repository.startNewChat(deleteCurrent = true, characterId = "Bob.png"))
    }

    @Test
    fun `regenerate reply matches its own answer, stale when the last message isn't the user's`() = runTest {
        coEvery { client.regenerateReply(any(), "Bob.png") } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"other","ok":true}""")
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"${firstArg<String>()}","ok":false,"error":"stale"}""")
            true
        }

        assertEquals(ChatActionResult.Stale, repository.regenerateReply("Bob.png"))
    }

    @Test
    fun `regenerate reply refused by the pre-check fails at once`() = runTest {
        coEvery { client.regenerateReply(any(), "Bob.png") } returns false

        assertEquals(ChatActionResult.Failed, repository.regenerateReply("Bob.png"))
    }

    @Test
    fun `generation state follows the page and resets on a reload`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"generationState","running":true}""")
        assertTrue(bridge.generating.value)

        bridge.onPageStarted()
        assertFalse(bridge.generating.value)
    }

    @Test
    fun `an open message editor is followed and forgotten on a reload`() = runTest {
        bridge.onRawMessage("""{"v":1,"type":"editState","editing":true}""")
        assertTrue(bridge.isEditing.value)

        bridge.onPageStarted()
        assertFalse(bridge.isEditing.value)
    }

    @Test
    fun `finishing an edit says what is kept and gives the page's answer`() = runTest {
        coEvery { client.finishEdit(any(), true) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"${firstArg<String>()}","ok":false,"error":"loading"}""")
            true
        }
        coEvery { client.finishEdit(any(), false) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"${firstArg<String>()}","ok":true}""")
            true
        }

        assertEquals(ChatActionResult.Loading, repository.finishEdit(save = true))
        assertEquals(ChatActionResult.Done(), repository.finishEdit(save = false))
    }

    @Test
    fun `a tap under the latest message becomes Regenerate or Continue`() = runTest {
        val taps = mutableListOf<LatestActionTap>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.latestActionTaps.toList(taps) }

        bridge.onRawMessage("""{"v":1,"type":"latestActionTapped","messageId":7,"sendDate":"d7","action":"regenerate"}""")
        bridge.onRawMessage("""{"v":1,"type":"latestActionTapped","messageId":7,"sendDate":"d7","action":"delete"}""")
        bridge.onRawMessage("""{"v":1,"type":"latestActionTapped","messageId":7,"sendDate":"d7","action":"continue"}""")

        assertEquals(
            listOf(LatestActionTap(7, "d7", MessageAction.Regenerate), LatestActionTap(7, "d7", MessageAction.Continue)),
            taps
        )
    }
}
