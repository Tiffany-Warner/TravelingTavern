package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.ChatActionResult
import com.tiffles.travelingtavern.domain.model.chats.ChatPlace
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.LatestActionTap
import com.tiffles.travelingtavern.domain.model.chats.MessageAction
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.chats.SceneAction
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.domain.model.chats.TappedMessage
import com.tiffles.travelingtavern.domain.model.chats.WrittenForMe
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [ChatSessionRepository] for tests: emit page events, read back the commands. */
class FakeChatSessionRepository : ChatSessionRepository {
    override val generating = MutableStateFlow(false)
    override val isEditing = MutableStateFlow(false)
    override val stuckPage = MutableStateFlow<StuckPage?>(null)
    override val messageTaps = MutableSharedFlow<TappedMessage>(extraBufferCapacity = 8)
    override val latestActionTaps = MutableSharedFlow<LatestActionTap>(extraBufferCapacity = 8)
    override val impersonations = MutableSharedFlow<WrittenForMe>(extraBufferCapacity = 8)
    override val untakenMessages = MutableSharedFlow<ChatRef>(extraBufferCapacity = 8)
    override val chatChanges = MutableSharedFlow<OpenChat>(extraBufferCapacity = 8)
    override val pageChat = MutableStateFlow<OpenChat?>(null)

    /** Every [runAction]: message index, `send_date`, action. */
    val actions = mutableListOf<Triple<Int, String, MessageAction>>()
    val sent = mutableListOf<String>()
    val newChats = mutableListOf<Boolean>()
    var impersonateCalls = 0
    var stopCalls = 0
    var reloadCalls = 0

    /** The character every send, regenerate, message action and new chat named, in order. */
    val actedFor = mutableListOf<String>()

    /** What [runAction] answers. */
    var actionResult: ChatActionResult = ChatActionResult.Done()

    /** What [startNewChat] answers. */
    var newChatResult: ChatActionResult = ChatActionResult.Done()

    /** True: [runAction] waits for [releaseAction] before answering. */
    var actionSuspends = false
    private val actionGate = CompletableDeferred<Unit>()

    fun releaseAction() {
        actionGate.complete(Unit)
    }

    override suspend fun runAction(
        messageId: Int,
        sendDate: String,
        action: MessageAction,
        characterId: String
    ): ChatActionResult {
        actions += Triple(messageId, sendDate, action)
        actedFor += characterId
        if (actionSuspends) actionGate.await()
        return actionResult
    }

    /** What [send] answers; Done and TimedOut reached the page (in [sent]), anything else didn't. */
    var sendResult: ChatActionResult = ChatActionResult.Done()

    /** Every [send] call, sent or not. */
    var sendCalls = 0

    /** True: [send] waits for [releaseSend] before answering (typing meanwhile). */
    var sendSuspends = false

    /** True: [send] has reached the page, which never answers. */
    var sendAnswerSuspends = false
    private var sendGate = CompletableDeferred<Unit>()

    fun releaseSend() {
        sendGate.complete(Unit)
        sendGate = CompletableDeferred()
    }

    override suspend fun send(text: String, characterId: String, onHandedOver: () -> Unit): ChatActionResult {
        sendCalls++
        actedFor += characterId
        if (sendSuspends) sendGate.await()
        if (sendResult == ChatActionResult.NotSent) return sendResult
        onHandedOver()
        if (sendAnswerSuspends) awaitCancellation()
        if (sendResult is ChatActionResult.Done || sendResult == ChatActionResult.TimedOut) sent += text
        return sendResult
    }

    var regenerateReplyCalls = 0

    /** What [regenerateReply] answers. */
    var regenerateReplyResult: ChatActionResult = ChatActionResult.Done()

    override suspend fun regenerateReply(characterId: String): ChatActionResult {
        regenerateReplyCalls++
        actedFor += characterId
        return regenerateReplyResult
    }

    /** What [impersonate] answers. */
    var impersonateResult: ChatActionResult = ChatActionResult.Done()

    override suspend fun impersonate(characterId: String): ChatActionResult {
        impersonateCalls++
        actedFor += characterId
        return impersonateResult
    }

    /** Every [writeScene]; it answers and waits like [runAction]. */
    val sceneActions = mutableListOf<Pair<ChatRef, SceneAction>>()

    override suspend fun writeScene(chat: ChatRef, action: SceneAction): ChatActionResult {
        sceneActions += chat to action
        if (actionSuspends) actionGate.await()
        return actionResult
    }

    /** What [canWriteScene] answers, and what it was asked for. */
    var canWriteResult: ChatActionResult = ChatActionResult.Done()
    val sceneChecks = mutableListOf<Pair<ChatRef, SceneAction>>()

    override suspend fun canWriteScene(chat: ChatRef, action: SceneAction): ChatActionResult {
        sceneChecks += chat to action
        if (actionSuspends) actionGate.await()
        return canWriteResult
    }

    override suspend fun stop() {
        stopCalls++
    }

    /** Every [finishEdit]: saved or not. It answers like [runAction]. */
    val finishedEdits = mutableListOf<Boolean>()

    override suspend fun finishEdit(save: Boolean): ChatActionResult {
        finishedEdits += save
        return actionResult
    }

    override suspend fun startNewChat(deleteCurrent: Boolean, characterId: String): ChatActionResult {
        newChats += deleteCurrent
        actedFor += characterId
        return newChatResult
    }

    override suspend fun reloadChat() {
        reloadCalls++
    }

    override val places = MutableSharedFlow<ChatPlace>(extraBufferCapacity = 8)

    /** Every [followPlace] call. */
    val followed = mutableListOf<ChatPlace>()

    override suspend fun followPlace(chat: ChatRef, place: String?) {
        followed += ChatPlace(chat, place)
    }

}

fun tappedMessage(
    id: Int = 3,
    isUser: Boolean = false,
    isHidden: Boolean = false
) = TappedMessage(
    messageId = id,
    sendDate = "2026-11-19T15:0$id:00.000Z",
    senderName = if (isUser) "User" else "Tide Pods",
    isHidden = isHidden
)
