package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeReply
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.di.ApplicationScope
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
import com.tiffles.travelingtavern.domain.repository.UnsentTextRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** [ChatSessionRepository] backed by the JS bridge inside the shared WebView. */
@Singleton
class ChatSessionRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val unsentTexts: UnsentTextRepository,
    @ApplicationScope scope: CoroutineScope
) : ChatSessionRepository {

    override val generating: Flow<Boolean> = bridge.generating

    override val isEditing: Flow<Boolean> = bridge.isEditing
    override val stuckPage: Flow<StuckPage?> = bridge.stuckPage

    override val messageTaps: Flow<TappedMessage> =
        bridge.messages.filterIsInstance<BridgeMessage.MessageTapped>().map { it.toDomain() }

    override val latestActionTaps: Flow<LatestActionTap> =
        bridge.messages.filterIsInstance<BridgeMessage.LatestActionTapped>().mapNotNull { it.toDomain() }

    override val impersonations: Flow<WrittenForMe> =
        bridge.messages.filterIsInstance<BridgeMessage.ImpersonateReady>().mapNotNull { it.toDomain() }

    private val _untakenMessages = MutableSharedFlow<ChatRef>(extraBufferCapacity = 4)
    override val untakenMessages: Flow<ChatRef> = _untakenMessages.asSharedFlow()

    init {
        scope.launch { bridge.untakenMessages.collect(::keepUntaken) }
    }

    private fun keepUntaken(message: BridgeMessage.SendState) {
        val chat = ChatRef(message.characterId ?: return, message.chatFile ?: return)
        unsentTexts.keep(chat, listOf(message.text, unsentTexts.textOf(chat)).filter { it.isNotEmpty() }.joinToString("\n"))
        _untakenMessages.tryEmit(chat)
    }

    override val chatChanges: Flow<OpenChat> =
        bridge.messages.filterIsInstance<BridgeMessage.ChatChanged>().map { OpenChat(it.characterId, it.chatFile) }

    override val pageChat: Flow<OpenChat?> =
        combine(bridge.isReady, bridge.openChat) { ready, open ->
            if (ready) OpenChat(open?.characterId, open?.chatFile) else null
        }.distinctUntilChanged()

    override suspend fun runAction(
        messageId: Int,
        sendDate: String,
        action: MessageAction,
        characterId: String
    ): ChatActionResult =
        request(ACTION_TIMEOUT) { requestId ->
            client.messageAction(requestId, messageId, sendDate, action.wireName(), characterId)
        }

    override suspend fun send(text: String, characterId: String, onHandedOver: () -> Unit): ChatActionResult {
        var isHandedOver = false
        val result = request(ACTION_TIMEOUT) { requestId ->
            client.sendMessage(requestId, text, characterId) {
                isHandedOver = true
                onHandedOver()
            }
        }
        // The lease pre-check used up the time: the command was called off with it.
        return if (result == ChatActionResult.TimedOut && !isHandedOver) ChatActionResult.NotSent else result
    }

    override suspend fun regenerateReply(characterId: String): ChatActionResult =
        request(ACTION_TIMEOUT) { requestId -> client.regenerateReply(requestId, characterId) }

    override suspend fun impersonate(characterId: String): ChatActionResult =
        request(ACTION_TIMEOUT) { requestId -> client.impersonate(requestId, characterId) }

    override suspend fun writeScene(chat: ChatRef, action: SceneAction): ChatActionResult =
        request(ACTION_TIMEOUT) { requestId -> client.writeScene(requestId, chat.characterId, chat.chatFile, action.wireName()) }

    override suspend fun canWriteScene(chat: ChatRef, action: SceneAction): ChatActionResult =
        request(ACTION_TIMEOUT) { requestId -> client.canWriteScene(requestId, chat.characterId, chat.chatFile, action.wireName()) }

    override suspend fun stop() {
        client.stopGeneration()
    }

    override suspend fun finishEdit(save: Boolean): ChatActionResult =
        request(ACTION_TIMEOUT) { requestId -> client.finishEdit(requestId, save) }

    override suspend fun startNewChat(deleteCurrent: Boolean, characterId: String): ChatActionResult =
        request(NEW_CHAT_TIMEOUT) { requestId -> client.newChat(requestId, deleteCurrent, characterId) }

    override suspend fun reloadChat() {
        client.reloadChat()
    }

    override val places: Flow<ChatPlace> =
        bridge.messages.filterIsInstance<BridgeMessage.ChatPlace>().map { ChatPlace(ChatRef(it.characterId, it.chatFile), it.place) }

    override suspend fun followPlace(chat: ChatRef, place: String?) {
        client.followPlace(chat.characterId, chat.chatFile, place)
    }

    /**
     * Sends a command tagged with a new request ID and waits for its `chatResult`. A refusal by the
     * lease pre-check (nothing sent) is [ChatActionResult.Failed]; no answer in time is
     * [ChatActionResult.TimedOut], since the page may still have run it.
     */
    private suspend fun request(timeout: Duration, send: suspend (String) -> Boolean): ChatActionResult {
        val requestId = UUID.randomUUID().toString()
        val reply = withTimeoutOrNull(timeout) {
            BridgeReply.Answered(
                bridge.messages.sendAndAwait({ send(requestId) }) { it is BridgeMessage.ChatResult && it.requestId == requestId }
            )
        } ?: BridgeReply.TimedOut
        return when (reply) {
            BridgeReply.TimedOut -> ChatActionResult.TimedOut
            is BridgeReply.Answered -> (reply.message as? BridgeMessage.ChatResult)?.toDomain() ?: ChatActionResult.Failed
        }
    }

    private fun BridgeMessage.ChatResult.toDomain(): ChatActionResult = when {
        ok -> ChatActionResult.Done(text)
        error == ERROR_STALE -> ChatActionResult.Stale
        error == ERROR_BUSY -> ChatActionResult.Busy
        error == ERROR_LOADING -> ChatActionResult.Loading
        error == ERROR_NOT_LOADED -> ChatActionResult.NotLoaded
        error == ERROR_UNSAVED -> ChatActionResult.Unsaved
        error == ERROR_NOT_DELETED -> ChatActionResult.OldChatLeft
        error == ERROR_NOT_CONNECTED -> ChatActionResult.NotConnected
        else -> ChatActionResult.Failed
    }

    private fun BridgeMessage.MessageTapped.toDomain() = TappedMessage(
        messageId = messageId,
        sendDate = sendDate,
        senderName = name,
        isHidden = isHidden,
        isPicture = isPicture,
        deletesMemory = deletesMemory
    )

    private fun BridgeMessage.ImpersonateReady.toDomain(): WrittenForMe? {
        return WrittenForMe(ChatRef(characterId ?: return null, chatFile ?: return null), text)
    }

    /** The parser lets only the two wire names through. */
    private fun BridgeMessage.LatestActionTapped.toDomain(): LatestActionTap? {
        val action = when (action) {
            BridgeMessage.LatestActionTapped.REGENERATE -> MessageAction.Regenerate
            BridgeMessage.LatestActionTapped.CONTINUE -> MessageAction.Continue
            else -> return null
        }
        return LatestActionTap(messageId, sendDate, action)
    }

    internal companion object {
        val ACTION_TIMEOUT = 10.seconds
        /** Longer than the page takes at most to save the open chat once more (55 s) before it makes the new one. */
        val NEW_CHAT_TIMEOUT = 70.seconds
        private const val ERROR_STALE = "stale"
        private const val ERROR_BUSY = "busy"
        private const val ERROR_LOADING = "loading"
        private const val ERROR_NOT_LOADED = "notLoaded"
        private const val ERROR_UNSAVED = "unsaved"
        private const val ERROR_NOT_DELETED = "notDeleted"
        private const val ERROR_NOT_CONNECTED = "notConnected"

        /** The action names `bridge.js` understands. */
        fun MessageAction.wireName(): String = when (this) {
            MessageAction.Regenerate -> "regenerate"
            MessageAction.Continue -> "continue"
            MessageAction.Copy -> "copy"
            MessageAction.Edit -> "edit"
            MessageAction.Branch -> "branch"
            MessageAction.Hide -> "hide"
            MessageAction.Show -> "show"
            MessageAction.Delete -> "delete"
        }

        /** The names `scene.js` knows them by. */
        private fun SceneAction.wireName(): String = when (this) {
            SceneAction.StirThingsUp -> "stir"
            SceneAction.TheirSide -> "side"
            SceneAction.VoiceNote -> "voice"
        }
    }
}
