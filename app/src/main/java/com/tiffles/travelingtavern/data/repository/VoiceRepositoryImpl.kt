package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.voice.PhoneSpeech
import com.tiffles.travelingtavern.data.voice.PhoneVoiceReader
import com.tiffles.travelingtavern.data.voice.PhoneVoiceStore
import com.tiffles.travelingtavern.data.voice.SamplePlayer
import com.tiffles.travelingtavern.data.voice.VoiceFiles
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** [VoiceRepository]: the service through the JS bridge (`voice.js`), the voices from the phone's speech engine. */
@Singleton
class VoiceRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val reader: PhoneVoiceReader,
    private val store: PhoneVoiceStore,
    private val speech: PhoneSpeech,
    private val files: VoiceFiles,
    private val player: SamplePlayer,
    @param:ApplicationScope private val scope: CoroutineScope
) : VoiceRepository {

    override val service: StateFlow<VoiceService?> = bridge.voiceService
    override val choices: Flow<PhoneVoiceChoices> = store.choices
    override val phoneVoices: StateFlow<PhoneVoices?> = reader.latest

    override suspend fun setService(service: VoiceService): VoiceServiceChange {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(SAVE_LIMIT) {
            // A page that starts again has forgotten the request, so it will never answer it.
            bridge.messages.sendAndAwait({ client.setVoiceService(requestId, service) }) {
                it == BridgeMessage.Ready || (it is BridgeMessage.VoiceSettingsResult && it.requestId == requestId)
            }
        } as? BridgeMessage.VoiceSettingsResult
        return when {
            answer?.ok == true -> VoiceServiceChange.Saved
            answer?.error == "newer" -> VoiceServiceChange.Newer
            else -> VoiceServiceChange.Failed
        }
    }

    override suspend fun loadPhoneVoices(): Result<PhoneVoices> = trying("Voices not read") { reader.read() }

    override suspend fun chooseForEveryone(voiceId: String): Result<Unit> =
        trying("Voice not saved") { store.setEveryone(voiceId) }

    override suspend fun chooseForCharacter(characterId: String, voiceId: String?): Result<Unit> =
        trying("Voice not saved") { store.setCharacter(characterId, voiceId) }

    override suspend fun playSample(voiceId: String, onStarted: () -> Unit): Boolean = trying("Sample not played") {
        val file = withContext(Dispatchers.IO) { files.sampleFile(voiceId).also { if (!it.exists()) makeSample(voiceId, it) } }
        val played = player.play(file, onStarted)
        // Whatever was wrong with it, the next tap makes a new one.
        if (!played) withContext(Dispatchers.IO) { file.delete() }
        played
    }.getOrDefault(false)

    /** Made under another name first, so a sample that was cancelled halfway never counts as one. */
    private suspend fun makeSample(voiceId: String, file: File) {
        val unfinished = files.noteFile(".wav")
        try {
            withTimeoutOrNull(SAMPLE_LIMIT) { speech.speak(SAMPLE_TEXT, voiceId, unfinished) } ?: throw IOException("Too slow")
            if (!unfinished.renameTo(file)) throw IOException("Not kept")
        } finally {
            unfinished.delete()
        }
    }

    override fun stopVoiceNote() {
        scope.launch { client.stopVoiceNote() }
    }

    private suspend fun <T> trying(problem: String, block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "$problem: ${e.javaClass.simpleName}")
        Result.failure(e)
    }

    internal companion object {
        /** Longer than the page's own 30 s, after which it puts the old setting back and says so. */
        val SAVE_LIMIT = 35.seconds
        private val SAMPLE_LIMIT = 60.seconds
        private const val SAMPLE_TEXT = "Hi, it's me. Call me when you get this."
        private const val TAG = "VoiceRepository"
    }
}
