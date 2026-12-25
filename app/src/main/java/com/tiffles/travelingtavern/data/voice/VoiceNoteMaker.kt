package com.tiffles.travelingtavern.data.voice

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.VoiceNoteAbout
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

/**
 * Makes the audio of a character's voice note when the page asks for it (the first tap on Play), with this phone's
 * voices, and hands it over in pieces. One try per request; a request the page has given up, or that a reload made
 * the page forget, stops. What is read is never logged, and nothing stays on the phone.
 */
@Singleton
class VoiceNoteMaker @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val speech: PhoneSpeech,
    private val encoder: AudioEncoder,
    private val voices: PhoneVoiceReader,
    private val store: PhoneVoiceStore,
    private val files: VoiceFiles,
    @param:ApplicationScope private val scope: CoroutineScope
) {
    /** Main thread only: the scope's dispatcher. */
    private val jobs = mutableMapOf<String, Job>()

    fun start() {
        scope.launch { files.deleteLeftovers() }
        scope.launch {
            bridge.messages.collect { message ->
                when (message) {
                    is BridgeMessage.VoiceMake -> make(message)
                    is BridgeMessage.VoiceCancel -> jobs[message.requestId]?.cancel()
                    BridgeMessage.Ready -> jobs.values.toList().forEach { it.cancel() }
                    else -> Unit
                }
            }
        }
    }

    private fun make(request: BridgeMessage.VoiceMake) {
        val job = scope.launch {
            val about = withTimeoutOrNull(MAKE_LIMIT) { attempt(request) }
            client.voiceAudioDone(request.requestId, about)
        }
        jobs[request.requestId] = job
        job.invokeOnCompletion { jobs.remove(request.requestId, job) }
    }

    /** Null when it couldn't be made. */
    private suspend fun attempt(request: BridgeMessage.VoiceMake): VoiceNoteAbout? = try {
        val voice = voices.read().forCharacter(request.characterId, store.choices.first())
        if (voice == null) failed("no voices") else makeWith(voice, request)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        failed(e.javaClass.simpleName)
    }

    private suspend fun makeWith(voice: PhoneVoice, request: BridgeMessage.VoiceMake): VoiceNoteAbout? = withContext(Dispatchers.IO) {
        val wav = files.noteFile(".wav")
        val m4a = files.noteFile(".m4a")
        try {
            speech.speak(request.text, voice.id, wav)
            val audio = WavAudio.read(wav) ?: return@withContext failed("unreadable sound")
            encoder.encode(audio, m4a)
            if (give(request.requestId, m4a)) {
                VoiceNoteAbout(audio.length.toDouble(DurationUnit.SECONDS), audio.wave(WAVE_BARS), BY_PHONE + voice.id)
            } else {
                failed("the page didn't take it")
            }
        } finally {
            withContext(NonCancellable) {
                wav.delete()
                m4a.delete()
            }
        }
    }

    private suspend fun give(requestId: String, file: File): Boolean {
        val bytes = file.readBytes()
        val starts = bytes.indices step PIECE_BYTES
        starts.forEachIndexed { index, from ->
            val piece = bytes.copyOfRange(from, minOf(from + PIECE_BYTES, bytes.size))
            if (!client.voiceAudioPiece(requestId, index, Base64.getEncoder().encodeToString(piece))) return false
        }
        return bytes.isNotEmpty()
    }

    private fun failed(reason: String): VoiceNoteAbout? {
        Log.w(TAG, "Voice note not made: $reason")
        return null
    }

    internal companion object {
        /** Shorter than the page's own limit, so the page hears about it. */
        val MAKE_LIMIT = 60.seconds
        const val WAVE_BARS = 25
        const val PIECE_BYTES = 256 * 1024
        private const val BY_PHONE = "phone:"
        private const val TAG = "VoiceNoteMaker"
    }
}
