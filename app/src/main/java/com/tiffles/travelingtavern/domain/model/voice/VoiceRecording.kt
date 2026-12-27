package com.tiffles.travelingtavern.domain.model.voice

import kotlin.time.Duration

/**
 * Something the user said for a voice note, still on the phone under the name [id]. [wave]: how loud each part of it
 * is, from 0 to 100.
 */
data class VoiceRecording(val id: String, val length: Duration, val wave: List<Int>)

/** How a recording ended. */
sealed interface RecordingResult {
    data class Recorded(val recording: VoiceRecording) : RecordingResult

    /** Shorter than a second: thrown away. */
    data object TooShort : RecordingResult

    /** The microphone couldn't be used, perhaps because another app has it. */
    data object Failed : RecordingResult
}

/** What came out of turning a recording into text. */
sealed interface HeardResult {
    /** The words, never blank. [toString] never shows them. */
    class Words(val text: String) : HeardResult {
        override fun toString() = "Words"
    }

    data object NoWords : HeardResult

    /** This phone has nothing that turns a recording into text. */
    data object Unavailable : HeardResult

    data object Failed : HeardResult
}

/** How sending a voice note went. [NotSent]: nothing is in the chat, and the user can try again. [ChatLoading]: the same, as the chat was still being read. [ChatNotLoaded]: the same, as SillyTavern couldn't load it. */
enum class VoiceNoteSendResult { Sent, NotSent, ChatLoading, ChatNotLoaded, NotConnected }

/** How playing ended by itself. [Interrupted]: another app took the sound, a call for example. */
enum class PlayingEnd { Finished, Interrupted, Failed }
