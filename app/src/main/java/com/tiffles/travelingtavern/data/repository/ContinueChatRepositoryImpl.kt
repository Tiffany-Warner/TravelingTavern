package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.chats.NewChatFailure
import com.tiffles.travelingtavern.domain.model.chats.NewChatResult
import com.tiffles.travelingtavern.domain.model.session.isTakenOver
import com.tiffles.travelingtavern.domain.repository.ContinueChatRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/**
 * [ContinueChatRepository] backed by the JS bridge (`continue-chat.js`). Never logs the message or a name.
 */
@Singleton
class ContinueChatRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val lease: LeaseStateStore,
    @param:ApplicationScope private val scope: CoroutineScope
) : ContinueChatRepository {

    override suspend fun start(characterId: String, chatFile: String, text: String, withMemories: Boolean): NewChatResult {
        val requestId = UUID.randomUUID().toString()
        var isOver = false
        try {
            val result = withTimeoutOrNull(START_LIMIT) {
                awaitEnd(requestId) { client.continueInNewChat(requestId, characterId, chatFile, text, withMemories) }
            } ?: noAnswer
            isOver = result != noAnswer
            Log.i(TAG, "New chat: ${(result as? NewChatResult.Failed)?.failure ?: result::class.simpleName}")
            return result
        } finally {
            // Out of time, or the user left the screen: the page must not open the new chat over another one.
            if (!isOver) scope.launch { client.leaveNewChat(requestId) }
        }
    }

    /** Sends once the page is ready, then waits for the answer or for the page to go away, whichever is first. */
    private suspend fun awaitEnd(requestId: String, command: suspend () -> Boolean): NewChatResult = channelFlow {
        bridge.isReady.first { it }
        // Only a command that was sent can go unanswered.
        val sendAndWatch: suspend () -> Boolean = {
            command().also { isSent ->
                if (isSent) {
                    launch {
                        bridge.isReady.first { !it }
                        send(noAnswer)
                    }
                    launch {
                        lease.status.first { it.isTakenOver() }
                        send(noAnswer)
                    }
                }
            }
        }
        val answer = bridge.messages.sendAndAwait(sendAndWatch) { it is BridgeMessage.NewChatResult && it.requestId == requestId }
        send((answer as BridgeMessage.NewChatResult?)?.toDomain() ?: NewChatResult.Failed(NewChatFailure.NotSent))
    }.first()

    private fun BridgeMessage.NewChatResult.toDomain(): NewChatResult = when {
        ok && chatFile != null -> NewChatResult.Opened(chatFile)
        error == "notOpened" && chatFile != null -> NewChatResult.NotOpened(chatFile)
        else -> failureOf(error)?.let { NewChatResult.Failed(it, copy) } ?: noAnswer
    }

    private fun failureOf(error: String?): NewChatFailure? = when (error) {
        "busy" -> NewChatFailure.Busy
        "editing" -> NewChatFailure.Editing
        "notOpen" -> NewChatFailure.NotOpen
        "notLoaded" -> NewChatFailure.NotLoaded
        "copyFailed" -> NewChatFailure.CopyFailed
        "saveFailed" -> NewChatFailure.SaveFailed
        else -> null
    }

    internal companion object {
        const val TAG = "ContinueChat"

        /** For the whole start. Longer than the page's own limit, after which it begins no new step. */
        val START_LIMIT = 90.seconds
        private val noAnswer = NewChatResult.Failed(NewChatFailure.NoAnswer)
    }
}
