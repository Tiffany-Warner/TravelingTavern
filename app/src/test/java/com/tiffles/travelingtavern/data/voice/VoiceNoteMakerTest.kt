package com.tiffles.travelingtavern.data.voice

import android.content.Context
import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.VoiceNoteAbout
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.FakeVoiceRepository.Companion.voices
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoices
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The maker reads and writes real files on the IO threads, so these tests wait in real time; only the 60 s
 * limit runs on the app scope's own test clock, which moves when a test says so.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceNoteMakerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val app = TestScope(UnconfinedTestDispatcher())
    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val reader: PhoneVoiceReader = mockk()
    private val store: PhoneVoiceStore = mockk { every { choices } returns MutableStateFlow(PhoneVoiceChoices(characters = mapOf("Theo.png" to "b"))) }
    private val speech = FakeSpeech()
    private val encoder = FakeEncoder()

    private val pieces = mutableListOf<ByteArray>()
    private val done = Channel<Pair<String, VoiceNoteAbout?>>(Channel.UNLIMITED)

    private class FakeSpeech : PhoneSpeech {
        val spoken = Channel<Pair<String, String>>(Channel.UNLIMITED)
        var gate: CompletableDeferred<Unit>? = null
        var fails = false
        var wasCancelled = false

        override suspend fun voices(): List<EngineVoice> = emptyList()

        override suspend fun speak(text: String, voiceId: String, wav: File) {
            wav.writeBytes(wavOf(ShortArray(1500) { 100 }))
            spoken.send(text to voiceId)
            try {
                gate?.await()
            } finally {
                wasCancelled = gate?.isCompleted == false
            }
            if (fails) throw PhoneSpeechException("no")
        }
    }

    private class FakeEncoder : AudioEncoder {
        var sound = ByteArray(VoiceNoteMaker.PIECE_BYTES + 10) { it.toByte() }

        override suspend fun encode(audio: WavAudio, target: File) = target.writeBytes(sound)
    }

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        coEvery { reader.read() } returns voices("a", "b")
        coEvery { client.voiceAudioPiece(any(), any(), any()) } answers {
            synchronized(pieces) { pieces += Base64.getDecoder().decode(thirdArg<String>()) }
            true
        }
        coEvery { client.voiceAudioDone(any(), any()) } answers { done.trySend(firstArg<String>() to secondArg()); true }
        val context: Context = mockk { every { cacheDir } returns folder.root }
        VoiceNoteMaker(bridge, client, speech, encoder, reader, store, VoiceFiles(context), app.backgroundScope).start()
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun page(type: String, body: String = "") = bridge.onRawMessage("""{"v":1,"type":"$type"$body}""")
    private fun ask(id: String = "r1", character: String = "Theo.png") =
        page("voiceMake", ""","requestId":"$id","characterId":"$character","text":"Hey."""")

    private fun <T> soon(block: suspend () -> T): T = runBlocking { withTimeout(10.seconds) { block() } }
    private fun nothingDone() = assertNull(runBlocking { withTimeoutOrNull(200.milliseconds) { done.receive() } })
    private fun leftovers() = File(folder.root, "voice-notes").listFiles().orEmpty().toList()

    @Test
    fun `reads with the character's voice and hands the file over in pieces, with what to note`() {
        ask()
        val (id, about) = soon { done.receive() }
        assertEquals("r1", id)
        assertEquals("Hey." to "b", soon { speech.spoken.receive() })
        assertEquals(2, pieces.size)
        assertEquals(encoder.sound.toList(), pieces.flatMap { it.toList() })
        assertEquals(VoiceNoteAbout(1.5, List(25) { 100 }, "phone:b"), about)
        assertEquals(emptyList<File>(), leftovers())
    }

    @Test
    fun `someone without their own voice gets the one for everyone`() {
        ask(character = "Mira.png")
        assertEquals("phone:a", soon { done.receive() }.second?.by)
    }

    @Test
    fun `a failure anywhere is answered with nothing, once`() {
        speech.fails = true
        ask("engine")
        assertEquals("engine" to null, soon { done.receive() })
        speech.fails = false

        coEvery { reader.read() } returns PhoneVoices(emptyList(), hasPhoneLanguage = false)
        ask("no voices")
        assertEquals("no voices" to null, soon { done.receive() })

        coEvery { reader.read() } throws PhoneSpeechException("no engine")
        ask("no engine")
        assertEquals("no engine" to null, soon { done.receive() })

        coEvery { reader.read() } returns voices("a")
        coEvery { client.voiceAudioPiece(any(), any(), any()) } returns false
        ask("page gone")
        assertEquals("page gone" to null, soon { done.receive() })
        nothingDone()
        assertEquals(emptyList<File>(), leftovers())
    }

    @Test
    fun `cancelled by the user, or forgotten by a page that loads again, it stops without an answer`() {
        listOf<() -> Unit>({ page("voiceCancel", ""","requestId":"r1"""") }, { page("ready") }).forEach { stop ->
            speech.gate = CompletableDeferred()
            ask()
            soon { speech.spoken.receive() }
            stop()
            nothingDone()
            assertEquals(true, speech.wasCancelled)
            assertEquals(emptyList<File>(), leftovers())
        }
    }

    @Test
    fun `after 60 seconds it gives up and says so`() {
        speech.gate = CompletableDeferred()
        ask()
        soon { speech.spoken.receive() }
        app.advanceTimeBy(VoiceNoteMaker.MAKE_LIMIT - 1.seconds)
        nothingDone()
        app.advanceTimeBy(2.seconds)
        assertEquals("r1" to null, soon { done.receive() })
        assertEquals(true, speech.wasCancelled)
    }

    @Test
    fun `another request is not touched by a cancel`() {
        speech.gate = CompletableDeferred()
        ask("r1")
        ask("r2")
        repeat(2) { soon { speech.spoken.receive() } }
        page("voiceCancel", ""","requestId":"r1"""")
        speech.gate?.complete(Unit)
        val (id, about) = soon { done.receive() }
        assertEquals("r2", id)
        assertNotNull(about)
        nothingDone()
    }
}
