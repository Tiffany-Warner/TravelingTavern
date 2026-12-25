package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import com.tiffles.travelingtavern.domain.model.voice.RecordingResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceNoteSendResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import kotlinx.coroutines.Deferred
import kotlin.time.Duration

/**
 * The user's own voice notes, step by step: record, turn into text, send. A recording is a file on the phone until it is
 * [discard]ed; the caller does that once it was sent or isn't wanted. Every step stops when it is cancelled.
 */
interface OwnVoiceNoteRepository {
    /**
     * Records until [stop] is complete, for two minutes at most. Another app that takes the sound, such as a call, ends it
     * too. Cancelled, nothing is left of it. [onHeard]: the length so far and how loud it is now, from 0 to 100, some times
     * a second and on another thread.
     */
    suspend fun record(stop: Deferred<Unit>, onHeard: (length: Duration, level: Int) -> Unit): RecordingResult

    /** Turns [recording] into text with this phone's speech recognition. */
    suspend fun textOf(recording: VoiceRecording): HeardResult

    /**
     * Saves [recording] in SillyTavern and sends [words] as a voice note in [chat], which must be the open one. Returns
     * once the message is in the chat, however long its reply then takes. Never tried again by itself.
     */
    suspend fun send(chat: ChatRef, recording: VoiceRecording, words: String): VoiceNoteSendResult

    /** Plays [recording] to its end; false when it can't be played. */
    suspend fun play(recording: VoiceRecording): Boolean

    /** Deletes [recording] from the phone. */
    fun discard(recording: VoiceRecording)
}
