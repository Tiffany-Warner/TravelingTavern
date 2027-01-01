package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteChange
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteTap
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceConnectResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.model.voice.VoiceQuality
import com.tiffles.travelingtavern.domain.model.voice.VoiceSampleFrom
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import com.tiffles.travelingtavern.domain.model.voice.VoiceSettings
import com.tiffles.travelingtavern.domain.model.voice.VoiceSetup
import com.tiffles.travelingtavern.domain.model.voice.Voices
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A service the app doesn't know counts as not set up. */
internal fun BridgeMessage.VoiceSettings.toDomain() = VoiceSettings(
    setup = VoiceSetup(
        service = VoiceService.entries.firstOrNull { it.wireName() == service } ?: VoiceService.None,
        form = VoiceServiceForm(
            quality = VoiceQuality.entries.firstOrNull { it.wireName() == quality } ?: VoiceQuality.Fast,
            model = model,
            modelVoices = modelVoices,
            kokoroAddress = kokoroAddress,
            otherAddress = otherAddress,
            otherModel = otherModel,
            otherVoices = otherVoices
        )
    ),
    choices = VoiceChoices(everyone, characters),
    hasElevenLabsKey = hasElevenLabsKey,
    hasOpenRouterKey = hasOpenRouterKey,
    otherKeyAddress = otherKeyAddress,
    toText = textServiceOf(toText) ?: TextService.ThisPhone,
    textKeys = textKeys.mapNotNull(::textServiceOf).toSet(),
    canAct = canAct,
    canDirect = canDirect,
    answersInVoice = answersInVoice.toSet()
)

private fun textServiceOf(wireName: String): TextService? = TextService.entries.firstOrNull { it.wireName() == wireName }

internal fun BridgeMessage.VoiceNoteTapped.toDomain(): OwnVoiceNoteTap {
    val note = OwnVoiceNote(ChatRef(characterId, chatFile), messageId, sendDate, text, isLatest, replyBy)
    return if (action == BridgeMessage.VoiceNoteTapped.AGAIN) OwnVoiceNoteTap.RecordAgain(note) else OwnVoiceNoteTap.FixText(note)
}

internal fun BridgeMessage.VoiceFixResult.toDomain(): OwnVoiceNoteChange = when {
    ok -> OwnVoiceNoteChange.Done
    error == "noReply" -> OwnVoiceNoteChange.NoReply
    error == "notConnected" -> OwnVoiceNoteChange.NotConnected
    error == "busy" -> OwnVoiceNoteChange.Busy
    error == "loading" || error == "notLoaded" -> OwnVoiceNoteChange.Loading
    error == "stale" -> OwnVoiceNoteChange.Stale
    else -> OwnVoiceNoteChange.Failed
}

/** [service]'s voices. ElevenLabs has samples of its own; it is never asked to make one. */
internal fun BridgeMessage.VoiceList.toDomain(service: VoiceService) = Voices(
    voices.mapIndexed { index, voice ->
        Voice(
            id = voice.id,
            number = index + 1,
            detail = voice.detail,
            name = voice.name,
            sample = when {
                voice.sample != null -> VoiceSampleFrom.Ready(voice.key, voice.sample)
                service == VoiceService.ElevenLabs -> VoiceSampleFrom.Missing
                else -> VoiceSampleFrom.Made(voice.key)
            }
        )
    }
)

internal fun BridgeMessage.VoiceConnectResult.toDomain(): VoiceConnectResult = when {
    ok -> VoiceConnectResult.Connected
    error == "maybeBlocked" -> VoiceConnectResult.MaybeBlocked
    error == "notLocal" -> VoiceConnectResult.NotLocal
    error == "newer" -> VoiceConnectResult.Newer
    error == "notSaved" -> VoiceConnectResult.NotSaved
    else -> VoiceConnectResult.Failed
}

/** The `error` of a sample or a voice list. */
internal fun voiceFailureOf(error: String?): VoiceFailure = when (error) {
    "unreached" -> VoiceFailure.Unreached
    "maybeBlocked" -> VoiceFailure.MaybeBlocked
    "noKey" -> VoiceFailure.NoKey
    "refused" -> VoiceFailure.Refused
    else -> VoiceFailure.Failed
}

/** What `connectVoiceService` takes: only [service]'s own fields. The result holds the key, so it is never logged. */
internal fun VoiceServiceForm.toJson(service: VoiceService, key: String): JsonObject = buildJsonObject {
    put("service", service.wireName())
    put("key", key)
    when (service) {
        VoiceService.ElevenLabs -> put("quality", quality.wireName())
        VoiceService.Kokoro -> put("address", kokoroAddress)
        VoiceService.OpenRouter -> {
            put("model", model)
            put("voices", modelVoices)
        }
        VoiceService.Other -> {
            put("address", otherAddress)
            put("model", otherModel)
            put("voices", otherVoices)
        }
        VoiceService.None, VoiceService.ThisPhone -> Unit
    }
}

/** The name `voice.js` and SillyTavern's settings know it by. */
internal fun VoiceService.wireName(): String = when (this) {
    VoiceService.None -> "none"
    VoiceService.ThisPhone -> "phone"
    VoiceService.ElevenLabs -> "elevenlabs"
    VoiceService.Kokoro -> "kokoro"
    VoiceService.OpenRouter -> "openrouter"
    VoiceService.Other -> "other"
}

/** The name `voice-to-text.js` and SillyTavern's settings know it by. */
internal fun TextService.wireName(): String = when (this) {
    TextService.ThisPhone -> "phone"
    TextService.ElevenLabs -> "elevenlabs"
    TextService.Groq -> "groq"
    TextService.Mistral -> "mistral"
    TextService.OpenAi -> "openai"
}

private fun VoiceQuality.wireName(): String = when (this) {
    VoiceQuality.Natural -> "natural"
    VoiceQuality.Fast -> "fast"
}
