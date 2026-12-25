package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.VoiceNoteAbout
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.voice.AudioEncoder
import com.tiffles.travelingtavern.data.voice.RECORDING_RATE
import com.tiffles.travelingtavern.data.voice.SamplePlayer
import com.tiffles.travelingtavern.data.voice.SpeechToText
import com.tiffles.travelingtavern.data.voice.VoiceFiles
import com.tiffles.travelingtavern.data.voice.VoiceNoteMaker.Companion.WAVE_BARS
import com.tiffles.travelingtavern.data.voice.VoiceRecorder
import com.tiffles.travelingtavern.data.voice.WavAudio
import com.tiffles.travelingtavern.data.voice.giveInPieces
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import com.tiffles.travelingtavern.domain.model.voice.RecordingResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceNoteSendResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import com.tiffles.travelingtavern.domain.repository.OwnVoiceNoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

/**
 * [OwnVoiceNoteRepository] with the phone's microphone and speech recognition; the sending goes through the JS bridge
 * (`voice-own.js`). What was said is never logged.
 */
@Singleton
class OwnVoiceNoteRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val recorder: VoiceRecorder,
    private val speechToText: SpeechToText,
    private val encoder: AudioEncoder,
    private val player: SamplePlayer,
    private val files: VoiceFiles,
    @param:ApplicationScope private val scope: CoroutineScope
) : OwnVoiceNoteRepository {

    override suspend fun record(stop: Deferred<Unit>, onHeard: (Duration, Int) -> Unit): RecordingResult {
        val id = UUID.randomUUID().toString()
        val file = files.recordingFile(id)
        var recording: VoiceRecording? = null
        try {
            recorder.record(file, LONGEST, stop, onHeard)
            val audio = withContext(Dispatchers.IO) { samplesOf(file) }
            if (audio.length < SHORTEST) return RecordingResult.TooShort
            recording = VoiceRecording(id, audio.length, audio.wave(WAVE_BARS))
            return RecordingResult.Recorded(recording)
        } catch (e: CancellationException) {
            recording = null
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Not recorded: ${e.javaClass.simpleName}")
            return RecordingResult.Failed
        } finally {
            if (recording == null) withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
    }

    override suspend fun textOf(recording: VoiceRecording): HeardResult = try {
        // Google's recognizer needs about half as long as the recording is, on a slow phone.
        withTimeoutOrNull(HEAR_LIMIT + recording.length) { speechToText.textOf(files.recordingFile(recording.id)) } ?: HeardResult.Failed
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Not turned into text: ${e.javaClass.simpleName}")
        HeardResult.Failed
    }

    override suspend fun send(chat: ChatRef, recording: VoiceRecording, words: String): VoiceNoteSendResult {
        val requestId = UUID.randomUUID().toString()
        var answer: BridgeMessage.VoiceNoteResult? = null
        try {
            if (!hand(requestId, recording)) return VoiceNoteSendResult.NotSent
            val about = VoiceNoteAbout(recording.length.toDouble(DurationUnit.SECONDS), recording.wave)
            answer = withTimeoutOrNull(SEND_LIMIT) {
                bridge.messages.sendAndAwait({ client.sendVoiceNote(requestId, chat, words, about) }) {
                    // A page that starts again has forgotten the note.
                    it == BridgeMessage.Ready || (it is BridgeMessage.VoiceNoteResult && it.requestId == requestId)
                }
            } as? BridgeMessage.VoiceNoteResult
            return when {
                answer?.ok == true -> VoiceNoteSendResult.Sent
                answer?.error == "notConnected" -> VoiceNoteSendResult.NotConnected
                else -> VoiceNoteSendResult.NotSent
            }
        } finally {
            // Whatever the page still has of it goes; a message that is in the chat stays.
            if (answer == null) scope.launch { client.cancelVoiceNote(requestId) }
        }
    }

    /** Gives the page [recording] as a small sound file. */
    private suspend fun hand(requestId: String, recording: VoiceRecording): Boolean = withContext(Dispatchers.IO) {
        val m4a = files.noteFile(".m4a")
        try {
            encoder.encode(samplesOf(files.recordingFile(recording.id)), m4a)
            m4a.giveInPieces { index, base64 -> client.voiceNotePiece(requestId, index, base64) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Not handed over: ${e.javaClass.simpleName}")
            false
        } finally {
            m4a.delete()
        }
    }

    override suspend fun play(recording: VoiceRecording): Boolean {
        val wav = files.noteFile(".wav")
        return try {
            withContext(Dispatchers.IO) { samplesOf(files.recordingFile(recording.id)).writeTo(wav) }
            player.play(wav) {}
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Not played: ${e.javaClass.simpleName}")
            false
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { wav.delete() }
        }
    }

    override fun discard(recording: VoiceRecording) {
        scope.launch(Dispatchers.IO) { files.recordingFile(recording.id).delete() }
    }

    private fun samplesOf(file: File) = WavAudio.readSamples(file, RECORDING_RATE)

    internal companion object {
        val LONGEST = 2.minutes
        val SHORTEST = 1.seconds
        val HEAR_LIMIT = 60.seconds

        /**
         * The page answers by itself within about two minutes. Only a server that stops answering in the middle of
         * SillyTavern's own save takes longer, and then the message may be in the chat already.
         */
        val SEND_LIMIT = 5.minutes
        private const val TAG = "OwnVoiceNotes"
    }
}
