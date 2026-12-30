package com.tiffles.travelingtavern.data.repository

import android.util.Log
import androidx.lifecycle.LifecycleOwner
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.CharacterInput
import com.tiffles.travelingtavern.data.bridge.mappers.toBridgeFields
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.CommandOrigin
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.session.ReturnCheck
import com.tiffles.travelingtavern.data.lifecycle.AppForegroundTracker
import com.tiffles.travelingtavern.data.media.PictureEncoder
import com.tiffles.travelingtavern.data.media.PictureShape
import com.tiffles.travelingtavern.data.voice.PhoneVoiceStore
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.FakeChatBackgroundRepository
import com.tiffles.travelingtavern.domain.FakeHiddenChatsRepository
import com.tiffles.travelingtavern.domain.FakeUnsentTextRepository
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterChanges
import com.tiffles.travelingtavern.domain.model.characters.CharacterField
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.characters.CreatedCharacter
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatNotOpenedException
import com.tiffles.travelingtavern.domain.repository.CreateCharacterException
import com.tiffles.travelingtavern.domain.repository.CreateCharacterFailure
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterException
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterFailure
import com.tiffles.travelingtavern.domain.repository.EditCharacterException
import com.tiffles.travelingtavern.domain.repository.PageNotReadyException
import com.tiffles.travelingtavern.domain.repository.DeleteChatResult
import com.tiffles.travelingtavern.domain.repository.OtherChatUnsavedException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterRepositoryImplTest {

    private val leaseStore = LeaseStateStore()
    private val bridge = BridgeRepository(leaseStore)
    private val hiddenChats = FakeHiddenChatsRepository()
    private val client: BridgeClient = mockk(relaxed = true)
    private val foreground = AppForegroundTracker()
    private val returnCheck = ReturnCheck()
    private val owner: LifecycleOwner = mockk(relaxed = true)

    /** Content URI → data URL; a missing URI can't be read. Records the shape asked for. */
    private val encodedPictures = mutableMapOf<String, String>()
    private val askedShapes = mutableListOf<PictureShape>()
    private val framing = PhotoCrop(0.1f, 0f, 0.9f, 0.8f)
    private val pictures = PictureEncoder { uri, shape ->
        askedShapes += shape
        encodedPictures[uri]
    }

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        // Every command is sent unless a test says otherwise (false = refused by the lease check).
        coEvery { client.requestCharacters(any()) } returns true
        coEvery { client.requestRecentChats(any()) } returns true
        coEvery { client.selectCharacter(any(), any(), any(), any(), any()) } returns true
        coEvery { client.deleteChat(any(), any(), any()) } returns true
        coEvery { client.reloadChat(any(), any()) } returns true
        coEvery { client.setAppState(any(), any()) } returns true
        coEvery { client.createCharacter(any(), any()) } returns true
        coEvery { client.requestCharacterCard(any(), any()) } returns true
        coEvery { client.updateCharacter(any(), any(), any()) } returns true
        coEvery { client.deleteCharacter(any(), any()) } returns true
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    private val voices: PhoneVoiceStore = mockk(relaxed = true)
    private val unsentTexts = FakeUnsentTextRepository()
    private val chatBackgrounds = FakeChatBackgroundRepository()

    private fun TestScope.repository() = CharacterRepositoryImpl(
        bridge = bridge,
        client = client,
        holder = mockk<WebViewHolder>(relaxed = true),
        foreground = foreground,
        pictures = pictures,
        hiddenChats = hiddenChats,
        returnCheck = returnCheck,
        leaseStore = leaseStore,
        voices = voices,
        unsentTexts = unsentTexts,
        chatBackgrounds = chatBackgrounds,
        scope = backgroundScope,
    ).also { runCurrent() }

    private fun pageReady() = bridge.onRawMessage("""{"v":1,"type":"ready"}""")

    /** Delivers a chatOpened; true, as a sent command returns. */
    private fun chatOpened(requestId: String, id: String, chatFile: String): Boolean {
        bridge.onRawMessage("""{"v":1,"type":"chatOpened","requestId":"$requestId","characterId":"$id","chatFile":"$chatFile"}""")
        return true
    }

    /** Answers every selectCharacter with a chatOpened for [chatFile]. */
    private fun answerOpensWith(chatFile: String) {
        coEvery { client.selectCharacter(any(), any(), any(), any(), any()) } coAnswers {
            chatOpened(requestId = firstArg(), id = secondArg(), chatFile = chatFile)
        }
    }

    /** A `leaseState` from the page in [state]. */
    private fun leaseReport(state: String) = leaseStore.onLeaseState(
        BridgeMessage.LeaseState(
            state = state,
            reason = if (state == "holder") null else "unreadable",
            pageId = "t1.l1",
            epoch = 4L,
            busy = false,
            connected = true,
            origin = "http://192.0.2.1:8000"
        )
    )

    private fun goToBackgroundAndBack() {
        foreground.onStart(owner)
        foreground.onStop(owner)
        foreground.onStart(owner)
    }

    @Test
    fun `returns the opened chat file as soon as its own chatOpened arrives`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.selectCharacter(any(), "Bob.png", "Bob - 1", false, false) } coAnswers {
            chatOpened("an earlier request", "Bob.png", "Bob - 2") // another request's answer doesn't count
            chatOpened(firstArg(), "Bob.png", "Bob - 1")
        }

        val opened = repository.openChat("Bob.png", "Bob - 1").getOrThrow()

        assertEquals("Bob - 1", opened)
        assertEquals(0L, currentTime)
        verify(exactly = 0) { Log.w(any<String>(), any<String>()) }
    }

    @Test
    fun `a missing chat file opens the current chat and logs it`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        answerOpensWith("Bob - current")

        val opened = repository.openChat("Bob.png", "Bob - deleted").getOrThrow()

        assertEquals("Bob - current", opened)
        verify(exactly = 1) { Log.w(any<String>(), any<String>()) }
    }

    @Test
    fun `a refused open fails at once instead of waiting for chatOpened`() = runTest {
        val repository = repository()
        pageReady()
        coEvery { client.selectCharacter(any(), any(), any(), any(), any()) } returns false

        val result = repository.openChat("Bob.png")

        assertTrue(result.exceptionOrNull() is ChatNotOpenedException)
        assertEquals(0L, currentTime)
    }

    @Test
    fun `gives up after its limit with a failure, so Chat checks the page before showing it`() = runTest {
        val repository = repository()
        pageReady()
        var done = false
        var result: Result<String?>? = null
        launch {
            result = repository.openChat("Bob.png")
            done = true
        }

        advanceTimeBy(CharacterRepositoryImpl.OPEN_CHAT_TIMEOUT - 1.milliseconds)
        runCurrent()
        assertFalse(done)

        advanceTimeBy(2)
        runCurrent()
        assertTrue(done)
        assertTrue(result?.exceptionOrNull() is ChatNotOpenedException)
        verify(exactly = 1) { Log.w(any<String>(), any<String>()) }
    }

    @Test
    fun `a page that is loaded again before it answered is asked once more, without waiting for the limit`() = runTest {
        val repository = repository()
        pageReady()
        var result: Result<String?>? = null
        launch { result = repository.openChat("Bob.png") }
        runCurrent()

        answerOpensWith("Bob - 1")
        bridge.onPageStarted()
        advanceTimeBy(3_000)
        assertNull(result)
        pageReady()
        runCurrent()

        assertEquals("Bob - 1", result?.getOrThrow())
    }

    @Test
    fun `waiting for the page to load doesn't count toward that limit`() = runTest {
        val repository = repository()
        answerOpensWith("Bob - 1")
        var done = false
        launch {
            repository.openChat("Bob.png")
            done = true
        }

        advanceTimeBy(10_000)
        runCurrent()
        coVerify(exactly = 0) { client.selectCharacter(any(), any(), any(), any(), any()) }

        pageReady()
        runCurrent()
        coVerify(exactly = 1) { client.selectCharacter(any(), "Bob.png", null, false, false) }
        assertTrue(done)
    }

    @Test
    fun `a page that never gets ready fails the open after the page-ready bound, without selecting`() = runTest {
        val repository = repository()
        var result: Result<String?>? = null
        launch { result = repository.openChat("Bob.png") }

        advanceTimeBy(CharacterRepositoryImpl.PAGE_READY_TIMEOUT - 1.milliseconds)
        runCurrent()
        assertNull(result)

        advanceTimeBy(2)
        runCurrent()
        assertTrue(result?.exceptionOrNull() is PageNotReadyException)
        coVerify(exactly = 0) { client.selectCharacter(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `refresh (pull to refresh) re-reads the characters from the server and waits for the recent chats`() = runTest {
        val repository = repository()
        coEvery { client.requestRecentChats(any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"recentChats","items":[]}""")
            true
        }

        repository.refresh()

        coVerify(exactly = 1) { client.requestCharacters(fromServer = true) }
        coVerify(exactly = 1) { client.requestRecentChats(CommandOrigin.User) }
    }

    private fun bridgeError(message: String, source: String? = null): Boolean {
        val sourceField = source?.let { ""","source":"$it"""" }.orEmpty()
        bridge.onRawMessage("""{"v":1,"type":"error","message":"$message"$sourceField}""")
        return true
    }

    @Test
    fun `an unrelated bridge error doesn't end the wait for chatOpened (B4)`() = runTest {
        val repository = repository()
        pageReady()
        coEvery { client.selectCharacter(any(), any(), any(), any(), any()) } coAnswers { bridgeError("Persona sync failed: x") }
        var done = false
        launch {
            repository.openChat("Bob.png")
            done = true
        }

        runCurrent()
        assertFalse(done)
        advanceTimeBy(CharacterRepositoryImpl.OPEN_CHAT_TIMEOUT + 1.milliseconds)
        runCurrent()
        assertTrue(done)
    }

    @Test
    fun `the open's own error ends the wait at once, as a failure`() = runTest {
        val repository = repository()
        pageReady()
        coEvery { client.selectCharacter(any(), any(), any(), any(), any()) } coAnswers {
            bridgeError("selectCharacter failed: x", source = "selectCharacter")
        }

        assertTrue(repository.openChat("Bob.png").exceptionOrNull() is ChatNotOpenedException)
        assertEquals(0L, currentTime)
    }

    @Test
    fun `a chat that takes long to load still opens`() = runTest {
        val repository = repository()
        pageReady()
        coEvery { client.selectCharacter(any(), any(), any(), any(), any()) } coAnswers {
            val requestId = firstArg<String>()
            backgroundScope.launch {
                delay(15_000)
                chatOpened(requestId, "Bob.png", "Bob - 1")
            }
            true
        }

        assertEquals("Bob - 1", repository.openChat("Bob.png").getOrThrow())
    }

    @Test
    fun `an open that would lose the chat before it says so, and goes on when told to`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.selectCharacter(any(), any(), any(), any(), leaveUnsaved = false) } coAnswers {
            bridgeError("selectCharacter failed: x", source = "unsavedChat")
        }
        coEvery { client.selectCharacter(any(), any(), any(), any(), leaveUnsaved = true) } coAnswers {
            chatOpened(firstArg(), "Bob.png", "Bob - 1")
        }

        assertTrue(repository.openChat("Bob.png").exceptionOrNull() is OtherChatUnsavedException)
        assertEquals("Bob - 1", repository.openChat("Bob.png", leaveUnsaved = true).getOrThrow())
    }

    @Test
    fun `refresh keeps waiting past an unrelated error and ends on the recent chats' own error (B4)`() = runTest {
        val repository = repository()
        coEvery { client.requestRecentChats(any()) } coAnswers {
            // An unrelated error, and one with the right text but no source: neither ends the wait.
            bridgeError("Persona sync failed: x")
            bridgeError("Recent chats failed: x")
        }
        var done = false
        launch {
            repository.refresh()
            done = true
        }
        runCurrent()
        assertFalse(done)

        bridgeError("Recent chats failed: x", source = "recentChats")
        runCurrent()
        assertTrue(done)
    }

    @Test
    fun `returning while Chat shows re-reads the open chat and the Chats list, as return commands`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        repository.setChatVisible(true)

        goToBackgroundAndBack()

        coVerify(exactly = 1) { client.reloadChat(CommandOrigin.Return, onlyIfChanged = true) }
        coVerify(exactly = 1) { client.requestRecentChats(CommandOrigin.Return) }
        coVerify(exactly = 0) { client.reloadChat(CommandOrigin.App, onlyIfChanged = true) }
        coVerify(exactly = 0) { client.requestRecentChats(CommandOrigin.App) }
    }

    @Test
    fun `the return's app-started commands wait for the return check`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        repository.setChatVisible(true)
        val check = returnCheck.close()

        goToBackgroundAndBack()
        advanceTimeBy(5_000)

        coVerify(exactly = 0) { client.requestRecentChats(any()) }
        coVerify(exactly = 0) { client.reloadChat(any(), any()) }

        returnCheck.open(check, reports = 0)
        runCurrent()

        coVerify(exactly = 1) { client.requestRecentChats(CommandOrigin.Return) }
        coVerify(exactly = 1) { client.reloadChat(CommandOrigin.Return, onlyIfChanged = true) }
    }

    @Test
    fun `a user's refresh doesn't wait for the return check`() = runTest {
        val repository = repository()
        coEvery { client.requestRecentChats(any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"recentChats","items":[]}""")
            true
        }
        returnCheck.close()

        repository.refresh()

        coVerify(exactly = 1) { client.requestRecentChats(CommandOrigin.User) }
    }

    @Test
    fun `a refused return refresh is sent once more at the page's next holder report, not twice`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        repository.setChatVisible(true)
        coEvery { client.requestRecentChats(CommandOrigin.Return) } returns false
        coEvery { client.reloadChat(CommandOrigin.Return, onlyIfChanged = true) } returns false

        goToBackgroundAndBack()
        coVerify(exactly = 0) { client.requestRecentChats(CommandOrigin.App) }
        coVerify(exactly = 0) { client.reloadChat(CommandOrigin.App, onlyIfChanged = true) }

        leaseReport("parked")
        coVerify(exactly = 0) { client.requestRecentChats(CommandOrigin.App) }

        leaseReport("holder")
        leaseReport("holder")

        coVerify(exactly = 1) { client.requestRecentChats(CommandOrigin.App) }
        coVerify(exactly = 1) { client.reloadChat(CommandOrigin.App, onlyIfChanged = true) }
    }

    @Test
    fun `a holder report that lands while the refused command is checked still brings the redo, once`() = runTest(UnconfinedTestDispatcher()) {
        repository()
        coEvery { client.requestRecentChats(CommandOrigin.Return) } answers {
            leaseReport("holder")
            false
        }

        goToBackgroundAndBack()

        coVerify(exactly = 1) { client.requestRecentChats(CommandOrigin.App) }
    }

    @Test
    fun `only the refused return command is sent again`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        repository.setChatVisible(true)
        coEvery { client.requestRecentChats(CommandOrigin.Return) } returns false

        goToBackgroundAndBack()
        leaseReport("holder")

        coVerify(exactly = 1) { client.requestRecentChats(CommandOrigin.App) }
        coVerify(exactly = 0) { client.reloadChat(CommandOrigin.App, onlyIfChanged = true) }
    }

    @Test
    fun `a refused return refresh isn't sent again after leaving or after the wait`() = runTest(UnconfinedTestDispatcher()) {
        repository()
        coEvery { client.requestRecentChats(CommandOrigin.Return) } returns false

        goToBackgroundAndBack()
        foreground.onStop(owner)
        leaseReport("holder")
        coVerify(exactly = 0) { client.requestRecentChats(CommandOrigin.App) }

        // As LeaseLifecycle does: the check ends counting the reports so far.
        returnCheck.open(returnCheck.close(), leaseStore.reports.value)
        foreground.onStart(owner)
        advanceTimeBy(ReturnCheck.REDO_WAIT + 1.milliseconds)
        leaseReport("holder")
        coVerify(exactly = 0) { client.requestRecentChats(CommandOrigin.App) }
    }

    @Test
    fun `returning elsewhere marks the chat stale, so the next open re-reads it`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        answerOpensWith("Bob - 1")

        goToBackgroundAndBack()
        repository.openChat("Bob.png")
        repository.openChat("Bob.png")

        coVerify(exactly = 0) { client.reloadChat(any(), any()) }
        coVerify(exactly = 1) { client.requestRecentChats(any()) }
        coVerify(exactly = 1) { client.selectCharacter(any(), "Bob.png", null, true, false) }
        coVerify(exactly = 1) { client.selectCharacter(any(), "Bob.png", null, false, false) }
    }

    @Test
    fun `an old Chat screen closing after a new one opened leaves Chat showing`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        repository.setChatVisible(true)
        repository.setChatVisible(true)
        repository.setChatVisible(false)

        goToBackgroundAndBack()

        coVerify(exactly = 1) { client.reloadChat(any(), any()) }
    }

    @Test
    fun `the Chats list is asked for only when the last Chat screen closes`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        repository.setChatVisible(true)
        repository.setChatVisible(true)

        repository.setChatVisible(false)
        coVerify(exactly = 0) { client.requestRecentChats(any()) }

        repository.setChatVisible(false)
        coVerify(exactly = 1) { client.requestRecentChats(CommandOrigin.App) }
    }

    @Test
    fun `an extra close never goes below none showing`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        repository.setChatVisible(false)
        repository.setChatVisible(true)

        goToBackgroundAndBack()

        coVerify(exactly = 1) { client.reloadChat(any(), any()) }
    }

    @Test
    fun `the first start is not a return`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        repository.setChatVisible(true)

        foreground.onStart(owner)

        coVerify(exactly = 0) { client.reloadChat(any(), any()) }
        coVerify(exactly = 0) { client.requestRecentChats(any()) }
    }

    @Test
    fun `leaving Chat asks for the Chats list again, as app-started`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        repository.setChatVisible(true)
        coVerify(exactly = 0) { client.requestRecentChats(any()) }

        repository.setChatVisible(false)

        coVerify(exactly = 1) { client.requestRecentChats(CommandOrigin.App) }
    }

    private val bobChat = ChatRef("Bob.png", "Bob - 1")

    /** Delivers a chatResult; true, as a sent command returns. */
    private fun chatResult(requestId: String, ok: Boolean, error: String? = null): Boolean {
        val errorField = error?.let { ""","error":"$it"""" }.orEmpty()
        bridge.onRawMessage("""{"v":1,"type":"chatResult","requestId":"$requestId","ok":$ok$errorField}""")
        return true
    }

    @Test
    fun `deleteChat succeeds on its own chatResult and re-reads the lists`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.deleteChat(any(), "Bob.png", "Bob - 1") } coAnswers {
            chatResult("another request", ok = false, error = "failed")
            chatResult(firstArg(), ok = true)
        }

        assertEquals(DeleteChatResult.Deleted, repository.deleteChat(bobChat))
        coVerify(exactly = 1) { client.requestRecentChats(any()) }
    }

    @Test
    fun `deleteChat fails when SillyTavern says so`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.deleteChat(any(), any(), any()) } coAnswers { chatResult(firstArg(), ok = false, error = "failed") }

        assertEquals(DeleteChatResult.Failed, repository.deleteChat(bobChat))
        coVerify(exactly = 0) { client.requestRecentChats(any()) }
    }

    @Test
    fun `a deleted chat or character takes its unsent text along, and a character its background, one that stays keeps it`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        val ash = ChatRef("Ash.png", "Ash - 1")
        listOf(bobChat, ash).forEach { unsentTexts.keep(it, "Hey") }
        listOf("Bob.png", "Ash.png").forEach { chatBackgrounds.set(it, "content://$it", PhotoCrop.Full) }
        coEvery { client.deleteChat(any(), any(), any()) } coAnswers { chatResult(firstArg(), ok = false, error = "busy") }
        repository.deleteChat(bobChat)
        coEvery { client.deleteCharacter(any(), any()) } coAnswers { characterError(firstArg(), "busy") }
        repository.deleteCharacter("Ash.png")
        assertEquals(setOf(bobChat, ash), unsentTexts.texts.keys)
        assertEquals(setOf("Bob.png", "Ash.png"), chatBackgrounds.backgrounds.value!!.keys)

        coEvery { client.deleteChat(any(), any(), any()) } coAnswers { chatResult(firstArg(), ok = true) }
        repository.deleteChat(bobChat)
        assertEquals(setOf(ash), unsentTexts.texts.keys)
        coEvery { client.deleteCharacter(any(), any()) } coAnswers {
            bridge.onRawMessage("""{"v":1,"type":"characterResult","requestId":"${firstArg<String>()}","ok":true}""")
            true
        }
        repository.deleteCharacter("Ash.png")
        assertTrue(unsentTexts.texts.isEmpty())
        assertEquals("the chat's character stays, and so does its background", setOf("Bob.png"), chatBackgrounds.backgrounds.value!!.keys)
    }

    @Test
    fun `deleteChat tells a reply still saving from a chat still being read`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.deleteChat(any(), any(), any()) } coAnswers { chatResult(firstArg(), ok = false, error = "busy") }

        assertEquals(DeleteChatResult.Busy, repository.deleteChat(bobChat))
        coEvery { client.deleteChat(any(), any(), any()) } coAnswers { chatResult(firstArg(), ok = false, error = "loading") }
        assertEquals(DeleteChatResult.ChatLoading, repository.deleteChat(bobChat))
        coVerify(exactly = 0) { client.requestRecentChats(any()) }
    }

    @Test
    fun `deleteChat gives up when the page never loads (Tailscale off)`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()

        assertEquals(DeleteChatResult.Failed, repository.deleteChat(bobChat))
        assertEquals(CharacterRepositoryImpl.DELETE_CHAT_TIMEOUT.inWholeMilliseconds, currentTime)
        coVerify(exactly = 0) { client.deleteChat(any(), any(), any()) }
    }

    private val ash = NewCharacter(CharacterCard(name = "Ash", description = "A ranger.", firstMessage = "Hello there."))

    /** Delivers a characterResult; true, as a sent command returns. */
    private fun characterResult(requestId: String, ok: Boolean, avatar: String? = null, pictureSaved: Boolean = true, error: String? = null): Boolean {
        val avatarField = avatar?.let { ""","avatar":"$it"""" }.orEmpty()
        val errorField = error?.let { ""","error":"$it"""" }.orEmpty()
        bridge.onRawMessage("""{"v":1,"type":"characterResult","requestId":"$requestId","ok":$ok$avatarField$errorField,"pictureSaved":$pictureSaved}""")
        return true
    }

    private fun Result<CreatedCharacter>.failure() = (exceptionOrNull() as CreateCharacterException).failure

    @Test
    fun `createCharacter answers with the new avatar key and refreshes the list from the page`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.createCharacter(any(), any()) } coAnswers {
            characterResult("another request", ok = true, avatar = "Other.png")
            characterResult(firstArg(), ok = true, avatar = "Ash.png")
        }

        assertEquals(Result.success(CreatedCharacter("Ash.png")), repository.createCharacter(ash))
        coVerify(exactly = 1) {
            client.createCharacter(any(), CharacterInput(fields = ash.card.allValues().toBridgeFields(), picture = null))
        }
        coVerify(exactly = 1) { client.requestCharacters(fromServer = false) }
        assertTrue(askedShapes.isEmpty())
    }

    @Test
    fun `createCharacter sends a picked picture cropped to SillyTavern's card shape`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        encodedPictures["content://picked/1"] = "data:image/jpeg;base64,AAAA"
        coEvery { client.createCharacter(any(), any()) } coAnswers { characterResult(firstArg(), ok = true, avatar = "Ash.png") }

        assertTrue(repository.createCharacter(ash.copy(pictureUri = "content://picked/1", pictureCrop = framing)).isSuccess)
        coVerify { client.createCharacter(any(), match { it.picture == "data:image/jpeg;base64,AAAA" }) }
        assertEquals(listOf(PictureShape.Card(framing)), askedShapes)
    }

    @Test
    fun `createCharacter tells when only the picture didn't arrive`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        encodedPictures["content://picked/1"] = "data:image/jpeg;base64,AAAA"
        coEvery { client.createCharacter(any(), any()) } coAnswers {
            characterResult(firstArg(), ok = true, avatar = "Ash.png", pictureSaved = false)
        }

        val created = repository.createCharacter(ash.copy(pictureUri = "content://picked/1"))
        assertEquals(Result.success(CreatedCharacter("Ash.png", isPictureSaved = false)), created)
    }

    @Test
    fun `createCharacter fails without sending when the picture can't be read`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()

        assertEquals(CreateCharacterFailure.PictureUnreadable, repository.createCharacter(ash.copy(pictureUri = "content://gone")).failure())
        coVerify(exactly = 0) { client.createCharacter(any(), any()) }
    }

    @Test
    fun `createCharacter fails when SillyTavern says so or names no avatar`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.createCharacter(any(), any()) } coAnswers { characterResult(firstArg(), ok = false) }
        assertEquals(CreateCharacterFailure.Failed, repository.createCharacter(ash).failure())

        coEvery { client.createCharacter(any(), any()) } coAnswers { characterResult(firstArg(), ok = true) }
        assertEquals(CreateCharacterFailure.Failed, repository.createCharacter(ash).failure())

        coVerify(exactly = 0) { client.requestCharacters(any()) }
    }

    @Test
    fun `createCharacter fails at once when the session lease refuses it`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.createCharacter(any(), any()) } returns false

        assertEquals(CreateCharacterFailure.Failed, repository.createCharacter(ash).failure())
        assertEquals(0L, currentTime)
        coVerify(exactly = 0) { client.requestCharacters(any()) }
    }

    @Test
    fun `createCharacter gives up when the page never loads (Tailscale off)`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()

        assertEquals(CreateCharacterFailure.Failed, repository.createCharacter(ash).failure())
        assertEquals(CharacterRepositoryImpl.CREATE_CHARACTER_TIMEOUT.inWholeMilliseconds, currentTime)
        coVerify(exactly = 0) { client.createCharacter(any(), any()) }
        coVerify(exactly = 0) { client.requestCharacters(any()) }
    }

    @Test
    fun `sent but unanswered in 20 seconds may be saved, and the list is re-read from the server`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        characters("Bob.png" to "Bob")
        coEvery { client.requestCharacters(fromServer = true) } coAnswers { characters("Bob.png" to "Bob") }

        assertEquals(CreateCharacterFailure.MaybeSaved, repository.createCharacter(ash).failure())
        assertEquals(20_000L, currentTime)
        coVerify(exactly = 1) { client.requestCharacters(fromServer = true) }
    }

    @Test
    fun `unanswered, but the re-read finds a new card with that name, so it was created`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        characters("Bob.png" to "Bob")
        coEvery { client.requestCharacters(fromServer = true) } coAnswers {
            characters("Bob.png" to "Bob", "Who.png" to "Who")
        }

        val who = ash.copy(card = ash.card.copy(name = "Who?"))
        assertEquals(Result.success(CreatedCharacter("Who.png")), repository.createCharacter(who))

        // The picture is sent after the card, so without an answer nobody knows whether it arrived.
        characters("Bob.png" to "Bob")
        encodedPictures["content://picked/1"] = "data:image/jpeg;base64,AAAA"
        assertEquals(Result.success(CreatedCharacter("Who.png", isPictureSaved = false)), repository.createCharacter(who.copy(pictureUri = "content://picked/1")))
    }

    @Test
    fun `a connection lost during the create is looked into like no answer, not reported as failed`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        characters("Bob.png" to "Bob")
        coEvery { client.createCharacter(any(), any()) } coAnswers { characterResult(firstArg(), ok = false, error = "noAnswer") }

        coEvery { client.requestCharacters(fromServer = true) } coAnswers { characters("Bob.png" to "Bob") }
        assertEquals(CreateCharacterFailure.MaybeSaved, repository.createCharacter(ash).failure())

        coEvery { client.requestCharacters(fromServer = true) } coAnswers { characters("Bob.png" to "Bob", "Ash.png" to "Ash") }
        assertEquals(Result.success(CreatedCharacter("Ash.png")), repository.createCharacter(ash))
    }

    @Test
    fun `unanswered, and the only card with that name was there before, so it may be saved`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        characters("Ash.png" to "Ash")
        coEvery { client.requestCharacters(fromServer = true) } coAnswers { characters("Ash.png" to "Ash") }

        assertEquals(CreateCharacterFailure.MaybeSaved, repository.createCharacter(ash).failure())
    }

    @Test
    fun `unanswered and the re-read never comes, so it may be saved after a bounded wait`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        characters("Bob.png" to "Bob")

        assertEquals(CreateCharacterFailure.MaybeSaved, repository.createCharacter(ash).failure())
        assertEquals(
            (CharacterRepositoryImpl.CREATE_CHARACTER_TIMEOUT + CharacterRepositoryImpl.CREATE_RECHECK_TIMEOUT)
                .inWholeMilliseconds,
            currentTime
        )
    }

    @Test
    fun `unanswered before the list ever arrived, so it may be saved with nothing to compare`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.requestCharacters(fromServer = true) } coAnswers { characters("Ash.png" to "Ash") }

        assertEquals(CreateCharacterFailure.MaybeSaved, repository.createCharacter(ash).failure())
    }

    // Edit character

    /** Delivers a characterCard; true, as a sent command returns. */
    private fun characterCard(requestId: String, ok: Boolean, fields: String = ""): Boolean {
        bridge.onRawMessage("""{"v":1,"type":"characterCard","requestId":"$requestId","ok":$ok$fields}""")
        return true
    }

    @Test
    fun `loadCharacterCard answers with the card's fields on its own answer`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.requestCharacterCard(any(), any()) } coAnswers {
            characterCard("another request", ok = true, fields = ""","name":"Other"""")
            characterCard(firstArg(), ok = true, fields = ""","name":"Ash","description":"A ranger.","firstMessage":"Hello.","otherGreetings":["Hi."]""")
        }

        assertEquals(
            Result.success(CharacterCard(name = "Ash", description = "A ranger.", firstMessage = "Hello.", otherGreetings = listOf("Hi."))),
            repository.loadCharacterCard("Ash.png")
        )
        coVerify(exactly = 1) { client.requestCharacterCard(any(), "Ash.png") }
    }

    @Test
    fun `loadCharacterCard treats missing text as empty, and a missing list as one it can't read`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.requestCharacterCard(any(), any()) } coAnswers { characterCard(firstArg(), ok = true) }

        assertEquals(Result.success(CharacterCard("", "", "", otherGreetings = null)), repository.loadCharacterCard("Ash.png"))
    }

    @Test
    fun `loadCharacterCard fails when SillyTavern says so`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.requestCharacterCard(any(), any()) } coAnswers {
            characterCard(firstArg(), ok = false, fields = ""","error":"notFound"""")
        }

        assertTrue(repository.loadCharacterCard("Ash.png").exceptionOrNull() is EditCharacterException)
    }

    @Test
    fun `loadCharacterCard fails at once when the session lease refuses it`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.requestCharacterCard(any(), any()) } returns false

        assertTrue(repository.loadCharacterCard("Ash.png").isFailure)
        assertEquals(0L, currentTime)
    }

    @Test
    fun `loadCharacterCard gives up after 10 s when the page never answers`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.requestCharacterCard(any(), any()) } returns true

        assertTrue(repository.loadCharacterCard("Ash.png").isFailure)
        assertEquals(CharacterRepository.LOAD_CARD_LIMIT.inWholeMilliseconds, currentTime)
    }

    @Test
    fun `loadCharacterCard gives up after 10 s when the page never loads (Tailscale off)`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()

        assertTrue(repository.loadCharacterCard("Ash.png").isFailure)
        assertEquals(CharacterRepository.LOAD_CARD_LIMIT.inWholeMilliseconds, currentTime)
        coVerify(exactly = 0) { client.requestCharacterCard(any(), any()) }
    }

    @Test
    fun `updateCharacter sends only the changed fields and refreshes the list from the page`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.updateCharacter(any(), any(), any()) } coAnswers {
            characterResult("another request", ok = true, avatar = "Other.png")
            characterResult(firstArg(), ok = true, avatar = "Ash.png")
        }

        assertEquals(Result.success(Unit), repository.updateCharacter("Ash.png", CharacterChanges(mapOf(CharacterField.FirstMessage to ""))))
        coVerify(exactly = 1) {
            client.updateCharacter(any(), "Ash.png", CharacterInput(fields = mapOf("firstMessage" to ""), picture = null))
        }
        coVerify(exactly = 1) { client.requestCharacters(fromServer = false) }
        assertTrue(askedShapes.isEmpty())
    }

    @Test
    fun `saveOtherGreetings sends the list and succeeds only on the character's own ok`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        val greetings = listOf("Two.", "Three.")
        coEvery { client.saveOtherGreetings(any(), "Ash.png", greetings) } coAnswers { characterResult(firstArg(), ok = true, avatar = "Ash.png") }
        assertEquals(Result.success(Unit), repository.saveOtherGreetings("Ash.png", greetings))

        coEvery { client.saveOtherGreetings(any(), any(), any()) } coAnswers { characterResult(firstArg(), ok = false) }
        assertTrue(repository.saveOtherGreetings("Ash.png", greetings).exceptionOrNull() is EditCharacterException)
        coEvery { client.saveOtherGreetings(any(), any(), any()) } returns false
        assertTrue(repository.saveOtherGreetings("Ash.png", greetings).isFailure)
        coEvery { client.saveOtherGreetings(any(), any(), any()) } returns true
        assertTrue(repository.saveOtherGreetings("Ash.png", greetings).isFailure)
        assertEquals(20_000L, testScheduler.currentTime)
    }

    @Test
    fun `updateCharacter sends a new picture cropped to SillyTavern's card shape`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        encodedPictures["content://picked/2"] = "data:image/jpeg;base64,BBBB"
        coEvery { client.updateCharacter(any(), any(), any()) } coAnswers { characterResult(firstArg(), ok = true, avatar = "Ash.png") }

        assertTrue(repository.updateCharacter("Ash.png", CharacterChanges(pictureUri = "content://picked/2", pictureCrop = framing)).isSuccess)
        coVerify {
            client.updateCharacter(any(), "Ash.png", CharacterInput(picture = "data:image/jpeg;base64,BBBB"))
        }
        assertEquals(listOf(PictureShape.Card(framing)), askedShapes)
    }

    @Test
    fun `updateCharacter fails without sending when the picture can't be read`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()

        assertTrue(repository.updateCharacter("Ash.png", CharacterChanges(pictureUri = "content://gone")).isFailure)
        coVerify(exactly = 0) { client.updateCharacter(any(), any(), any()) }
    }

    @Test
    fun `updateCharacter fails on an error, an empty key or another character's key`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        val changes = CharacterChanges(mapOf(CharacterField.Description to "New."))
        listOf<String?>(null, "", "Other.png").forEach { avatar ->
            coEvery { client.updateCharacter(any(), any(), any()) } coAnswers { characterResult(firstArg(), ok = true, avatar = avatar) }
            assertTrue("avatar=$avatar", repository.updateCharacter("Ash.png", changes).exceptionOrNull() is EditCharacterException)
        }
        coEvery { client.updateCharacter(any(), any(), any()) } coAnswers { characterResult(firstArg(), ok = false) }
        assertTrue(repository.updateCharacter("Ash.png", changes).isFailure)

        coVerify(exactly = 0) { client.requestCharacters(any()) }
    }

    @Test
    fun `updateCharacter fails at once when the session lease refuses it`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.updateCharacter(any(), any(), any()) } returns false

        assertTrue(repository.updateCharacter("Ash.png", CharacterChanges(mapOf(CharacterField.Description to "New."))).isFailure)
        assertEquals(0L, currentTime)
        coVerify(exactly = 0) { client.requestCharacters(any()) }
    }

    @Test
    fun `updateCharacter gives up after 20 s without an answer, as a plain failure`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.updateCharacter(any(), any(), any()) } returns true

        assertTrue(repository.updateCharacter("Ash.png", CharacterChanges(mapOf(CharacterField.Description to "New."))).exceptionOrNull() is EditCharacterException)
        assertEquals(CharacterRepositoryImpl.UPDATE_CHARACTER_TIMEOUT.inWholeMilliseconds, currentTime)
        coVerify(exactly = 0) { client.requestCharacters(any()) }
    }

    @Test
    fun `updateCharacter gives up when the page never loads (Tailscale off)`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()

        assertTrue(repository.updateCharacter("Ash.png", CharacterChanges(mapOf(CharacterField.Description to "New."))).isFailure)
        assertEquals(CharacterRepositoryImpl.UPDATE_CHARACTER_TIMEOUT.inWholeMilliseconds, currentTime)
        coVerify(exactly = 0) { client.updateCharacter(any(), any(), any()) }
    }

    /** Delivers a failed characterResult with [error]; true, as a sent command returns. */
    private fun characterError(requestId: String, error: String): Boolean {
        bridge.onRawMessage("""{"v":1,"type":"characterResult","requestId":"$requestId","ok":false,"error":"$error"}""")
        return true
    }

    private fun Result<Unit>.deleteFailure() = exceptionOrNull() as DeleteCharacterException

    @Test
    fun `deleteCharacter succeeds on its own answer and forgets that character's hidden chats only`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        hiddenChats.hiddenChats.value = setOf(ChatRef("Ash.png", "Ash - 1"), ChatRef("Ash.png", "Ash - 2"), ChatRef("Bob.png", "Bob - 1"))
        coEvery { client.deleteCharacter(any(), any()) } coAnswers {
            characterError("another request", "failed")
            characterResult(firstArg(), ok = true, avatar = "Ash.png")
        }

        assertEquals(Result.success(Unit), repository.deleteCharacter("Ash.png"))
        coVerify(exactly = 1) { client.deleteCharacter(any(), "Ash.png") }
        assertEquals(setOf(ChatRef("Bob.png", "Bob - 1")), hiddenChats.hiddenChats.value)
        coVerify(exactly = 1) { voices.setCharacter("Ash.png", null) }
        coVerify(exactly = 0) { client.requestCharacters(any()) }
    }

    @Test
    fun `deleteCharacter fails on notFound, busy and failed, re-reads from the server and keeps hidden chats`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        hiddenChats.hiddenChats.value = setOf(ChatRef("Ash.png", "Ash - 1"))
        mapOf(
            "notFound" to DeleteCharacterFailure.Failed,
            "busy" to DeleteCharacterFailure.Busy,
            "loading" to DeleteCharacterFailure.ChatLoading,
            "failed" to DeleteCharacterFailure.Failed
        ).forEach { (error, failure) ->
            coEvery { client.deleteCharacter(any(), any()) } coAnswers { characterError(firstArg(), error) }
            assertEquals(error, failure, repository.deleteCharacter("Ash.png").deleteFailure().failure)
        }
        coVerify(exactly = 4) { client.requestCharacters(fromServer = true) }
        assertEquals(setOf(ChatRef("Ash.png", "Ash - 1")), hiddenChats.hiddenChats.value)
    }

    @Test
    fun `deleteCharacter fails at once as refused when the session lease refuses it, without a re-read`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.deleteCharacter(any(), any()) } returns false

        assertEquals(DeleteCharacterFailure.Refused, repository.deleteCharacter("Ash.png").deleteFailure().failure)
        assertEquals(0L, currentTime)
        coVerify(exactly = 0) { client.requestCharacters(any()) }
    }

    @Test
    fun `deleteCharacter returns at 15 s even when the re-read after it hangs`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()
        coEvery { client.requestCharacters(fromServer = true) } coAnswers { awaitCancellation() }

        assertTrue(repository.deleteCharacter("Ash.png").isFailure)
        assertEquals(CharacterRepositoryImpl.DELETE_CHARACTER_TIMEOUT.inWholeMilliseconds, currentTime)
        coVerify(exactly = 1) { client.requestCharacters(fromServer = true) }
    }

    @Test
    fun `deleteCharacter gives up after 15 s without an answer and re-reads from the server`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageReady()

        assertTrue(repository.deleteCharacter("Ash.png").isFailure)
        assertEquals(CharacterRepositoryImpl.DELETE_CHARACTER_TIMEOUT.inWholeMilliseconds, currentTime)
        coVerify(exactly = 1) { client.requestCharacters(fromServer = true) }
    }

    @Test
    fun `deleteCharacter gives up within 15 s when the page never loads, with nothing to re-read`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()

        assertTrue(repository.deleteCharacter("Ash.png").isFailure)
        assertEquals(CharacterRepositoryImpl.DELETE_CHARACTER_TIMEOUT.inWholeMilliseconds, currentTime)
        coVerify(exactly = 0) { client.deleteCharacter(any(), any()) }
        coVerify(exactly = 0) { client.requestCharacters(any()) }
    }

    /** Delivers a characters message with (id, name) pairs; true, as a sent command returns. */
    private fun characters(vararg items: Pair<String, String>): Boolean {
        val json = items.joinToString(",") { (id, name) -> """{"id":"$id","name":"$name","avatarUrl":"http://192.0.2.1:8000/a"}""" }
        bridge.onRawMessage("""{"v":1,"type":"characters","items":[$json]}""")
        return true
    }

    @Test
    fun `generatingChat is the open chat while SillyTavern generates`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        bridge.onRawMessage("""{"v":1,"type":"chatChanged","characterId":"Bob.png","chatFile":"Bob - 1"}""")
        assertNull(repository.generatingChat.first())

        bridge.onRawMessage("""{"v":1,"type":"generationState","running":true}""")
        assertEquals(bobChat, repository.generatingChat.first())

        bridge.onPageStarted()
        assertNull(repository.generatingChat.first())
    }
}
