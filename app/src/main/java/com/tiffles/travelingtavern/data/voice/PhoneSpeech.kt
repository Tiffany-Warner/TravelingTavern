package com.tiffles.travelingtavern.data.voice

import java.io.File
import java.util.Locale

/** A voice the phone's speech engine can use right now, without the internet. */
data class EngineVoice(val id: String, val locale: Locale)

/** The phone's own text-to-speech engine. Both throw a [PhoneSpeechException] when it isn't there or fails. */
interface PhoneSpeech {
    suspend fun voices(): List<EngineVoice>

    /** Reads [text] with voice [voiceId] into [wav]. Cancelling stops the engine. */
    suspend fun speak(text: String, voiceId: String, wav: File)
}

class PhoneSpeechException(reason: String) : Exception(reason)
