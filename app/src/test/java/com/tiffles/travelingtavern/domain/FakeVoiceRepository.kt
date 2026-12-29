package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailureException
import com.tiffles.travelingtavern.domain.model.voice.Voices
import com.tiffles.travelingtavern.domain.model.voice.VoiceConnectResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceModel
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import com.tiffles.travelingtavern.domain.model.voice.VoiceSettings
import com.tiffles.travelingtavern.domain.model.voice.VoiceSetup
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.selects.select

/** In-memory [VoiceRepository] for tests: the phone has [onPhone], the service in use [ofService]; null: no answer. */
class FakeVoiceRepository(service: VoiceService? = VoiceService.ThisPhone) : VoiceRepository {
    override val service = MutableStateFlow(service)
    override val settings = MutableStateFlow(service?.let { VoiceSettings(VoiceSetup(it)) })
    override val choices = MutableStateFlow(VoiceChoices())
    override val voices = MutableStateFlow<Voices?>(null)

    var onPhone: Voices? = voices("a", "b", "c")
    var ofService: Voices? = null
    var models: List<VoiceModel>? = listOf(VoiceModel("a", "Model A", hasVoices = true), VoiceModel("b", "Model B", hasVoices = false))
    var change = VoiceServiceChange.Saved
    var connectResult = VoiceConnectResult.Connected
    var saveGate: CompletableDeferred<Unit>? = null
    var canStore = true
    val services = mutableListOf<VoiceService>()
    val connects = mutableListOf<Triple<VoiceService, VoiceServiceForm, String>>()
    var cancelled = 0
    var loads = 0

    /** What SillyTavern has now. */
    fun use(service: VoiceService?, settings: VoiceSettings? = service?.let { VoiceSettings(VoiceSetup(it)) }) {
        this.service.value = service
        this.settings.value = settings
    }
    var stops = 0

    /** The samples that were asked for; each plays until its entry completes, with null when it was heard. */
    val samples = mutableListOf<Pair<String, CompletableDeferred<VoiceFailure?>>>()

    /** Set: a sample starts to play only once it completes. */
    var startGate: CompletableDeferred<Unit>? = null
    var isVolumeOff = false
    override val setUpTaps = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Why a list that isn't there couldn't be read; null: not known. */
    var listFailure: VoiceFailure? = null

    override suspend fun setService(service: VoiceService): VoiceServiceChange {
        services += service
        saveGate?.await()
        if (change == VoiceServiceChange.Saved) use(service)
        return change
    }

    val textServices = mutableListOf<Pair<TextService, String>>()

    override suspend fun setTextService(service: TextService, key: String): VoiceServiceChange {
        textServices += service to key
        saveGate?.await()
        if (change == VoiceServiceChange.Saved) {
            settings.update { it?.copy(toText = service, textKeys = if (key.isEmpty()) it.textKeys else it.textKeys + service) }
        }
        return change
    }

    override suspend fun connect(service: VoiceService, form: VoiceServiceForm, key: String): VoiceConnectResult {
        connects += Triple(service, form, key)
        try {
            saveGate?.await()
        } catch (e: CancellationException) {
            cancelled++
            throw e
        }
        if (connectResult == VoiceConnectResult.Connected) use(service, VoiceSettings(VoiceSetup(service, form)))
        return connectResult
    }

    override suspend fun loadModels(): Result<List<VoiceModel>> = models.orFailure()

    override suspend fun loadVoices(): Result<Voices> {
        loads++
        val found = if (service.value?.isOutsidePhone == true) ofService else onPhone
        if (found == null) listFailure?.let { return Result.failure(VoiceFailureException(it)) }
        return found.orFailure().onSuccess { voices.value = it }
    }

    override suspend fun loadPhoneVoices(): Result<Voices> = onPhone.orFailure()

    private fun <T : Any> T?.orFailure(): Result<T> = this?.let { Result.success(it) } ?: Result.failure(IllegalStateException("no answer"))

    override suspend fun chooseForEveryone(voiceId: String) = store { it.copy(everyone = voiceId) }

    override suspend fun chooseForCharacter(characterId: String, voiceId: String?): VoiceServiceChange {
        saveGate?.await()
        return store { it.copy(characters = it.characters + (characterId to (voiceId ?: VoiceChoices.DEFAULT_VOICE))) }
    }

    private fun store(change: (VoiceChoices) -> VoiceChoices): VoiceServiceChange {
        if (!canStore) return VoiceServiceChange.Failed
        choices.update(change)
        return VoiceServiceChange.Saved
    }

    /** What the switch was set to, in order. */
    val answerSwitches = mutableListOf<Pair<String, Boolean>>()

    override suspend fun setAnswersInVoice(characterId: String, isOn: Boolean): VoiceServiceChange {
        answerSwitches += characterId to isOn
        saveGate?.await()
        if (change == VoiceServiceChange.Saved) {
            settings.update { it?.copy(answersInVoice = if (isOn) it.answersInVoice + characterId else it.answersInVoice - characterId) }
        }
        return change
    }

    override suspend fun playSample(voice: Voice, onStarted: (isVolumeOff: Boolean) -> Unit): VoiceFailure? {
        val end = CompletableDeferred<VoiceFailure?>()
        samples += voice.id to end
        val gate = startGate ?: CompletableDeferred(Unit)
        // A sample can also fail before it starts.
        select {
            gate.onAwait { onStarted(isVolumeOff) }
            end.onAwait { }
        }
        return end.await()
    }

    override fun stopVoiceNote() {
        stops++
    }

    companion object {
        fun voices(vararg ids: String) =
            Voices(ids.mapIndexed { index, id -> Voice(id, index + 1, "English (US)") }, hasPhoneLanguage = ids.isNotEmpty())
    }
}
