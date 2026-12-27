package com.tiffles.travelingtavern.ui.settings.voice.components

import androidx.annotation.StringRes
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.VoiceService

@StringRes
fun VoiceService.nameRes(): Int = when (this) {
    VoiceService.None -> R.string.voice_none
    VoiceService.ThisPhone -> R.string.voice_this_phone
    VoiceService.ElevenLabs -> R.string.voice_elevenlabs
    VoiceService.Kokoro -> R.string.voice_kokoro
    VoiceService.OpenRouter -> R.string.voice_openrouter
    VoiceService.Other -> R.string.voice_other
}

@StringRes
fun TextService.nameRes(): Int = when (this) {
    TextService.ThisPhone -> R.string.voice_this_phone
    TextService.ElevenLabs -> R.string.voice_elevenlabs
    TextService.Groq -> R.string.voice_groq
    TextService.Mistral -> R.string.voice_mistral
    TextService.OpenAi -> R.string.voice_openai
}

/** The line under the name in the list to choose from. */
@StringRes
internal fun VoiceService.aboutRes(): Int = when (this) {
    VoiceService.None -> R.string.voice_none_detail
    VoiceService.ThisPhone -> R.string.voice_phone_detail
    VoiceService.ElevenLabs -> R.string.voice_elevenlabs_about
    VoiceService.Kokoro -> R.string.voice_kokoro_about
    VoiceService.OpenRouter -> R.string.voice_openrouter_about
    VoiceService.Other -> R.string.voice_other_about
}
