package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.voice.HeardResult
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteChange
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteTap
import com.tiffles.travelingtavern.domain.model.voice.PlayingEnd
import com.tiffles.travelingtavern.domain.model.voice.RecordingResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceNoteSendResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import com.tiffles.travelingtavern.domain.repository.OwnVoiceNoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** [OwnVoiceNoteRepository] for tests. Each step ends with its result as soon as its gate, if any, is open. */
class FakeOwnVoiceNoteRepository : OwnVoiceNoteRepository {
    val recording = VoiceRecording("r1", 6.seconds, listOf(100, 20))

    var recorded: RecordingResult = RecordingResult.Recorded(recording)
    var heard: HeardResult = HeardResult.Words("I made it home.")
    var result = VoiceNoteSendResult.Sent
    var hearGate: CompletableDeferred<Unit>? = null
    var sendGate: CompletableDeferred<Unit>? = null

    /** What the microphone gives; set by [record]. */
    var onHeard: (Duration, Int) -> Unit = { _, _ -> }
    var recordings = 0
    var cancelled = 0
    var heardTimes = 0
    val sent = mutableListOf<Pair<ChatRef, String>>()
    val discarded = mutableListOf<VoiceRecording>()
    var playing: CompletableDeferred<PlayingEnd>? = null
    var onPlayed: (Duration) -> Unit = {}

    /** The places playing started from. */
    val playedFrom = mutableListOf<Duration>()

    override suspend fun record(stop: Deferred<Unit>, onHeard: (Duration, Int) -> Unit): RecordingResult {
        recordings++
        this.onHeard = onHeard
        countingCancels { stop.await() }
        return recorded
    }

    override suspend fun textOf(recording: VoiceRecording): HeardResult {
        heardTimes++
        countingCancels { hearGate?.await() }
        return heard
    }

    override suspend fun send(chat: ChatRef, recording: VoiceRecording, words: String): VoiceNoteSendResult {
        sent += chat to words
        countingCancels { sendGate?.await() }
        return result
    }

    override suspend fun play(recording: VoiceRecording, from: Duration, onPlayed: (Duration) -> Unit): PlayingEnd {
        playedFrom += from
        this.onPlayed = onPlayed
        val end = CompletableDeferred<PlayingEnd>().also { playing = it }
        return countingCancels { end.await() }
    }

    override fun discard(recording: VoiceRecording) {
        discarded += recording
    }

    override val taps = MutableSharedFlow<OwnVoiceNoteTap>(extraBufferCapacity = 8)

    /** How [fixText] and [delete] end, once [changeGate] (if set) is open. */
    var change = OwnVoiceNoteChange.Done
    var changeGate: CompletableDeferred<Unit>? = null
    val fixes = mutableListOf<Triple<OwnVoiceNote, String, Boolean>>()
    val deleted = mutableListOf<OwnVoiceNote>()

    override suspend fun fixText(note: OwnVoiceNote, text: String, wantsReply: Boolean): OwnVoiceNoteChange {
        fixes += Triple(note, text, wantsReply)
        changeGate?.await()
        return change
    }

    override suspend fun delete(note: OwnVoiceNote): OwnVoiceNoteChange {
        deleted += note
        changeGate?.await()
        return change
    }

    private suspend fun <T> countingCancels(work: suspend () -> T): T = try {
        work()
    } catch (e: CancellationException) {
        cancelled++
        throw e
    }
}
