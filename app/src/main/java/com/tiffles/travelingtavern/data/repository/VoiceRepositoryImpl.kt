package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.bridge.mappers.voiceFailureOf
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.voice.PhoneSpeech
import com.tiffles.travelingtavern.data.voice.PhoneVoiceReader
import com.tiffles.travelingtavern.data.voice.PhoneVoiceStore
import com.tiffles.travelingtavern.data.voice.SampleDownloader
import com.tiffles.travelingtavern.data.voice.SamplePlayer
import com.tiffles.travelingtavern.data.voice.SoundTakenException
import com.tiffles.travelingtavern.data.voice.VoiceFiles
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceConnectResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailureException
import com.tiffles.travelingtavern.domain.model.voice.VoiceModel
import com.tiffles.travelingtavern.domain.model.voice.VoiceSampleFrom
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import com.tiffles.travelingtavern.domain.model.voice.VoiceSettings
import com.tiffles.travelingtavern.domain.model.voice.VoiceSetup
import com.tiffles.travelingtavern.domain.model.voice.Voices
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * [VoiceRepository]: the settings and the voice services through the JS bridge (`voice.js`, `voice-services.js`),
 * This phone's voices from its speech engine.
 */
@Singleton
class VoiceRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val reader: PhoneVoiceReader,
    private val store: PhoneVoiceStore,
    private val speech: PhoneSpeech,
    private val files: VoiceFiles,
    private val player: SamplePlayer,
    private val downloader: SampleDownloader,
    @param:ApplicationScope private val scope: CoroutineScope
) : VoiceRepository {

    /** A voice service's voices, with the setup they belong to. */
    private val serviceVoices = MutableStateFlow<Pair<VoiceSetup, Voices>?>(null)

    override val settings: StateFlow<VoiceSettings?> = bridge.voiceSettings

    override val service: StateFlow<VoiceService?> =
        settings.map { it?.setup?.service }.stateIn(scope, SharingStarted.Eagerly, settings.value?.setup?.service)

    override val choices: Flow<VoiceChoices> = combine(settings, store.choices) { settings, onPhone ->
        if (settings?.setup?.service?.isOutsidePhone == true) settings.choices else onPhone
    }

    override val voices: StateFlow<Voices?> = combine(settings, reader.latest, serviceVoices) { settings, onPhone, ofService ->
        val setup = settings?.setup
        if (setup?.service?.isOutsidePhone == true) ofService?.takeIf { it.first.hasVoicesOf(setup) }?.second else onPhone
    }.stateIn(scope, SharingStarted.Eagerly, null)

    override suspend fun setService(service: VoiceService): VoiceServiceChange = change { client.setVoiceService(it, service) }

    override suspend fun setTextService(service: TextService, key: String): VoiceServiceChange =
        change(TEXT_SERVICE_LIMIT) { client.setTextService(it, service, key) }

    override suspend fun connect(service: VoiceService, form: VoiceServiceForm, key: String): VoiceConnectResult {
        val answer = ask<BridgeMessage.VoiceConnectResult>(limitOf(service) + CONNECT_EXTRA, { it.requestId }) {
            client.connectVoiceService(it, service, form, key)
        } ?: return VoiceConnectResult.Failed
        // Already paid for, so the first voice's Play has it.
        if (answer.ok && answer.sampleKey != null && answer.audio != null) {
            trying("Sample not kept") { withContext(Dispatchers.IO) { keepSample(answer.sampleKey) { it.writeSound(answer.audio) } } }
        }
        if (answer.ok && service == VoiceService.ElevenLabs && settings.value?.setup?.service == service) {
            // Another account has other voices, though the settings look the same. A new service's are read by who shows them.
            serviceVoices.value = null
            scope.launch { loadVoices() }
        }
        return answer.toDomain()
    }

    override suspend fun loadModels(): Result<List<VoiceModel>> = trying("Models not read") {
        val answer = ask<BridgeMessage.VoiceModels>(LIST_LIMIT, { it.requestId }) { client.requestVoiceModels(it) }
        if (answer?.ok != true) throw IOException("No answer")
        answer.models.map { VoiceModel(it.id, it.name, it.hasVoices) }
    }

    override suspend fun loadVoices(): Result<Voices> = trying("Voices not read") {
        val setup = withTimeoutOrNull(LIST_LIMIT) { settings.filterNotNull().first() }?.setup ?: throw IOException("No settings")
        if (setup.service.isOutsidePhone) readServiceVoices(setup) else reader.read()
    }

    /** The same voices to pick from. ElevenLabs has them in either quality; the page may tell of a new one only after its voices were read. */
    private fun VoiceSetup.hasVoicesOf(other: VoiceSetup) = this == other.copy(form = other.form.copy(quality = form.quality))

    private suspend fun readServiceVoices(setup: VoiceSetup): Voices {
        val answer = ask<BridgeMessage.VoiceList>(LIST_LIMIT, { it.requestId }) { client.requestVoiceList(it) }
        if (answer?.ok != true) throw VoiceFailureException(voiceFailureOf(answer?.error))
        return answer.toDomain(setup.service).also { serviceVoices.value = setup to it }
    }

    override suspend fun loadPhoneVoices(): Result<Voices> = trying("Voices not read") { reader.read() }

    override suspend fun chooseForEveryone(voiceId: String): VoiceServiceChange =
        choose(null, voiceId) { store.setEveryone(voiceId) }

    override suspend fun chooseForCharacter(characterId: String, voiceId: String?): VoiceServiceChange =
        (voiceId ?: VoiceChoices.DEFAULT_VOICE).let { choice -> choose(characterId, choice) { store.setCharacter(characterId, choice) } }

    override suspend fun setAnswersInVoice(characterId: String, isOn: Boolean): VoiceServiceChange =
        change { client.setAnswersInVoice(it, characterId, isOn) }

    private suspend fun choose(characterId: String?, voiceId: String?, onPhone: suspend () -> Unit): VoiceServiceChange = when {
        settings.value?.setup?.service?.isOutsidePhone == true -> change { client.chooseServiceVoice(it, characterId, voiceId) }
        trying("Voice not saved") { onPhone() }.isSuccess -> VoiceServiceChange.Saved
        else -> VoiceServiceChange.Failed
    }

    override suspend fun playSample(voice: Voice, onStarted: (isVolumeOff: Boolean) -> Unit): VoiceFailure? = trying("Sample not played") {
        val from = voice.sample
        val key = when (from) {
            is VoiceSampleFrom.Made -> from.key
            is VoiceSampleFrom.Ready -> from.key
            VoiceSampleFrom.Missing -> return@trying VoiceFailure.Failed
        }
        val file = withContext(Dispatchers.IO) {
            files.sampleFile(key).takeIf { it.exists() } ?: keepSample(key) { fill(voice, from, it) }
        }
        val played = player.play(file, onStarted)
        // Whatever was wrong with the file, the next tap makes a new one. Without the sound, play throws and the file stays.
        if (!played) withContext(Dispatchers.IO) { file.delete() }
        if (played) null else VoiceFailure.Failed
    }.getOrElse {
        when (it) {
            is VoiceFailureException -> it.why
            is SoundTakenException -> VoiceFailure.SoundTaken
            else -> VoiceFailure.Failed
        }
    }

    /** Puts [voice]'s sample in [file]. */
    private suspend fun fill(voice: Voice, from: VoiceSampleFrom, file: File) {
        val service = settings.value?.setup?.service
        when {
            from is VoiceSampleFrom.Ready -> downloader.download(from.url, file)
            service?.isOutsidePhone == true -> {
                val answer = ask<BridgeMessage.VoiceSample>(limitOf(service) + ANSWER_EXTRA, { it.requestId }) { client.makeVoiceSample(it, voice.id) }
                file.writeSound(answer?.takeIf { it.ok }?.audio ?: throw VoiceFailureException(voiceFailureOf(answer?.error)))
            }
            else -> withTimeoutOrNull(PHONE_SAMPLE_LIMIT) { speech.speak(SAMPLE_TEXT, voice.id, file) } ?: throw IOException("Too slow")
        }
    }

    /** Has [fill] make the sample [key] under another name first, so one that was cancelled halfway never counts as one. */
    private suspend fun keepSample(key: String, fill: suspend (File) -> Unit): File {
        val unfinished = files.noteFile(".sound")
        val file = files.sampleFile(key)
        try {
            fill(unfinished)
            if (!unfinished.renameTo(file)) throw IOException("Not kept")
        } finally {
            unfinished.delete()
        }
        return file
    }

    private fun File.writeSound(base64: String) = writeBytes(Base64.getDecoder().decode(base64))

    override val setUpTaps: Flow<Unit> = bridge.messages.filterIsInstance<BridgeMessage.VoiceSetUpTapped>().map { }

    override fun stopVoiceNote() {
        scope.launch { client.stopVoiceNote() }
    }

    private suspend fun change(limit: Duration = SAVE_LIMIT, send: suspend (requestId: String) -> Boolean): VoiceServiceChange {
        val answer = ask<BridgeMessage.VoiceSettingsResult>(limit, { it.requestId }, send)
        return when {
            answer?.ok == true -> VoiceServiceChange.Saved
            answer?.error == "newer" -> VoiceServiceChange.Newer
            else -> VoiceServiceChange.Failed
        }
    }

    /**
     * Sends a request with a new ID and waits for its answer. Null when the page can't take it, doesn't answer within
     * [limit], or starts again: then it has forgotten the request. The page hears when nobody waits any more.
     */
    private suspend inline fun <reified T : BridgeMessage> ask(
        limit: Duration,
        crossinline idOf: (T) -> String,
        crossinline send: suspend (requestId: String) -> Boolean
    ): T? {
        val requestId = UUID.randomUUID().toString()
        var isOver = false
        try {
            return withTimeoutOrNull(limit) {
                bridge.messages.sendAndAwait({ send(requestId) }) { it == BridgeMessage.Ready || (it is T && idOf(it) == requestId) }
                    .also { isOver = true } as? T
            }
        } finally {
            if (!isOver) scope.launch { client.cancelVoiceRequest(requestId) }
        }
    }

    /** The page's own limits, after which it answers. */
    private fun limitOf(service: VoiceService): Duration = when (service) {
        VoiceService.Kokoro, VoiceService.Other -> 240.seconds
        else -> 60.seconds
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

        /** The page first writes the key and reads the keys again, 30 s each at most. */
        val TEXT_SERVICE_LIMIT = 95.seconds
        private val LIST_LIMIT = 35.seconds
        private val ANSWER_EXTRA = 10.seconds

        /** The page may first have to put a key back from the Connect before, and saves the settings afterwards. */
        val CONNECT_EXTRA = 100.seconds
        private val PHONE_SAMPLE_LIMIT = 60.seconds
        private const val SAMPLE_TEXT = "Hi, it's me. Call me when you get this."
        private const val TAG = "VoiceRepository"
    }
}
