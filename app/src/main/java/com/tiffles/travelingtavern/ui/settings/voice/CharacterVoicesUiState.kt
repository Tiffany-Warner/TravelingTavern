package com.tiffles.travelingtavern.ui.settings.voice

import androidx.annotation.StringRes
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.VoiceModel
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm

/** The chips of Character voices, and, without [None], of Your voice. */
enum class VoiceSource {
    None, ThisPhone, Service;

    companion object {
        fun of(service: VoiceService): VoiceSource = when (service) {
            VoiceService.None -> None
            VoiceService.ThisPhone -> ThisPhone
            else -> Service
        }

        fun of(service: TextService): VoiceSource = if (service == TextService.ThisPhone) ThisPhone else Service
    }
}

/** Whether this phone can read aloud in its own language. */
enum class PhoneVoicesState { Loading, Ready, None, Failed }

/** What the Voice pages say went wrong. */
sealed interface VoiceSaveProblem {
    data object Failed : VoiceSaveProblem

    /** The voice settings come from a newer version of the app. */
    data object Newer : VoiceSaveProblem

    /** [service] didn't work. [maybeBlocked]: SillyTavern may be blocking its address. */
    data class NotConnected(val service: VoiceService, val maybeBlocked: Boolean = false) : VoiceSaveProblem

    /** Kokoro can't be at the address that was typed. */
    data object NotLocal : VoiceSaveProblem
}

/** Null: it was saved. */
internal fun VoiceServiceChange.problem(): VoiceSaveProblem? = when (this) {
    VoiceServiceChange.Saved -> null
    VoiceServiceChange.Newer -> VoiceSaveProblem.Newer
    VoiceServiceChange.Failed -> VoiceSaveProblem.Failed
}

@StringRes
internal fun VoiceSaveProblem.textRes(): Int = when (this) {
    VoiceSaveProblem.Failed -> R.string.voice_save_failed
    VoiceSaveProblem.Newer -> R.string.app_prompt_newer
    VoiceSaveProblem.NotLocal -> R.string.voice_kokoro_not_local
    is VoiceSaveProblem.NotConnected -> when (service) {
        VoiceService.Kokoro -> R.string.voice_check_kokoro
        VoiceService.Other -> R.string.voice_check_key_address
        else -> R.string.voice_check_key
    }
}

/** OpenRouter's speech models. */
sealed interface VoiceModelsState {
    data object Loading : VoiceModelsState
    data object Failed : VoiceModelsState
    data class Loaded(val models: List<VoiceModel>) : VoiceModelsState
}

/** What is below the chip A voice service. [service]: null until one was picked. [hasSavedKey]: SillyTavern has a key for it. */
data class VoiceServiceState(
    val service: VoiceService? = null,
    val form: VoiceServiceForm = VoiceServiceForm(),
    val hasSavedKey: Boolean = false,
    val models: VoiceModelsState = VoiceModelsState.Loading,
    val isConnecting: Boolean = false
) {
    /** The picked OpenRouter model; null when none was, or it is gone. */
    val model: VoiceModel? get() = (models as? VoiceModelsState.Loaded)?.models?.find { it.id == form.model }

    /** Everything the service needs is filled in. [hasTypedKey]: there is something in the key field, which isn't in this state. */
    fun canConnect(hasTypedKey: Boolean): Boolean = when (service) {
        VoiceService.ElevenLabs -> hasTypedKey || hasSavedKey
        VoiceService.Kokoro -> form.kokoroAddress.isNotBlank()
        VoiceService.OpenRouter -> {
            val picked = model
            (hasTypedKey || hasSavedKey) && picked != null && (picked.hasVoices || form.modelVoices.hasNames())
        }
        VoiceService.Other -> form.otherAddress.isNotBlank() && form.otherModel.isNotBlank() && form.otherVoices.hasNames()
        VoiceService.None, VoiceService.ThisPhone, null -> false
    }

    private fun String.hasNames(): Boolean = split(',').any { it.isNotBlank() }
}

sealed interface CharacterVoicesUiState {
    data object Loading : CharacterVoicesUiState

    data class Error(val error: PageError) : CharacterVoicesUiState

    /** [shown]: the chip that is on. [saved]: what SillyTavern has; the others count only once their button was tapped. */
    data class Content(
        val shown: VoiceSource,
        val saved: VoiceService,
        val phone: PhoneVoicesState = PhoneVoicesState.Loading,
        val service: VoiceServiceState = VoiceServiceState(),
        val isSaving: Boolean = false,
        val problem: VoiceSaveProblem? = null
    ) : CharacterVoicesUiState {
        /** What is shown is what the characters have now. */
        val isInUse: Boolean
            get() = VoiceSource.of(saved) == shown && (shown != VoiceSource.Service || service.service == saved)

        /** What characters go on with while another service is shown that isn't connected yet; null when that is nothing, or no service is shown. */
        val inUseMeanwhile: VoiceService?
            get() = saved.takeIf { shown == VoiceSource.Service && service.service != null && it != service.service && it != VoiceService.None }

        /** Nothing left to do once it is in use, so the button goes. */
        val offersThisPhone: Boolean
            get() = shown == VoiceSource.ThisPhone && saved != VoiceService.ThisPhone && phone == PhoneVoicesState.Ready

        val offersConnect: Boolean get() = shown == VoiceSource.Service && service.service != null

        /** Nothing else can be tapped or typed meanwhile. */
        val isBusy: Boolean get() = isSaving || service.isConnecting
    }
}
