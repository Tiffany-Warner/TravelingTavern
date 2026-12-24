package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftErrorFacts
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailures
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftLength
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPrompt
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import com.tiffles.travelingtavern.domain.repository.CharacterDraftRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** [CharacterDraftRepository] backed by the JS bridge (`character-draft.js`). */
@Singleton
class CharacterDraftRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val lease: LeaseStateStore,
    @param:ApplicationScope private val scope: CoroutineScope
) : CharacterDraftRepository {

    private val nextRequestId = AtomicLong()

    override suspend fun draft(prompt: DraftPrompt): DraftResult {
        withTimeoutOrNull(PAGE_LIMIT) { bridge.isReady.first { it } }
            ?: return DraftResult.Failed(DraftFailure(DraftFailureCause.ConnectionLost))
        val requestId = "cd${nextRequestId.incrementAndGet()}"
        val interrupts = lease.interrupts.value
        val chatHasNotice = lease.replyInterrupted.value
        var ended = false
        try {
            val end = request(requestId, prompt)
            ended = end is DraftEnd.Answered
            return resultOf(end, interrupts).also { Log.i(TAG, "Draft $requestId ended: $it") }
        } finally {
            // Stop, Back, the app's own limit or a page that is gone: nobody waits for the answer any more.
            if (!ended) scope.launch { client.stopDraft(requestId) }
            // The app's own stop marks a cut-off reply for Chat. This one was the draft, which says so itself.
            if (!chatHasNotice && lease.interrupts.value > interrupts) lease.onReplyInterruptedShown()
        }
    }

    /** Sends the request and waits for its answer or for the page to go away, whichever is first. */
    private suspend fun request(requestId: String, prompt: DraftPrompt): DraftEnd = channelFlow {
        val answer = bridge.messages.sendAndAwait(
            send = {
                client.draftCharacter(requestId, prompt.system, prompt.user, MINIMUM_LENGTH).also { sent ->
                    if (sent) {
                        launch {
                            bridge.isReady.first { !it }
                            send(DraftEnd.PageGone)
                        }
                        launch {
                            lease.status.first { it.isTakenOver() }
                            send(DraftEnd.PageGone)
                        }
                    }
                }
            },
            match = { it is BridgeMessage.CharacterDraft && it.requestId == requestId }
        )
        send(DraftEnd.Answered(answer as BridgeMessage.CharacterDraft?))
    }.first()

    private suspend fun resultOf(end: DraftEnd, interrupts: Int): DraftResult {
        val answer = when (end) {
            is DraftEnd.Answered -> end.message ?: return DraftResult.NotSent
            DraftEnd.PageGone -> null
        }
        if (answer?.ok == true) return answer.toResult()
        val stoppedHere = lease.interrupts.value > interrupts || (answer?.error == STOPPED && isInterrupted(interrupts))
        return DraftResult.Failed(
            when {
                stoppedHere -> DraftFailure(DraftFailureCause.InBackground)
                answer == null -> DraftFailure(DraftFailureCause.PageReloaded)
                else -> answer.toFailure()
            }
        )
    }

    /** The page can report the app's own stop a moment before the app has noted it. */
    private suspend fun isInterrupted(before: Int): Boolean =
        withTimeoutOrNull(INTERRUPT_LIMIT) { lease.interrupts.first { it > before } } != null

    private fun BridgeMessage.CharacterDraft.toResult(): DraftResult {
        val cutOff = DraftLength.isCutOff(saysCutOff = finish?.let { it == FINISH_LENGTH }, tokens = tokens, length = length)
        return if (text.isBlank()) {
            DraftResult.Failed(DraftFailures.ofEmptyAnswer(lengthReached = cutOff, onlyThinking = thinking))
        } else {
            DraftResult.Written(text, cutOff)
        }
    }

    private fun BridgeMessage.CharacterDraft.toFailure(): DraftFailure = when (error) {
        "noModel" -> DraftFailure(DraftFailureCause.NotConnected)
        "busy" -> DraftFailure(DraftFailureCause.ReplyRunning)
        "memoryBusy" -> DraftFailure(DraftFailureCause.MemoryBooksWorking)
        "noAnswer" -> DraftFailure(DraftFailureCause.ConnectionLost)
        "reloaded" -> DraftFailure(DraftFailureCause.PageReloaded)
        STOPPED -> DraftFailure(DraftFailureCause.StoppedElsewhere)
        else -> DraftFailures.of(DraftErrorFacts(status = status, serverStatus = serverStatus, words = words))
    }

    /** Another page holds the lease now. While this one waits for its turn or can't read the lease, the draft goes on. */
    private fun LeaseStatus.isTakenOver(): Boolean = this is LeaseStatus.Parked && reason in takenOver

    private sealed interface DraftEnd {
        /** [message] is null when nothing was sent. */
        data class Answered(val message: BridgeMessage.CharacterDraft?) : DraftEnd
        data object PageGone : DraftEnd
    }

    internal companion object {
        private const val TAG = "CharacterDraft"
        private const val STOPPED = "stopped"
        private const val FINISH_LENGTH = "length"

        /** Room for a whole character: a user's own reply length is often set for one chat reply. */
        const val MINIMUM_LENGTH = 3000

        /** How long a page that is still loading may take, on a slow connection. */
        val PAGE_LIMIT = 60.seconds
        val INTERRUPT_LIMIT = 1.seconds
        private val takenOver = setOf(ParkReason.Held, ParkReason.Lost, ParkReason.LostRace)
    }
}
