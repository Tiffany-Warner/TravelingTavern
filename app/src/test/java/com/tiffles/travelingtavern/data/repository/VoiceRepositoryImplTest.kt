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
import com.tiffles.travelingtavern.data.voice.SampleDownloader
import com.tiffles.travelingtavern.data.voice.SamplePlayer
import com.tiffles.travelingtavern.data.voice.SoundTakenException
import com.tiffles.travelingtavern.data.voice.VoiceFiles
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceConnectResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailureException
import com.tiffles.travelingtavern.domain.model.voice.VoiceModel
import com.tiffles.travelingtavern.domain.model.voice.VoiceSampleFrom
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceRepositoryImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val reader: PhoneVoiceReader = mockk(relaxed = true) { every { latest } returns MutableStateFlow(null) }
    private val store: PhoneVoiceStore = mockk(relaxed = true) { every { choices } returns MutableStateFlow(VoiceChoices("onPhone")) }
    private val speech: PhoneSpeech = mockk()
    private val player: SamplePlayer = mockk()
    private val downloader: SampleDownloader = mockk()
    private val context: Context = mockk { every { cacheDir } answers { folder.root } }
    private var requestId = ""
    private val phoneVoice = Voice("a", 1, "English (US)")

    private val repository by lazy {
        VoiceRepositoryImpl(bridge, client, reader, store, speech, VoiceFiles(context), player, downloader, CoroutineScope(Dispatchers.Unconfined))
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
    fun `the voice service is the one the page reports, and an unknown one counts as none`() {
        assertNull(repository.service.value)
        page("voiceSettings", ""","service":"phone"""")
        assertEquals(VoiceService.ThisPhone, repository.service.value)
        bridge.onPageStarted()
        assertEquals(VoiceService.ThisPhone, repository.service.value)
        page("voiceSettings", ""","service":"elevenlabs"""")
        assertEquals(VoiceService.ElevenLabs, repository.service.value)
        page("voiceSettings", ""","service":"a new one"""")
        assertEquals(VoiceService.None, repository.service.value)
        bridge.onPageState(PageState.Error(PageError.SignInRequired))
        assertNull(repository.service.value)
    }

    @Test
    fun `the page tells who turns recordings into text, and which services have a key`() {
        page("voiceSettings", ""","service":"none"""")
        assertEquals(TextService.ThisPhone, repository.settings.value?.toText)
        page("voiceSettings", ""","service":"none","toText":"openai","textKeys":["groq","openai","a new one"]""")
        assertEquals(TextService.OpenAi, repository.settings.value?.toText)
        assertEquals(setOf(TextService.Groq, TextService.OpenAi), repository.settings.value?.textKeys)
        page("voiceSettings", ""","service":"none","toText":"a new one"""")
        assertEquals(TextService.ThisPhone, repository.settings.value?.toText)
    }

    @Test
    fun `changing the service for recordings gets more time than other voice settings`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.setTextService(any(), any(), any()) } answers { requestId = firstArg(); true }
        val change = async { repository.setTextService(TextService.Groq, "abc") }
        advanceTimeBy(VoiceRepositoryImpl.SAVE_LIMIT + 1.seconds)
        page("voiceSettingsResult", ""","requestId":"$requestId","ok":true""")
        assertEquals(VoiceServiceChange.Saved, change.await())
        coVerify(exactly = 1) { client.setTextService(any(), TextService.Groq, "abc") }
        val late = async { repository.setTextService(TextService.Groq) }
        advanceTimeBy(VoiceRepositoryImpl.TEXT_SERVICE_LIMIT + 1.seconds)
        assertEquals(VoiceServiceChange.Failed, late.await())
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
    fun `a voice sample is made once and then reused, and made again when it couldn't be played`() = runBlocking {
        coEvery { speech.speak(any(), any(), any()) } answers { thirdArg<File>().writeText("sound") }
        coEvery { player.play(any(), any()) } returns true
        assertNull(repository.playSample(phoneVoice) {})
        assertNull(repository.playSample(phoneVoice) {})
        coVerify(exactly = 1) { speech.speak("Hi, it's me. Call me when you get this.", "a", any()) }

        coEvery { player.play(any(), any()) } returns false
        assertEquals(VoiceFailure.Failed, repository.playSample(phoneVoice) {})
        coEvery { player.play(any(), any()) } returns true
        assertNull(repository.playSample(phoneVoice) {})
        coVerify(exactly = 2) { speech.speak(any(), "a", any()) }

        // During a call nothing is wrong with the file, and a new one may cost credits.
        coEvery { player.play(any(), any()) } throws SoundTakenException()
        assertEquals(VoiceFailure.SoundTaken, repository.playSample(phoneVoice) {})
        coEvery { player.play(any(), any()) } returns true
        assertNull(repository.playSample(phoneVoice) {})
        coVerify(exactly = 2) { speech.speak(any(), "a", any()) }
    }

    @Test
    fun `another ElevenLabs account's voices are read, though the settings look the same`() = runTest(UnconfinedTestDispatcher()) {
        use("elevenlabs")
        var name = "Rachel"
        coEvery { client.requestVoiceList(any()) } answers {
            page("voiceList", ""","requestId":"${firstArg<String>()}","ok":true,"voices":[{"id":"r","name":"$name","key":"k"}]""")
            true
        }
        repository.loadVoices()
        assertEquals("Rachel", repository.voices.value?.all?.single()?.name)
        name = "Adam"
        coEvery { client.connectVoiceService(any(), any(), any(), any()) } answers {
            page("voiceConnectResult", ""","requestId":"${firstArg<String>()}","ok":true""")
            true
        }
        assertEquals(VoiceConnectResult.Connected, repository.connect(VoiceService.ElevenLabs, VoiceServiceForm(), "key"))
        assertEquals("Adam", repository.voices.value?.all?.single()?.name)

        // The page tells of another quality only after its voices were read.
        page("voiceSettings", ""","service":"elevenlabs","quality":"natural"""")
        assertEquals("Adam", repository.voices.value?.all?.single()?.name)

        // After a switch the new settings make whoever shows the voices read them.
        use("kokoro")
        repository.connect(VoiceService.ElevenLabs, VoiceServiceForm(), "key")
        coVerify(exactly = 2) { client.requestVoiceList(any()) }
    }

    @Test
    fun `a sample that failed halfway leaves no file behind`() = runBlocking {
        coEvery { speech.speak(any(), any(), any()) } answers { thirdArg<File>().writeText("half"); throw PhoneSpeechException("no") }
        assertEquals(VoiceFailure.Failed, repository.playSample(phoneVoice) {})
        assertTrue(folder.root.walk().none { it.isFile })
    }

    @Test
    fun `a phone without voices and a full disk count as failures, and leaving Chat stops the sound`() = runBlocking {
        coEvery { reader.read() } throws PhoneSpeechException("no engine")
        assertTrue(repository.loadPhoneVoices().isFailure)
        coEvery { store.setEveryone(any()) } throws java.io.IOException("full")
        assertEquals(VoiceServiceChange.Failed, repository.chooseForEveryone("a"))
        assertEquals(VoiceServiceChange.Saved, repository.chooseForCharacter("Theo.png", null))
        coVerify { store.setCharacter("Theo.png", VoiceChoices.DEFAULT_VOICE) }
        repository.stopVoiceNote()
        coVerify { client.stopVoiceNote() }
    }

    // Voice services

    private fun use(service: String, more: String = "") = page("voiceSettings", ""","service":"$service"$more""")

    private val soundBase64 = Base64.getEncoder().encodeToString("sound".toByteArray())

    @Test
    fun `a service's voices and choices come from the page, and are dropped when the setup changes`() = runTest(UnconfinedTestDispatcher()) {
        use("elevenlabs", ""","everyone":"r","characters":{"Theo.png":"s"}""")
        assertEquals(VoiceChoices("r", mapOf("Theo.png" to "s")), repository.choices.first())
        coEvery { client.requestVoiceList(any()) } answers { requestId = firstArg(); true }
        val loading = async { repository.loadVoices() }
        page(
            "voiceList",
            ""","requestId":"$requestId","ok":true,"voices":[
                {"id":"r","name":"Rachel","detail":"American, female","sample":"https://samples.example/r.mp3","key":"k1"},
                {"id":"s","name":"Mine","detail":"","sample":null,"key":"k2"}]"""
        )
        val voices = loading.await().getOrThrow()
        assertEquals(Voice("r", 1, "American, female", "Rachel", VoiceSampleFrom.Ready("k1", "https://samples.example/r.mp3")), voices.all[0])
        assertEquals(VoiceSampleFrom.Missing, voices.all[1].sample)
        assertEquals(voices, repository.voices.value)
        use("elevenlabs", ""","quality":"natural"""")
        assertEquals(voices, repository.voices.value)
        use("kokoro")
        assertNull(repository.voices.value)
        use("phone")
        assertEquals("onPhone", repository.choices.first().everyone)
    }

    @Test
    fun `who answers in voice is saved in SillyTavern, with the phone's voices too`() = runTest(UnconfinedTestDispatcher()) {
        use("phone", ""","answersInVoice":["Theo.png"]""")
        assertEquals(setOf("Theo.png"), repository.settings.value?.answersInVoice)
        coEvery { client.setAnswersInVoice(any(), any(), any()) } answers { requestId = firstArg(); true }
        val change = async { repository.setAnswersInVoice("Theo.png", false) }
        page("voiceSettingsResult", ""","requestId":"$requestId","ok":true""")
        assertEquals(VoiceServiceChange.Saved, change.await())
        coVerify(exactly = 1) { client.setAnswersInVoice(any(), "Theo.png", false) }
    }

    @Test
    fun `a service's choice is saved in SillyTavern, the phone's on the phone`() = runTest(UnconfinedTestDispatcher()) {
        use("kokoro")
        coEvery { client.chooseServiceVoice(any(), any(), any()) } answers { requestId = firstArg(); true }
        val change = async { repository.chooseForCharacter("Theo.png", "bm_lewis") }
        page("voiceSettingsResult", ""","requestId":"$requestId","ok":false,"error":"newer"""")
        assertEquals(VoiceServiceChange.Newer, change.await())
        coVerify { client.chooseServiceVoice(any(), "Theo.png", "bm_lewis") }
        coVerify(exactly = 0) { store.setCharacter(any(), any()) }
        use("phone")
        assertEquals(VoiceServiceChange.Saved, repository.chooseForEveryone("a"))
        coVerify { store.setEveryone("a") }
    }

    @Test
    fun `Connect ends as the page says, and its sample is there for the first Play`() = runBlocking {
        coEvery { client.connectVoiceService(any(), any(), any(), any()) } answers {
            page("voiceConnectResult", ""","requestId":"${firstArg<String>()}","ok":true,"sampleKey":"k","audio":"$soundBase64"""")
            true
        }
        assertEquals(VoiceConnectResult.Connected, repository.connect(VoiceService.Kokoro, VoiceServiceForm(), ""))
        use("kokoro")
        coEvery { player.play(any(), any()) } answers { firstArg<File>().readText() == "sound" }
        assertNull(repository.playSample(Voice("af_heart", 1, "", "Heart", VoiceSampleFrom.Made("k"))) {})
        coVerify(exactly = 0) { client.makeVoiceSample(any(), any()) }

        val problems = mapOf(
            "failed" to VoiceConnectResult.Failed, "notLocal" to VoiceConnectResult.NotLocal,
            "maybeBlocked" to VoiceConnectResult.MaybeBlocked, "newer" to VoiceConnectResult.Newer, "notSaved" to VoiceConnectResult.NotSaved
        )
        problems.forEach { (error, expected) ->
            coEvery { client.connectVoiceService(any(), any(), any(), any()) } answers {
                page("voiceConnectResult", ""","requestId":"${firstArg<String>()}","ok":false,"error":"$error"""")
                true
            }
            assertEquals(expected, repository.connect(VoiceService.Other, VoiceServiceForm(), "key"))
        }
        coVerify(exactly = 0) { client.cancelVoiceRequest(any()) }
    }

    @Test
    fun `cancelling Connect tells the page to stop waiting`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.connectVoiceService(any(), any(), any(), any()) } answers { requestId = firstArg(); true }
        val given = launch { repository.connect(VoiceService.ElevenLabs, VoiceServiceForm(), "key") }
        given.cancelAndJoin()
        coVerify(exactly = 1) { client.cancelVoiceRequest(requestId) }

        val slow = async { repository.connect(VoiceService.ElevenLabs, VoiceServiceForm(), "key") }
        advanceTimeBy(60.seconds + VoiceRepositoryImpl.CONNECT_EXTRA + 1.seconds)
        assertEquals(VoiceConnectResult.Failed, slow.await())
        coVerify(exactly = 1) { client.cancelVoiceRequest(requestId) }

        val reloaded = async { repository.connect(VoiceService.ElevenLabs, VoiceServiceForm(), "key") }
        page("ready")
        assertEquals(VoiceConnectResult.Failed, reloaded.await())
    }

    @Test
    fun `samples of a service - made once by the page, or fetched when it has them`() = runBlocking {
        use("openrouter")
        coEvery { player.play(any(), any()) } returns true
        coEvery { client.makeVoiceSample(any(), "Kore") } answers {
            page("voiceSample", ""","requestId":"${firstArg<String>()}","ok":true,"audio":"$soundBase64"""")
            true
        }
        val kore = Voice("Kore", 1, "", "Kore", VoiceSampleFrom.Made("k"))
        assertNull(repository.playSample(kore) {})
        assertNull(repository.playSample(kore) {})
        coVerify(exactly = 1) { client.makeVoiceSample(any(), "Kore") }

        coEvery { client.makeVoiceSample(any(), "Puck") } answers { page("voiceSample", ""","requestId":"${firstArg<String>()}","ok":false"""); true }
        assertEquals(VoiceFailure.Failed, repository.playSample(Voice("Puck", 2, "", "Puck", VoiceSampleFrom.Made("p"))) {})

        use("elevenlabs")
        coEvery { downloader.download("https://samples.example/r.mp3", any()) } answers { secondArg<File>().writeText("sound") }
        assertNull(repository.playSample(Voice("r", 1, "", "Rachel", VoiceSampleFrom.Ready("r", "https://samples.example/r.mp3"))) {})
        assertEquals(VoiceFailure.Failed, repository.playSample(Voice("s", 2, "", "Mine", VoiceSampleFrom.Missing)) {})
        coVerify(exactly = 2) { client.makeVoiceSample(any(), any()) }
        coVerify(exactly = 0) { speech.speak(any(), any(), any()) }
    }

    @Test
    fun `playing a sample reports when it starts and whether the volume is off`() = runBlocking {
        coEvery { speech.speak(any(), any(), any()) } answers { thirdArg<File>().writeText("sound") }
        val started = mutableListOf<Boolean>()
        for (isVolumeOff in listOf(false, true)) {
            coEvery { player.play(any(), any()) } answers { secondArg<(Boolean) -> Unit>()(isVolumeOff); true }
            assertNull(repository.playSample(phoneVoice) { started += it })
        }
        assertEquals(listOf(false, true), started)
    }

    @Test
    fun `a tap on a card's setup button is passed on, an unknown one isn't`() = runTest(UnconfinedTestDispatcher()) {
        var taps = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.setUpTaps.collect { taps++ } }
        page("voiceSetUpTapped", ""","action":"check"""")
        page("voiceSetUpTapped", ""","action":"key"""")
        page("voiceSetUpTapped", ""","action":"new one"""")
        assertEquals(2, taps)
    }

    @Test
    fun `each reason a sample or a list of voices failed is told apart`() = runBlocking {
        use("elevenlabs")
        val reasons = mapOf(
            ""","error":"unreached"""" to VoiceFailure.Unreached, ""","error":"maybeBlocked"""" to VoiceFailure.MaybeBlocked,
            ""","error":"noKey"""" to VoiceFailure.NoKey, ""","error":"refused"""" to VoiceFailure.Refused,
            ""","error":"failed"""" to VoiceFailure.Failed, ""","error":"new one"""" to VoiceFailure.Failed, "" to VoiceFailure.Failed
        )
        reasons.forEach { (error, expected) ->
            coEvery { client.makeVoiceSample(any(), any()) } answers { page("voiceSample", ""","requestId":"${firstArg<String>()}","ok":false$error"""); true }
            assertEquals(expected, repository.playSample(Voice("r", 1, "", "Rachel", VoiceSampleFrom.Made("r"))) {})
            coEvery { client.requestVoiceList(any()) } answers { page("voiceList", ""","requestId":"${firstArg<String>()}","ok":false$error"""); true }
            assertEquals(expected, (repository.loadVoices().exceptionOrNull() as VoiceFailureException).why)
        }
        coVerify(exactly = reasons.size) { client.makeVoiceSample(any(), any()) }
        assertTrue(folder.root.walk().none { it.isFile })
    }

    @Test
    fun `OpenRouter's voice models are read from the page`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.requestVoiceModels(any()) } answers { requestId = firstArg(); true }
        val loading = async { repository.loadModels() }
        page("voiceModels", ""","requestId":"$requestId","ok":true,"models":[{"id":"a","name":"Model A","hasVoices":false}]""")
        assertEquals(listOf(VoiceModel("a", "Model A", hasVoices = false)), loading.await().getOrThrow())
        val failing = async { repository.loadModels() }
        page("voiceModels", ""","requestId":"$requestId","ok":false""")
        assertTrue(failing.await().isFailure)
    }
}
