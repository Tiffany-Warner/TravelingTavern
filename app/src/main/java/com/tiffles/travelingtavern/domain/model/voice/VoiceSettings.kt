package com.tiffles.travelingtavern.domain.model.voice

/**
 * The voice settings as SillyTavern has them. [choices]: the voices chosen for the service in use (This phone's are
 * kept on the phone instead). [toText] turns the user's own voice notes into text. Keys stay in SillyTavern; all the app
 * knows is whether there is one, for [toText] in [textKeys]. [canAct]: the voice in use can do at least some sounds,
 * such as a laugh. [canDirect]: it follows notes such as "softly" in brackets.
 * [answersInVoice]: the characters (by id) who answer a voice note of the user's with one.
 */
data class VoiceSettings(
    val setup: VoiceSetup,
    val choices: VoiceChoices = VoiceChoices(),
    val hasElevenLabsKey: Boolean = false,
    val hasOpenRouterKey: Boolean = false,
    /** The address Other's saved key is for; null: there is none. */
    val otherKeyAddress: String? = null,
    val toText: TextService = TextService.ThisPhone,
    val textKeys: Set<TextService> = emptySet(),
    val canAct: Boolean = false,
    val canDirect: Boolean = false,
    val answersInVoice: Set<String> = emptySet()
) {
    /** SillyTavern has a key for [service] as it is filled in in [form]. A key never goes to a new address by itself. */
    fun hasKeyFor(service: VoiceService, form: VoiceServiceForm): Boolean = when (service) {
        VoiceService.ElevenLabs -> hasElevenLabsKey
        VoiceService.OpenRouter -> hasOpenRouterKey
        VoiceService.Other -> otherKeyAddress != null && form.otherAddress.trim() == otherKeyAddress
        VoiceService.None, VoiceService.ThisPhone, VoiceService.Kokoro -> false
    }
}

/** Everything that decides which voices there are: the [service] in use, and what was filled in for each. */
data class VoiceSetup(val service: VoiceService, val form: VoiceServiceForm = VoiceServiceForm())

/** What is filled in for the voice services, all but the keys. [model] is OpenRouter's; [modelVoices]: typed names, for a model without a list of them. */
data class VoiceServiceForm(
    val quality: VoiceQuality = VoiceQuality.Fast,
    val model: String = "",
    val modelVoices: String = "",
    val kokoroAddress: String = "",
    val otherAddress: String = "",
    val otherModel: String = "",
    val otherVoices: String = ""
) {
    /** Addresses stay out of logs. */
    override fun toString() = "VoiceServiceForm(quality=$quality, model=$model)"
}

/** ElevenLabs' two kinds of voices. */
enum class VoiceQuality { Natural, Fast }

/** One of OpenRouter's speech models. Without voices of its own ([hasVoices]) the user types their names. */
data class VoiceModel(val id: String, val name: String, val hasVoices: Boolean)

/** How Connect ended. Unless it is [Connected], what was in use before still is. */
enum class VoiceConnectResult {
    Connected,

    /** The service didn't answer, or not with a voice. */
    Failed,

    /** [Failed], at an address on another device that SillyTavern may be blocking. */
    MaybeBlocked,

    /** Kokoro may only be on the user's own computer or network. */
    NotLocal,

    /** The voice settings come from a newer version of the app. */
    Newer,

    /** The service works, but SillyTavern didn't save it. */
    NotSaved
}
