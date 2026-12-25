package com.tiffles.travelingtavern.data.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/** What the app plays and records: speech. */
internal val SPEECH_SOUND: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
    .build()

/**
 * Asks for the phone's sound ([gain], one of AudioManager's), so another app's music stops meanwhile, runs [block] and
 * gives the sound back. [onTaken]: another app took it, a call for example. Throws [IllegalStateException] when Android
 * doesn't give it, also during a call.
 */
internal suspend fun <T> Context.withSoundFocus(gain: Int, onTaken: () -> Unit, block: suspend () -> T): T {
    val sound = getSystemService(AudioManager::class.java)
    val focus = AudioFocusRequest.Builder(gain)
        .setAudioAttributes(SPEECH_SOUND)
        .setOnAudioFocusChangeListener { change -> if (change < 0) onTaken() }
        .build()
    try {
        check(sound.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { "No sound" }
        return block()
    } finally {
        sound.abandonAudioFocusRequest(focus)
    }
}
