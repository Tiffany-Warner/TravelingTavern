package com.tiffles.travelingtavern.data.repository

import android.content.Context
import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.VoiceNoteAbout
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.voice.AudioEncoder
import com.tiffles.travelingtavern.data.voice.PIECE_BYTES
import com.tiffles.travelingtavern.data.voice.RECORDING_RATE
import com.tiffles.travelingtavern.data.voice.SamplePlayer
import com.tiffles.travelingtavern.data.voice.SpeechToText
import com.tiffles.travelingtavern.data.voice.VoiceFiles
import com.tiffles.travelingtavern.data.voice.VoiceRecorder
import com.tiffles.travelingtavern.data.voice.WavAudio
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteChange
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteTap
import com.tiffles.travelingtavern.domain.model.voice.PlayingEnd
import com.tiffles.travelingtavern.domain.model.voice.RecordingResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceNoteSendResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class OwnVoiceNoteRepositoryImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val player: SamplePlayer = mockk()
    private val context: Context = mockk { every { cacheDir } answers { folder.root } }
    private var hear: suspend () -> HeardResult = { HeardResult.Words("Hey") }
    private val speechToText = object : SpeechToText {
        override suspend fun textOf(recording: File) = hear()
    }
    private val encoder = object : AudioEncoder {
        override suspend fun encode(audio: WavAudio, target: File) = target.writeBytes(ByteArray(PIECE_BYTES + 1) { 7 })
    }

    /** Leaves [samples] samples as the recording, once it is stopped. */
    private var samples = RECORDING_RATE * 6
    private var recorderFails = false
    private val recorder = object : VoiceRecorder {
        override suspend fun record(target: File, limit: Duration, stop: Deferred<Unit>, onHeard: (Duration, Int) -> Unit) {
            assertEquals(OwnVoiceNoteRepositoryImpl.LONGEST, limit)
            target.writeBytes(ByteArray(samples * 2) { 1 })
            if (recorderFails) throw IOException("no")
            stop.await()
        }
    }
    private val repository by lazy {
        OwnVoiceNoteRepositoryImpl(bridge, client, recorder, speechToText, encoder, player, VoiceFiles(context), CoroutineScope(Dispatchers.Unconfined))
    }
    private val chat = ChatRef("Theo.png", "Theo - 1")
    private val stopped = CompletableDeferred(Unit)
    private var requestId = CompletableDeferred<String>()

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        coEvery { client.voiceNotePiece(any(), any(), any()) } returns true
        coEvery { client.sendVoiceNote(any(), any(), any(), any()) } answers { requestId.complete(firstArg()); true }
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun leftFiles() = File(folder.root, "voice-notes").listFiles().orEmpty().map { it.name }

    private suspend fun recorded(): VoiceRecording = (repository.record(stopped) { _, _ -> } as RecordingResult.Recorded).recording

    private fun page(type: String, body: String = "") = bridge.onRawMessage("""{"v":1,"type":"$type"$body}""")

    @Test
    fun `a recording has its length and wave, and stays until it is thrown away`() = runBlocking {
        val recording = recorded()
        assertEquals(6.seconds, recording.length)
        assertEquals(25, recording.wave.size)
        assertEquals(listOf("${recording.id}.pcm"), leftFiles())
        repository.discard(recording)
        withTimeout(5.seconds) { while (leftFiles().isNotEmpty()) delay(5.milliseconds) }
    }

    @Test
    fun `a recording that is too short, failed or was cancelled leaves no file behind`() = runBlocking {
        samples = RECORDING_RATE - 1
        assertEquals(RecordingResult.TooShort, repository.record(stopped) { _, _ -> })
        assertTrue(leftFiles().isEmpty())
        recorderFails = true
        assertEquals(RecordingResult.Failed, repository.record(stopped) { _, _ -> })
        assertTrue(leftFiles().isEmpty())

        recorderFails = false
        val running = launch(Dispatchers.IO) { repository.record(CompletableDeferred()) { _, _ -> } }
        withTimeout(5.seconds) { while (leftFiles().isEmpty()) delay(5.milliseconds) }
        running.cancelAndJoin()
        assertTrue(leftFiles().isEmpty())
    }

    @Test
    fun `speech recognition that breaks or never ends counts as failed`() = runTest {
        val recording = VoiceRecording("a", 10.seconds, emptyList())
        assertEquals("Hey", (repository.textOf(recording) as HeardResult.Words).text)
        hear = { throw SecurityException("no microphone") }
        assertEquals(HeardResult.Failed, repository.textOf(recording))

        hear = { CompletableDeferred<HeardResult>().await() }
        val late = async { repository.textOf(recording) }
        advanceTimeBy(OwnVoiceNoteRepositoryImpl.HEAR_LIMIT + 9.seconds)
        runCurrent()
        assertFalse(late.isCompleted)
        advanceTimeBy(2.seconds)
        assertEquals(HeardResult.Failed, late.await())
    }

    @Test
    fun `a voice note is sent in pieces and then with its text, and each answer is told apart`() = runBlocking {
        val pieces = mutableListOf<ByteArray>()
        coEvery { client.voiceNotePiece(any(), any(), any()) } answers { pieces += Base64.getDecoder().decode(thirdArg<String>()); true }
        val recording = recorded()
        val answers = mapOf(
            """"ok":true""" to VoiceNoteSendResult.Sent,
            """"ok":false,"error":"notConnected"""" to VoiceNoteSendResult.NotConnected,
            """"ok":false,"error":"loading"""" to VoiceNoteSendResult.ChatLoading,
            """"ok":false,"error":"notLoaded"""" to VoiceNoteSendResult.ChatNotLoaded,
            """"ok":false,"error":"busy"""" to VoiceNoteSendResult.NotSent
        )
        answers.forEach { (answer, expected) ->
            pieces.clear()
            requestId = CompletableDeferred()
            val sending = async { repository.send(chat, recording, "Hey") }
            val id = withTimeout(5.seconds) { requestId.await() }
            page("voiceNoteResult", ""","requestId":"another","ok":true""")
            page("voiceNoteResult", ""","requestId":"$id",$answer""")
            assertEquals(expected, withTimeout(5.seconds) { sending.await() })
            assertEquals(listOf(PIECE_BYTES, 1), pieces.map { it.size })
        }
        coVerify(exactly = answers.size) { client.sendVoiceNote(any(), chat, "Hey", VoiceNoteAbout(6.0, recording.wave)) }
        coVerify(exactly = 0) { client.cancelVoiceNote(any()) }
        assertEquals("the small file is gone, the recording isn't", listOf("${recording.id}.pcm"), leftFiles())
    }

    @Test
    fun `when sending is cancelled, interrupted or refused, the page drops the voice note it has`() = runBlocking {
        val recording = recorded()
        val sending = launch { repository.send(chat, recording, "Hey") }
        val id = withTimeout(5.seconds) { requestId.await() }
        sending.cancelAndJoin()
        coVerify(exactly = 1) { client.cancelVoiceNote(id) }

        requestId = CompletableDeferred()
        val reloaded = async { repository.send(chat, recording, "Hey") }
        withTimeout(5.seconds) { requestId.await() }
        page("ready")
        assertEquals(VoiceNoteSendResult.NotSent, withTimeout(5.seconds) { reloaded.await() })
        coVerify(exactly = 2) { client.cancelVoiceNote(any()) }

        coEvery { client.sendVoiceNote(any(), any(), any(), any()) } returns false
        assertEquals(VoiceNoteSendResult.NotSent, repository.send(chat, recording, "Hey"))
        coVerify(exactly = 3) { client.cancelVoiceNote(any()) }

        coEvery { client.voiceNotePiece(any(), any(), any()) } returns false
        assertEquals(VoiceNoteSendResult.NotSent, repository.send(chat, recording, "Hey"))
        coVerify(exactly = 4) { client.cancelVoiceNote(any()) }
        coVerify(exactly = 3) { client.sendVoiceNote(any(), any(), any(), any()) }
    }

    private fun serviceInUse(name: String = "groq") = page("voiceSettings", ""","service":"none","toText":"$name","textKeys":["$name"]""")

    @Test
    fun `a service gets the recording as a WAV file and what it heard counts`() = runBlocking {
        serviceInUse()
        hear = { error("not the phone") }
        val pieces = mutableListOf<ByteArray>()
        coEvery { client.voiceNotePiece(any(), any(), any()) } answers { pieces += Base64.getDecoder().decode(thirdArg<String>()); true }
        coEvery { client.turnIntoText(any(), any()) } answers { requestId.complete(firstArg()); true }
        val recording = recorded()
        val answers = mapOf(
            """"ok":true,"text":"Hey there"""" to "Hey there",
            """"ok":true,"text":""""" to HeardResult.NoWords,
            """"ok":false""" to HeardResult.Failed
        )
        answers.forEach { (answer, expected) ->
            pieces.clear()
            requestId = CompletableDeferred()
            val hearing = async { repository.textOf(recording) }
            val id = withTimeout(5.seconds) { requestId.await() }
            page("voiceTextResult", ""","requestId":"another","ok":true,"text":"No"""")
            page("voiceTextResult", ""","requestId":"$id",$answer""")
            val heard = withTimeout(5.seconds) { hearing.await() }
            assertEquals(expected, (heard as? HeardResult.Words)?.text ?: heard)
            val wav = File(folder.root, "got.wav").apply { writeBytes(pieces.reduce(ByteArray::plus)) }
            assertEquals(6.seconds, WavAudio.read(wav)?.length)
        }
        coVerify(exactly = 3) { client.turnIntoText(any(), 6.seconds) }
        coVerify(exactly = 0) { client.cancelVoiceText(any()) }
        assertEquals(listOf("${recording.id}.pcm"), leftFiles())
    }

    @Test
    fun `when a service's text is cancelled, interrupted or refused, the page drops the recording it has`() = runBlocking {
        serviceInUse("elevenlabs")
        coEvery { client.turnIntoText(any(), any()) } answers { requestId.complete(firstArg()); true }
        val recording = recorded()
        val hearing = launch { repository.textOf(recording) }
        val id = withTimeout(5.seconds) { requestId.await() }
        hearing.cancelAndJoin()
        coVerify(exactly = 1) { client.cancelVoiceText(id) }

        requestId = CompletableDeferred()
        val reloaded = async { repository.textOf(recording) }
        withTimeout(5.seconds) { requestId.await() }
        page("ready")
        assertEquals(HeardResult.Failed, withTimeout(5.seconds) { reloaded.await() })

        coEvery { client.voiceNotePiece(any(), any(), any()) } returns false
        assertEquals(HeardResult.Failed, repository.textOf(recording))
        coVerify(exactly = 3) { client.cancelVoiceText(any()) }
        coVerify(exactly = 2) { client.turnIntoText(any(), any()) }
    }

    @Test
    fun `taps on a voice note in the page are passed on with that voice note`() = runBlocking {
        val taps = mutableListOf<OwnVoiceNoteTap>()
        val watching = launch(Dispatchers.Unconfined) { repository.taps.collect { taps += it } }
        val note = OwnVoiceNote(chat, 3, "today", "Hey", isLatest = true, replyBy = "Theo")
        val body = ""","characterId":"Theo.png","chatFile":"Theo - 1","messageId":3,"sendDate":"today","text":"Hey""" + '"'
        page("voiceNoteTapped", "$body,\"action\":\"fix\",\"isLatest\":true,\"replyBy\":\"Theo\"")
        page("voiceNoteTapped", "$body,\"action\":\"again\",\"isLatest\":true,\"replyBy\":null")
        page("voiceNoteTapped", "$body,\"action\":\"other\",\"isLatest\":true")
        assertEquals(listOf(OwnVoiceNoteTap.FixText(note), OwnVoiceNoteTap.RecordAgain(note.copy(replyBy = null))), taps)
        watching.cancel()
    }

    @Test
    fun `changing and deleting a voice note end as the page says, or as failed without an answer`() = runBlocking {
        val note = OwnVoiceNote(chat, 3, "today", "Hey", isLatest = true, replyBy = "Theo")
        coEvery { client.fixVoiceNote(any(), any(), any(), any()) } answers { requestId.complete(firstArg()); true }
        coEvery { client.deleteVoiceNote(any(), any()) } answers { requestId.complete(firstArg()); true }
        val answers = mapOf(
            """"ok":true""" to OwnVoiceNoteChange.Done,
            """"ok":false,"error":"noReply"""" to OwnVoiceNoteChange.NoReply,
            """"ok":false,"error":"notConnected"""" to OwnVoiceNoteChange.NotConnected,
            """"ok":false,"error":"busy"""" to OwnVoiceNoteChange.Busy,
            """"ok":false,"error":"loading"""" to OwnVoiceNoteChange.Loading,
            """"ok":false,"error":"stale"""" to OwnVoiceNoteChange.Stale,
            """"ok":false,"error":"failed"""" to OwnVoiceNoteChange.Failed
        )
        answers.forEach { (answer, expected) ->
            listOf(suspend { repository.fixText(note, "Hi", wantsReply = true) }, suspend { repository.delete(note) }).forEach { change ->
                requestId = CompletableDeferred()
                val changing = async { change() }
                val id = withTimeout(5.seconds) { requestId.await() }
                page("voiceFixResult", ""","requestId":"$id",$answer""")
                assertEquals(expected, withTimeout(5.seconds) { changing.await() })
            }
        }
        coVerify(exactly = 7) { client.fixVoiceNote(any(), note, "Hi", true) }
        coEvery { client.deleteVoiceNote(any(), any()) } returns false
        assertEquals(OwnVoiceNoteChange.Failed, repository.delete(note))
    }

    @Test
    fun `playing a recording uses a temporary sound file that is deleted afterwards`() = runBlocking {
        val recording = recorded()
        var played: WavAudio? = null
        val places = mutableListOf<Duration>()
        coEvery { player.playFrom(any(), 2.seconds, any()) } answers {
            played = WavAudio.read(firstArg())
            thirdArg<(Duration) -> Unit>()(3.seconds)
            PlayingEnd.Interrupted
        }
        assertEquals(PlayingEnd.Interrupted, repository.play(recording, 2.seconds) { places += it })
        assertEquals(listOf(3.seconds), places)
        assertEquals(6.seconds, played?.length)
        assertEquals(listOf("${recording.id}.pcm"), leftFiles())
        assertEquals("its file is gone", PlayingEnd.Failed, repository.play(recording.copy(id = "gone"), Duration.ZERO) {})
    }
}
