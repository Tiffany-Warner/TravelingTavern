package com.tiffles.travelingtavern.data.bridge

import android.webkit.ValueCallback
import android.webkit.WebView
import com.tiffles.travelingtavern.data.session.CommandOrigin
import com.tiffles.travelingtavern.data.session.LeaseCheck
import com.tiffles.travelingtavern.data.session.LeaseFileRead
import com.tiffles.travelingtavern.data.session.LeaseFileReader
import com.tiffles.travelingtavern.data.session.LeaseGate
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Which commands go through the lease pre-check and what a refusal does. */
@OptIn(ExperimentalCoroutinesApi::class)
class BridgeClientTest {

    private val webView: WebView = mockk(relaxed = true)
    private val holder: WebViewHolder = mockk { every { webView } returns this@BridgeClientTest.webView }
    private val gate: LeaseGate = mockk()
    private val client = BridgeClient(holder, PageModeStore(), PageThemeStore(), gate)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun scriptsRun(): List<String> {
        val scripts = mutableListOf<String>()
        verify(atLeast = 0) { webView.evaluateJavascript(capture(scripts), any()) }
        return scripts
    }

    @Test
    fun `an allowed command runs and reports it was sent`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Allowed

        assertTrue(client.sendMessage("s1", "Hi", "a.png"))

        assertTrue(scriptsRun().single().contains("__ttBridge.sendMessage("))
    }

    @Test
    fun `a command given up during the check never goes out later`() = runTest {
        val check = CompletableDeferred<LeaseCheck>()
        coEvery { gate.check(any()) } coAnswers { withContext(NonCancellable) { check.await() } }
        var isHandedOver = false
        val sending = launch(UnconfinedTestDispatcher(testScheduler)) { client.sendMessage("s1", "Hi", "a.png") { isHandedOver = true } }

        sending.cancel()
        check.complete(LeaseCheck.Allowed)
        sending.join()

        assertTrue(scriptsRun().isEmpty())
        assertFalse(isHandedOver)
    }

    @Test
    fun `a message handed over at the moment its sender gives up still counts as sent`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Allowed
        var isHandedOver = false
        lateinit var sending: Job
        every { webView.evaluateJavascript(any(), any()) } answers { sending.cancel() }
        sending = launch(start = CoroutineStart.LAZY) { client.sendMessage("s1", "Hi", "a.png") { isHandedOver = true } }

        sending.join()

        assertTrue(sending.isCancelled)
        assertTrue(isHandedOver)
    }

    @Test
    fun `a refused command never reaches the page`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Refused

        assertFalse(client.sendMessage("s1", "Hi", "a.png"))

        assertTrue(scriptsRun().isEmpty())
    }

    @Test
    fun `a changed or unreadable lease calls onForeground instead of the command`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.RefusedPageMustCheck

        assertFalse(client.deleteChat("r1", "a.png", "chat"))

        assertTrue(scriptsRun() == listOf("window.__ttLease && window.__ttLease.onForeground();"))
    }

    @Test
    fun `setting the app's state is checked by the lease first`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Refused

        assertFalse(client.setAppState(true))

        coVerify(exactly = 1) { gate.check(any()) }
        assertTrue(scriptsRun().isEmpty())
    }

    @Test
    fun `setAppState(false) isn't checked`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.RefusedPageMustCheck

        assertTrue(client.setAppState(false))

        coVerify(exactly = 0) { gate.check(any()) }
        assertEquals(listOf("window.__ttBridge && window.__ttBridge.setAppState(false);"), scriptsRun())
    }

    @Test
    fun `leaving the app with an unreadable lease doesn't park`() = runTest {
        val store = LeaseStateStore(appLeaseVersion = 1)
        store.onLeaseState(
            BridgeMessage.LeaseState(
                state = "holder",
                reason = null,
                pageId = "t1.l1",
                epoch = 4L,
                busy = false,
                connected = true,
                origin = "http://192.0.2.1:8000"
            )
        )
        val unreadable = object : LeaseFileReader {
            override suspend fun read(origin: String, limit: Duration) = LeaseFileRead.Unreadable
        }
        val realGate = LeaseGate(store, unreadable, refusalReload = { false }, clock = { 0L })
        val leaving = BridgeClient(holder, PageModeStore(), PageThemeStore(), realGate)

        assertTrue(leaving.setAppState(false))

        assertTrue(store.status.value is LeaseStatus.Holder)
        assertFalse(scriptsRun().any { it.contains("onForeground") })
    }

    @Test
    fun `commands from a tap are checked as user-started`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Allowed

        client.sendMessage("s1", "Hi", "a.png")
        client.deleteChat("r1", "a.png", "chat")
        client.selectPersona("r2", "p.png", lockToChat = false)
        client.requestCharacters(fromServer = true)
        client.connectModel("r3")
        client.regenerateReply("r4", "a.png")
        client.createCharacter("r5", CharacterInput(fields = mapOf("name" to "Ash")))

        coVerify(exactly = 7) { gate.check(CommandOrigin.User) }
        coVerify(exactly = 0) { gate.check(CommandOrigin.App) }
    }

    @Test
    fun `reloadChat tells the page whether it may keep an open edit`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Allowed
        every { gate.isOnlyWriter() } returnsMany listOf(true, false)

        client.reloadChat()
        client.reloadChat(onlyIfChanged = true)

        assertEquals(
            listOf(
                "window.__ttBridge && window.__ttBridge.reloadChat(true,false);",
                "window.__ttBridge && window.__ttBridge.reloadChat(false,true);"
            ),
            scriptsRun()
        )
    }

    @Test
    fun `commands the app sends by itself are checked as app-started`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Allowed
        every { gate.isOnlyWriter() } returns false

        client.setAppState(true)
        client.reloadChat()
        client.requestPersonas(refreshPictures = true)
        client.countTokens("r1", "text")

        coVerify(exactly = 4) { gate.check(CommandOrigin.App) }
        coVerify(exactly = 0) { gate.check(CommandOrigin.User) }
    }

    @Test
    fun `the recent chats request is checked with the origin its caller gives`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Allowed

        client.requestRecentChats(CommandOrigin.User)
        client.requestRecentChats(CommandOrigin.App)

        coVerify(exactly = 1) { gate.check(CommandOrigin.User) }
        coVerify(exactly = 1) { gate.check(CommandOrigin.App) }
    }

    @Test
    fun `commands that only change the look are sent without a lease check`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Refused

        assertTrue(client.followPlace("Ada.png", "Ada - 1", place = null))
        client.setCleanMode(true)
        client.setPageTheme(PageTheme(dark = true, colors = emptyMap()))
        client.setTextScale(1.2)
        client.setShowEmotions(true)
        client.setVisualNovel(PageVisualNovel(immersion = false, full = false, top = 200, tint = "#252525"))
        client.setChatBackground(true)
        client.setChatBackground(true)

        coVerify(exactly = 0) { gate.check(any()) }
        assertEquals("the same again isn't sent", 7, scriptsRun().size)
    }

    @Test
    fun `the lease's own commands are sent without a lease check`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Refused

        client.useHere()
        client.onForeground()

        coVerify(exactly = 0) { gate.check(any()) }
        assertTrue(scriptsRun().size == 2)
    }

    @Test
    fun `starting an import needs the lease, but sending its pieces and cancelling it don't`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Refused
        assertFalse(client.startImport("ci1", "png"))
        assertFalse(client.sendImport("ci1", 4))
        assertTrue(scriptsRun().isEmpty())

        every { webView.evaluateJavascript(any(), any()) } answers { secondArg<ValueCallback<String>?>()?.onReceiveValue("true") }
        assertTrue(client.importPiece("ci1", 0, "AQID"))
        client.cancelImport("ci1")
        client.stopCardLorebook()
        assertTrue(client.voiceAudioPiece("v1", 0, "AQID"))
        client.voiceAudioDone("v1", null)
        client.stopVoiceNote()
        assertTrue(client.voiceNotePiece("v2", 0, "AQID"))
        client.cancelVoiceNote("v2")
        client.cancelVoiceText("v3")
        assertTrue(scriptsRun().size == 9)

        every { webView.evaluateJavascript(any(), any()) } answers { secondArg<ValueCallback<String>?>()?.onReceiveValue("null") }
        assertFalse(client.importPiece("ci1", 1, "BA=="))
    }

    @Test
    fun `extension install and update are checked as user-started`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Allowed
        val body = buildJsonObject { put("url", JsonPrimitive("u")) }

        assertTrue(client.installExtension("r1", body))
        assertTrue(client.updateExtension("r2", body))
        assertTrue(client.uninstallExtension("r3", body))

        coVerify(exactly = 3) { gate.check(CommandOrigin.User) }
        assertTrue(scriptsRun()[0].contains("__ttBridge.installExtension(\"r1\",{\"url\":\"u\"})"))
        assertTrue(scriptsRun()[1].contains("__ttBridge.updateExtension(\"r2\","))
        assertTrue(scriptsRun()[2].contains("__ttBridge.uninstallExtension(\"r3\","))
    }

    @Test
    fun `extension install or uninstall refused by the pre-check never reaches the page`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Refused

        assertFalse(client.installExtension("r1", JsonObject(emptyMap())))
        assertFalse(client.uninstallExtension("r2", JsonObject(emptyMap())))

        assertTrue(scriptsRun().isEmpty())
    }

    @Test
    fun `setExtensionReported is not gated and sends true`() = runTest {
        coEvery { gate.check(any()) } returns LeaseCheck.Refused

        assertTrue(client.setExtensionReported())

        coVerify(exactly = 0) { gate.check(any()) }
        assertTrue(scriptsRun().single().contains("__ttBridge.setExtensionReported(true)"))
    }
}
