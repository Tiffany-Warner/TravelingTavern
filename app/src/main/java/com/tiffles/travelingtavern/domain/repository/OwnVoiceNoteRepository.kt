package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteChange
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteTap
import com.tiffles.travelingtavern.domain.model.voice.PlayingEnd
import com.tiffles.travelingtavern.domain.model.voice.RecordingResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceNoteSendResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * The user's own voice notes, step by step: record, turn into text, send; and correct or delete one that was misheard.
 * A recording is a file on the phone until it is [discard]ed; the caller does that once it was sent or isn't wanted.
 * Every step stops when it is cancelled.
 */
interface OwnVoiceNoteRepository {
    /**
     * Records until [stop] is complete, for two minutes at most. Another app that takes the sound, such as a call, ends it
     * too. Cancelled, nothing is left of it. [onHeard]: the length so far and how loud it is now, from 0 to 100, some times
     * a second and on another thread.
     */
    suspend fun record(stop: Deferred<Unit>, onHeard: (length: Duration, level: Int) -> Unit): RecordingResult

    /**
     * Turns [recording] into text, with this phone's speech recognition or the service chosen in Settings. A service gets
     * it once and is never asked again by itself.
     */
    suspend fun textOf(recording: VoiceRecording): HeardResult

    /**
     * Saves [recording] in SillyTavern and sends [words] as a voice note in [chat], which must be the open one. Returns
     * once the message is in the chat, however long its reply then takes. Never tried again by itself.
     */
    suspend fun send(chat: ChatRef, recording: VoiceRecording, words: String): VoiceNoteSendResult

    /** Plays [recording] from the place [from] on. [onPlayed]: how far it is, some times a second. */
    suspend fun play(recording: VoiceRecording, from: Duration, onPlayed: (Duration) -> Unit): PlayingEnd

    /** Deletes [recording] from the phone. */
    fun discard(recording: VoiceRecording)

    /** The user's taps on Fix the text and Record again, in the open chat. */
    val taps: Flow<OwnVoiceNoteTap>

    /**
     * Gives [note] the text [text]; its recording stays. With [wantsReply], and only once that is saved, asks for one more
     * version of the reply, or for the first one. The old reply stays.
     */
    suspend fun fixText(note: OwnVoiceNote, text: String, wantsReply: Boolean): OwnVoiceNoteChange

    /** Deletes the reply to [note], then [note] with its recording. The first step that fails is the last. */
    suspend fun delete(note: OwnVoiceNote): OwnVoiceNoteChange
}
