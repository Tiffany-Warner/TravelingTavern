package com.tiffles.travelingtavern.data.repository

import android.content.Context
import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.voice.PhoneSpeech
import com.tiffles.travelingtavern.data.voice.PhoneSpeechException
import com.tiffles.travelingtavern.data.voice.PhoneVoiceReader
import com.tiffles.travelingtavern.data.voice.PhoneVoiceStore
import com.tiffles.travelingtavern.data.voice.SamplePlayer
import com.tiffles.travelingtavern.data.voice.VoiceFiles
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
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
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceRepositoryImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val reader: PhoneVoiceReader = mockk(relaxed = true)
    private val store: PhoneVoiceStore = mockk(relaxed = true)
    private val speech: PhoneSpeech = mockk()
    private val player: SamplePlayer = mockk()
    private val context: Context = mockk { every { cacheDir } answers { folder.root } }
    private var requestId = ""

    private val repository by lazy {
        VoiceRepositoryImpl(bridge, client, reader, store, speech, VoiceFiles(context), player, CoroutineScope(Dispatchers.Unconfined))
    }

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        coEvery { client.setVoiceService(any(), any()) } answers { requestId = firstArg(); true }
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun page(type: String, body: String = "") = bridge.onRawMessage("""{"v":1,"type":"$type"$body}""")

    @Test
    fun `the service is what the page says, unknown ones count as none`() {
        assertNull(repository.service.value)
        page("voiceSettings", ""","service":"phone"""")
        assertEquals(VoiceService.ThisPhone, repository.service.value)
        bridge.onPageStarted()
        assertEquals(VoiceService.ThisPhone, repository.service.value)
        page("voiceSettings", ""","service":"elevenlabs"""")
        assertEquals(VoiceService.None, repository.service.value)
        bridge.onPageState(PageState.Error(PageError.SignInRequired))
        assertNull(repository.service.value)
    }

    @Test
    fun `a change ends as the page says, and fails when it can't answer`() = runTest(UnconfinedTestDispatcher()) {
        val ends = mapOf(
            """"ok":true""" to VoiceServiceChange.Saved,
            """"ok":false,"error":"newer"""" to VoiceServiceChange.Newer,
            """"ok":false,"error":"failed"""" to VoiceServiceChange.Failed
        )
        ends.forEach { (answer, expected) ->
            val change = async { repository.setService(VoiceService.ThisPhone) }
            page("voiceSettingsResult", ""","requestId":"$requestId",$answer""")
            assertEquals(expected, change.await())
        }
        val reloaded = async { repository.setService(VoiceService.None) }
        page("ready")
        assertEquals(VoiceServiceChange.Failed, reloaded.await())

        val late = async { repository.setService(VoiceService.None) }
        advanceTimeBy(VoiceRepositoryImpl.SAVE_LIMIT + 1.seconds)
        assertEquals(VoiceServiceChange.Failed, late.await())

        coEvery { client.setVoiceService(any(), any()) } returns false
        assertEquals(VoiceServiceChange.Failed, repository.setService(VoiceService.None))
    }

    @Test
    fun `a sample is made once, and again after it couldn't be played`() = runBlocking {
        coEvery { speech.speak(any(), any(), any()) } answers { thirdArg<File>().writeText("sound") }
        coEvery { player.play(any(), any()) } returns true
        assertTrue(repository.playSample("a") {})
        assertTrue(repository.playSample("a") {})
        coVerify(exactly = 1) { speech.speak("Hi, it's me. Call me when you get this.", "a", any()) }

        coEvery { player.play(any(), any()) } returns false
        assertFalse(repository.playSample("a") {})
        coEvery { player.play(any(), any()) } returns true
        assertTrue(repository.playSample("a") {})
        coVerify(exactly = 2) { speech.speak(any(), "a", any()) }
    }

    @Test
    fun `a sample that wasn't made leaves nothing`() = runBlocking {
        coEvery { speech.speak(any(), any(), any()) } answers { thirdArg<File>().writeText("half"); throw PhoneSpeechException("no") }
        assertFalse(repository.playSample("a") {})
        assertTrue(folder.root.walk().none { it.isFile })
    }

    @Test
    fun `no voices, a full disk and leaving Chat`() = runBlocking {
        coEvery { reader.read() } throws PhoneSpeechException("no engine")
        assertTrue(repository.loadPhoneVoices().isFailure)
        coEvery { store.setEveryone(any()) } throws java.io.IOException("full")
        assertTrue(repository.chooseForEveryone("a").isFailure)
        assertTrue(repository.chooseForCharacter("Theo.png", null).isSuccess)
        repository.stopVoiceNote()
        coVerify { client.stopVoiceNote() }
    }
}
