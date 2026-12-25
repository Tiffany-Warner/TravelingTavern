package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.voice.VoiceService

/** Anything the app doesn't know counts as not set up. */
internal fun BridgeMessage.VoiceSettings.toDomain(): VoiceService =
    VoiceService.entries.firstOrNull { it.wireName() == service } ?: VoiceService.None

/** The name `voice.js` and SillyTavern's settings know it by. */
internal fun VoiceService.wireName(): String = when (this) {
    VoiceService.None -> "none"
    VoiceService.ThisPhone -> "phone"
}
