package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.VoiceNoteAbout
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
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
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteChange
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteTap
import com.tiffles.travelingtavern.domain.model.voice.PlayingEnd
import com.tiffles.travelingtavern.domain.model.voice.RecordingResult
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.VoiceNoteSendResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import com.tiffles.travelingtavern.domain.repository.OwnVoiceNoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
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
 * [OwnVoiceNoteRepository] with the phone's microphone and speech recognition; the sending, a service's text and the
 * corrections go through the JS bridge (`voice-own.js`, `voice-to-text.js`, `voice-fix.js`). What was said is never logged.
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

    override suspend fun textOf(recording: VoiceRecording): HeardResult {
        val service = bridge.voiceSettings.value?.toText ?: TextService.ThisPhone
        return if (service == TextService.ThisPhone) phoneTextOf(recording) else serviceTextOf(recording)
    }

    private suspend fun phoneTextOf(recording: VoiceRecording): HeardResult = try {
        // Google's recognizer needs about half as long as the recording is, on a slow phone.
        withTimeoutOrNull(HEAR_LIMIT + recording.length) { speechToText.textOf(files.recordingFile(recording.id)) } ?: HeardResult.Failed
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Not turned into text: ${e.javaClass.simpleName}")
        HeardResult.Failed
    }

    /** What the service in use hears. It gets the recording as a WAV file, which every one of them takes. */
    private suspend fun serviceTextOf(recording: VoiceRecording): HeardResult {
        val requestId = UUID.randomUUID().toString()
        var answer: BridgeMessage.VoiceTextResult? = null
        try {
            if (!hand(requestId, recording, ".wav") { samples, wav -> samples.writeTo(wav) }) return HeardResult.Failed
            val limit = TEXT_LIMIT + recording.length * 2
            answer = askPage(limit, { it.requestId == requestId }) { client.turnIntoText(requestId, recording.length) }
            return when {
                answer?.ok != true -> HeardResult.Failed
                answer.text.isBlank() -> HeardResult.NoWords
                else -> HeardResult.Words(answer.text)
            }
        } finally {
            if (answer == null) scope.launch { client.cancelVoiceText(requestId) }
        }
    }

    override suspend fun send(chat: ChatRef, recording: VoiceRecording, words: String): VoiceNoteSendResult {
        val requestId = UUID.randomUUID().toString()
        var answer: BridgeMessage.VoiceNoteResult? = null
        try {
            if (!hand(requestId, recording, ".m4a", encoder::encode)) return VoiceNoteSendResult.NotSent
            val about = VoiceNoteAbout(recording.length.toDouble(DurationUnit.SECONDS), recording.wave)
            answer = askPage(SEND_LIMIT, { it.requestId == requestId }) { client.sendVoiceNote(requestId, chat, words, about) }
            return when {
                answer?.ok == true -> VoiceNoteSendResult.Sent
                answer?.error == "notConnected" -> VoiceNoteSendResult.NotConnected
                answer?.error == "loading" -> VoiceNoteSendResult.ChatLoading
                answer?.error == "notLoaded" -> VoiceNoteSendResult.ChatNotLoaded
                else -> VoiceNoteSendResult.NotSent
            }
        } finally {
            // Whatever the page still has of it goes; a message that is in the chat stays.
            if (answer == null) scope.launch { client.cancelVoiceNote(requestId) }
        }
    }

    /** Sends the page a command and waits for its answer. Null when it can't take it, is too late, or starts again: then it has forgotten the command. */
    private suspend inline fun <reified T : BridgeMessage> askPage(
        limit: Duration,
        crossinline isMine: (T) -> Boolean,
        noinline send: suspend () -> Boolean
    ): T? = withTimeoutOrNull(limit) {
        bridge.messages.sendAndAwait(send) { it == BridgeMessage.Ready || (it is T && isMine(it)) }
    } as? T

    /** Gives the page [recording] as a sound file of the kind [write] makes. */
    private suspend fun hand(
        requestId: String,
        recording: VoiceRecording,
        extension: String,
        write: suspend (WavAudio, File) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val sound = files.noteFile(extension)
        try {
            write(samplesOf(files.recordingFile(recording.id)), sound)
            sound.giveInPieces { index, base64 -> client.voiceNotePiece(requestId, index, base64) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Not handed over: ${e.javaClass.simpleName}")
            false
        } finally {
            sound.delete()
        }
    }

    override suspend fun play(recording: VoiceRecording, from: Duration, onPlayed: (Duration) -> Unit): PlayingEnd {
        val wav = files.noteFile(".wav")
        return try {
            withContext(Dispatchers.IO) { samplesOf(files.recordingFile(recording.id)).writeTo(wav) }
            player.playFrom(wav, from, onPlayed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Not played: ${e.javaClass.simpleName}")
            PlayingEnd.Failed
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { wav.delete() }
        }
    }

    override fun discard(recording: VoiceRecording) {
        scope.launch(Dispatchers.IO) { files.recordingFile(recording.id).delete() }
    }

    override val taps: Flow<OwnVoiceNoteTap> = bridge.messages.filterIsInstance<BridgeMessage.VoiceNoteTapped>().map { it.toDomain() }

    override suspend fun fixText(note: OwnVoiceNote, text: String, wantsReply: Boolean): OwnVoiceNoteChange =
        change(FIX_LIMIT) { client.fixVoiceNote(it, note, text, wantsReply) }

    override suspend fun delete(note: OwnVoiceNote): OwnVoiceNoteChange = change(DELETE_LIMIT) { client.deleteVoiceNote(it, note) }

    private suspend fun change(limit: Duration, send: suspend (requestId: String) -> Boolean): OwnVoiceNoteChange {
        val requestId = UUID.randomUUID().toString()
        val answer = askPage<BridgeMessage.VoiceFixResult>(limit, { it.requestId == requestId }) { send(requestId) }
        return answer?.toDomain() ?: OwnVoiceNoteChange.Failed
    }

    private fun samplesOf(file: File) = WavAudio.readSamples(file, RECORDING_RATE)

    internal companion object {
        val LONGEST = 2.minutes
        val SHORTEST = 1.seconds
        val HEAR_LIMIT = 60.seconds

        /** Each longer than the page's own limits, after which it answers. Both add twice the recording's length to this one. */
        val TEXT_LIMIT = 100.seconds
        val FIX_LIMIT = 90.seconds
        val DELETE_LIMIT = 150.seconds

        /**
         * The page answers by itself within about two minutes. Only a server that stops answering in the middle of
         * SillyTavern's own save takes longer, and then the message may be in the chat already.
         */
        val SEND_LIMIT = 5.minutes
        private const val TAG = "OwnVoiceNotes"
    }
}
