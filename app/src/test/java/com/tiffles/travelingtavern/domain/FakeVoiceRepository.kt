package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.voice.PhoneVoice
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [VoiceRepository] for tests: the phone has [onPhone]; null: its engine doesn't answer. */
class FakeVoiceRepository(service: VoiceService? = VoiceService.ThisPhone) : VoiceRepository {
    override val service = MutableStateFlow(service)
    override val choices = MutableStateFlow(PhoneVoiceChoices())
    override val phoneVoices = MutableStateFlow<PhoneVoices?>(null)

    var onPhone: PhoneVoices? = voices("a", "b", "c")
    var change = VoiceServiceChange.Saved
    var saveGate: CompletableDeferred<Unit>? = null
    var canStore = true
    val services = mutableListOf<VoiceService>()
    var stops = 0

    /** The samples that were asked for; each plays until its entry completes. */
    val samples = mutableListOf<Pair<String, CompletableDeferred<Boolean>>>()

    override suspend fun setService(service: VoiceService): VoiceServiceChange {
        services += service
        saveGate?.await()
        if (change == VoiceServiceChange.Saved) this.service.value = service
        return change
    }

    override suspend fun loadPhoneVoices(): Result<PhoneVoices> =
        onPhone?.let { phoneVoices.value = it; Result.success(it) } ?: Result.failure(IllegalStateException("no engine"))

    override suspend fun chooseForEveryone(voiceId: String) = store { it.copy(everyone = voiceId) }

    override suspend fun chooseForCharacter(characterId: String, voiceId: String?) = store {
        it.copy(characters = if (voiceId == null) it.characters - characterId else it.characters + (characterId to voiceId))
    }

    private fun store(change: (PhoneVoiceChoices) -> PhoneVoiceChoices): Result<Unit> {
        if (!canStore) return Result.failure(IllegalStateException("disk full"))
        choices.update(change)
        return Result.success(Unit)
    }

    override suspend fun playSample(voiceId: String, onStarted: () -> Unit): Boolean {
        val end = CompletableDeferred<Boolean>()
        samples += voiceId to end
        onStarted()
        return end.await()
    }

    override fun stopVoiceNote() {
        stops++
    }

    companion object {
        fun voices(vararg ids: String) =
            PhoneVoices(ids.mapIndexed { index, id -> PhoneVoice(id, index + 1, "English (US)") }, hasPhoneLanguage = ids.isNotEmpty())
    }
}
