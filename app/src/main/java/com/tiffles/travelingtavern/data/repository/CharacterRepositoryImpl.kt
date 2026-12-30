package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeReply
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.CharacterInput
import com.tiffles.travelingtavern.data.bridge.mappers.toBridgeFields
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.session.CommandOrigin
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.session.ReturnCheck
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.lifecycle.AppForegroundTracker
import com.tiffles.travelingtavern.data.media.PictureEncoder
import com.tiffles.travelingtavern.data.media.PictureShape
import com.tiffles.travelingtavern.data.webview.Watchdog
import com.tiffles.travelingtavern.data.voice.PhoneVoiceStore
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterChanges
import com.tiffles.travelingtavern.domain.model.characters.CharacterName
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.chats.ChatActivity
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.characters.CreatedCharacter
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatBackgroundRepository
import com.tiffles.travelingtavern.domain.repository.ChatNotOpenedException
import com.tiffles.travelingtavern.domain.repository.CreateCharacterException
import com.tiffles.travelingtavern.domain.repository.CreateCharacterFailure
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterException
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterFailure
import com.tiffles.travelingtavern.domain.repository.DeleteChatResult
import com.tiffles.travelingtavern.domain.repository.EditCharacterException
import com.tiffles.travelingtavern.domain.repository.HiddenChatsRepository
import com.tiffles.travelingtavern.domain.repository.OtherChatUnsavedException
import com.tiffles.travelingtavern.domain.repository.UnsentTextRepository
import com.tiffles.travelingtavern.domain.repository.PageNotReadyException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.channelFlow

/** [CharacterRepository] backed by the JS bridge inside the shared WebView. */
@Singleton
class CharacterRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val holder: WebViewHolder,
    private val foreground: AppForegroundTracker,
    private val pictures: PictureEncoder,
    private val hiddenChats: HiddenChatsRepository,
    private val returnCheck: ReturnCheck,
    private val leaseStore: LeaseStateStore,
    private val voices: PhoneVoiceStore,
    private val unsentTexts: UnsentTextRepository,
    private val chatBackgrounds: ChatBackgroundRepository,
    @ApplicationScope private val scope: CoroutineScope
) : CharacterRepository {

    /**
     * How many Chat screens say they're showing. A count, not a flag: a new Chat screen can start
     * before the old one is cleared (back then open during the exit animation), and the old one's
     * close must not hide the new one.
     */
    private val visibleChats = AtomicInteger(0)

    /** The page's open chat may be behind (another page added messages while the app was away). */
    @Volatile private var chatStale = false

    init {
        scope.launch { foreground.returns.collect { onAppReturned() } }
    }

    override val characters: Flow<List<CharacterSummary>?> = bridge.characters

    override val chatActivity: Flow<List<ChatActivity>?> = bridge.chatActivity

    override val pageState: Flow<PageState> = holder.pageState

    override val generatingChat: Flow<ChatRef?> =
        combine(bridge.generating, bridge.openChat) { generating, open -> if (generating) open else null }

    override suspend fun refresh() {
        withTimeoutOrNull(REFRESH_TIMEOUT) {
            // Subscribe before asking, so a fast answer can't slip past.
            bridge.messages.sendAndAwait({ client.requestCharacters(fromServer = true) && client.requestRecentChats(CommandOrigin.User) }) {
                it is BridgeMessage.RecentChats || it.isErrorFrom(SOURCE_RECENT_CHATS)
            }
        }
    }

    override fun retry() = holder.retry()

    /** Capped at [DELETE_CHAT_TIMEOUT] including the wait for the page, so Tailscale off fails instead of hanging. */
    override suspend fun deleteChat(chat: ChatRef): DeleteChatResult {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(DELETE_CHAT_TIMEOUT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.deleteChat(requestId, chat.characterId, chat.chatFile) }) {
                it is BridgeMessage.ChatResult && it.requestId == requestId
            }
        } as? BridgeMessage.ChatResult
        if (answer?.ok != true) {
            Log.w(TAG, "Delete chat failed: ${answer?.error ?: "timed out"}")
            return when (answer?.error) {
                ERROR_BUSY -> DeleteChatResult.Busy
                ERROR_LOADING -> DeleteChatResult.ChatLoading
                else -> DeleteChatResult.Failed
            }
        }
        unsentTexts.keep(chat, "")
        refresh()
        return DeleteChatResult.Deleted
    }

    /**
     * Capped at [CREATE_CHARACTER_TIMEOUT] including the wait for the page. The page has read
     * SillyTavern's list again, so the refresh after a success doesn't go to the server.
     */
    override suspend fun createCharacter(character: NewCharacter): Result<CreatedCharacter> {
        val picture = character.pictureUri?.let { uri ->
            pictures.encode(uri, PictureShape.Card(character.pictureCrop))
                ?: return createFailure(CreateCharacterFailure.PictureUnreadable, "picture unreadable")
        }
        val input = CharacterInput(character.card.allValues().toBridgeFields(), picture)
        var sent = false
        // The IDs the page knew just before sending, to recognize the new card after a timeout.
        var knownIds: Set<String>? = null
        val requestId = UUID.randomUUID().toString()
        val reply = withTimeoutOrNull(CREATE_CHARACTER_TIMEOUT) {
            bridge.isReady.first { it }
            val send = suspend {
                knownIds = bridge.characters.value?.mapTo(HashSet()) { it.id }
                client.createCharacter(requestId, input).also { sent = it }
            }
            BridgeReply.Answered(bridge.messages.sendAndAwait(send) { it.isCharacterResult(requestId) })
        } ?: BridgeReply.TimedOut
        val answer = (reply as? BridgeReply.Answered)?.message as? BridgeMessage.CharacterResult
        return if (reply == BridgeReply.TimedOut || answer?.error == ERROR_NO_ANSWER) {
            onCreateUnanswered(sent, knownIds, CharacterName.clean(character.card.name), hasPicture = picture != null)
        } else {
            onCreateAnswered(answer)
        }
    }

    /**
     * Sent but unanswered: SillyTavern may still have created it. The list is re-read from the
     * server (waiting up to [CREATE_RECHECK_TIMEOUT]); a card that wasn't in [knownIds] and
     * carries [savedName] is the new one, so that counts as a success. Its picture is sent after the
     * card, so with [hasPicture] that one counts as missing. Otherwise [CreateCharacterFailure.MaybeSaved].
     */
    private suspend fun onCreateUnanswered(
        sent: Boolean,
        knownIds: Set<String>?,
        savedName: String,
        hasPicture: Boolean
    ): Result<CreatedCharacter> {
        if (!sent) return createFailure(CreateCharacterFailure.Failed, "page never got ready")
        withTimeoutOrNull(CREATE_RECHECK_TIMEOUT) {
            bridge.messages.sendAndAwait({ client.requestCharacters(fromServer = true) }) { it is BridgeMessage.Characters }
        }
        val found = knownIds?.let { known ->
            bridge.characters.value?.firstOrNull { it.id !in known && it.name == savedName }
        }
        if (found != null) {
            Log.w(TAG, "Create character: no answer in time, but the re-read list has the new card")
            return Result.success(CreatedCharacter(found.id, isPictureSaved = !hasPicture))
        }
        return createFailure(CreateCharacterFailure.MaybeSaved, "no answer in time")
    }

    /** [answer] null: the session lease refused the command, so nothing was sent. */
    private suspend fun onCreateAnswered(answer: BridgeMessage.CharacterResult?): Result<CreatedCharacter> {
        if (answer == null) return createFailure(CreateCharacterFailure.Failed, "refused by the session lease")
        val avatar = answer.avatar?.takeIf { answer.ok && it.isNotEmpty() }
            ?: return createFailure(CreateCharacterFailure.Failed, "SillyTavern said ${answer.error ?: "no avatar"}")
        client.requestCharacters(fromServer = false)
        if (!answer.pictureSaved) Log.w(TAG, "Create character: created without its picture")
        return Result.success(CreatedCharacter(avatar, answer.pictureSaved))
    }

    private fun createFailure(failure: CreateCharacterFailure, reason: String): Result<CreatedCharacter> {
        Log.w(TAG, "Create character failed: $reason")
        return Result.failure(CreateCharacterException(failure))
    }

    /**
     * Capped at [limit] including the wait for the page, so a hung or never-ready page ends in
     * the screen's error with Retry, never an endless spinner.
     */
    override suspend fun loadCharacterCard(characterId: String, limit: Duration): Result<CharacterCard> {
        val requestId = UUID.randomUUID().toString()
        val reply = withTimeoutOrNull(limit) {
            bridge.isReady.first { it }
            BridgeReply.Answered(
                bridge.messages.sendAndAwait({ client.requestCharacterCard(requestId, characterId) }) {
                    it is BridgeMessage.CharacterCard && it.requestId == requestId
                }
            )
        } ?: BridgeReply.TimedOut
        val answer = (reply as? BridgeReply.Answered)?.message as? BridgeMessage.CharacterCard
        return when {
            reply == BridgeReply.TimedOut -> editFailure("Load character", "no answer in time")
            answer == null -> editFailure("Load character", "refused by the session lease")
            !answer.ok -> editFailure("Load character", "SillyTavern said ${answer.error ?: "failed"}")
            else -> {
                if (answer.otherGreetings == null) Log.w(TAG, "The card's other greetings aren't a list of texts; left alone")
                Result.success(answer.toDomain())
            }
        }
    }

    /**
     * Capped at [UPDATE_CHARACTER_TIMEOUT] including the wait for the page. A timeout is a
     * plain failure (no "maybe saved"): `/char-update` merges, so saving again is harmless.
     * `/char-update` already re-read the card into SillyTavern's list, so the refresh after a
     * success doesn't go to the server.
     */
    override suspend fun updateCharacter(characterId: String, changes: CharacterChanges): Result<Unit> {
        val picture = changes.pictureUri?.let { uri ->
            pictures.encode(uri, PictureShape.Card(changes.pictureCrop)) ?: return editFailure("Update character", "picture unreadable")
        }
        val input = CharacterInput(changes.fields.toBridgeFields(), picture)
        return saveToCard("Update character", characterId) { requestId -> client.updateCharacter(requestId, characterId, input) }
    }

    /** Capped at [UPDATE_CHARACTER_TIMEOUT] of its own; a timeout is a plain failure, as for [updateCharacter]. */
    override suspend fun saveOtherGreetings(characterId: String, greetings: List<String>): Result<Unit> =
        saveToCard("Save other greetings", characterId) { requestId -> client.saveOtherGreetings(requestId, characterId, greetings) }

    /** Runs [send], a command that writes to [characterId]'s card, and waits for its `characterResult`. */
    private suspend fun saveToCard(action: String, characterId: String, send: suspend (requestId: String) -> Boolean): Result<Unit> {
        val requestId = UUID.randomUUID().toString()
        val reply = withTimeoutOrNull(UPDATE_CHARACTER_TIMEOUT) {
            bridge.isReady.first { it }
            BridgeReply.Answered(bridge.messages.sendAndAwait({ send(requestId) }) { it.isCharacterResult(requestId) })
        } ?: BridgeReply.TimedOut
        val answer = (reply as? BridgeReply.Answered)?.message as? BridgeMessage.CharacterResult
        return when {
            reply == BridgeReply.TimedOut -> editFailure(action, "no answer in time")
            answer == null -> editFailure(action, "refused by the session lease")
            !answer.ok -> editFailure(action, "SillyTavern said ${answer.error ?: "failed"}")
            answer.avatar != characterId -> editFailure(action, "wrong or empty avatar key")
            else -> {
                client.requestCharacters(fromServer = false)
                Result.success(Unit)
            }
        }
    }

    /**
     * Capped at [DELETE_CHARACTER_TIMEOUT] including the wait for the page. SillyTavern's
     * delete re-reads its own list (posted as `characters`), so a success needs no refresh. After
     * a failure of a command that was sent, the list is re-read from the server in the background
     * (it goes through the lease check, which may wait), so a delete that landed after the timeout
     * shows without keeping the caller past the bound.
     */
    override suspend fun deleteCharacter(characterId: String): Result<Unit> {
        var sent = false
        val requestId = UUID.randomUUID().toString()
        val reply = withTimeoutOrNull(DELETE_CHARACTER_TIMEOUT) {
            bridge.isReady.first { it }
            val send = suspend { client.deleteCharacter(requestId, characterId).also { sent = it } }
            BridgeReply.Answered(bridge.messages.sendAndAwait(send) { it.isCharacterResult(requestId) })
        } ?: BridgeReply.TimedOut
        val answer = (reply as? BridgeReply.Answered)?.message as? BridgeMessage.CharacterResult
        val failure = when {
            reply == BridgeReply.TimedOut -> DeleteCharacterFailure.Failed to "no answer in time"
            answer == null -> DeleteCharacterFailure.Refused to "refused by the session lease"
            !answer.ok -> answer.error.toDeleteFailure() to "SillyTavern said ${answer.error ?: ERROR_FAILED}"
            else -> null
        }
        if (failure == null) {
            forgetHiddenChats(characterId)
            forgetVoice(characterId)
            unsentTexts.forgetCharacter(characterId)
            chatBackgrounds.remove(characterId)
            return Result.success(Unit)
        }
        Log.w(TAG, "Delete character failed: ${failure.second}")
        if (sent) scope.launch { client.requestCharacters(fromServer = true) }
        return Result.failure(DeleteCharacterException(failure.first, failure.second))
    }

    private fun String?.toDeleteFailure() = when (this) {
        ERROR_BUSY -> DeleteCharacterFailure.Busy
        ERROR_LOADING -> DeleteCharacterFailure.ChatLoading
        else -> DeleteCharacterFailure.Failed
    }

    /** The character is gone either way; a failed settings write only leaves harmless stale keys. */
    private suspend fun forgetHiddenChats(characterId: String) {
        runCatching { hiddenChats.unhideCharacter(characterId) }
            .onFailure { Log.w(TAG, "Couldn't forget the deleted character's hidden chats", it) }
    }

    /** SillyTavern may give the file name to a new character, who shouldn't start with this one's voice. */
    private suspend fun forgetVoice(characterId: String) {
        try {
            voices.setCharacter(characterId, null)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't forget the deleted character's voice: ${e.javaClass.simpleName}")
        }
    }

    private fun <T> editFailure(action: String, reason: String): Result<T> {
        Log.w(TAG, "$action failed: $reason")
        return Result.failure(EditCharacterException(reason))
    }

    private fun BridgeMessage.isCharacterResult(requestId: String) =
        this is BridgeMessage.CharacterResult && this.requestId == requestId

    /**
     * Waits at most [PAGE_READY_TIMEOUT] for the page to be ready (a page that loaded but
     * whose bridge never reports ready would otherwise keep Chat on its cover for good). The wait
     * for `chatOpened` is then capped at [OPEN_CHAT_TIMEOUT]. A page that was loaded again meanwhile never answers what the one
     * before it was asked, so the new one is asked once more. Anything but this request's own
     * `chatOpened` is a [ChatNotOpenedException]: Chat then checks which character the page shows
     * before revealing it.
     */
    override suspend fun openChat(characterId: String, chatFile: String?, leaveUnsaved: Boolean): Result<String?> {
        if (!isPageReady()) return Result.failure(PageNotReadyException())
        val reload = chatStale
        chatStale = false
        val reply = requestOpen(characterId, chatFile, reload, leaveUnsaved) ?: run {
            if (!isPageReady()) return Result.failure(PageNotReadyException())
            requestOpen(characterId, chatFile, reload, leaveUnsaved)
        } ?: BridgeReply.TimedOut
        val answer = (reply as? BridgeReply.Answered)?.message
        val opened = answer as? BridgeMessage.ChatOpened
        if (opened == null) {
            if (answer?.isErrorFrom(SOURCE_UNSAVED_CHAT) == true) {
                Log.w(TAG, "Chat not opened: the one before it can't be saved")
                return Result.failure(OtherChatUnsavedException())
            }
            val reason = when {
                reply == BridgeReply.TimedOut -> "no chatOpened within $OPEN_CHAT_TIMEOUT"
                answer == null -> "refused by the session lease"
                else -> "SillyTavern didn't switch"
            }
            Log.w(TAG, "Chat not opened: $reason")
            return Result.failure(ChatNotOpenedException(reason))
        }
        if (chatFile != null && opened.chatFile != chatFile) {
            Log.w(TAG, "Requested chat file not found; opened the character's current chat")
        }
        return Result.success(opened.chatFile)
    }

    override fun setChatVisible(visible: Boolean) {
        if (visible) {
            visibleChats.incrementAndGet()
            return
        }
        val before = visibleChats.getAndUpdate { (it - 1).coerceAtLeast(0) }
        // The last Chat screen closed, so the Chats list shows again. SillyTavern saves a reply
        // only after its MESSAGE_RECEIVED handlers finish (and has no "saved" event), so the list
        // fetched on that event can miss the newest message; asking again here catches the saved file.
        if (before == 1) scope.launch { client.requestRecentChats(CommandOrigin.App) }
    }

    /**
     * Waits for the return's lease check first, so these commands' pre-check doesn't read before the
     * network is back. Sent as return commands: one refused (the lease still unreadable, or the page
     * parked) goes again once at the page's next holder report, while the app stays in the foreground.
     */
    private suspend fun onAppReturned() {
        val checked = returnCheck.await(RETURN_CHECK_LIMIT)
        if (!checked) Log.w(TAG, "Return check still running after $RETURN_CHECK_LIMIT; refreshing anyway")
        // Counted from the check's end, so the page's answer to onForeground() counts even if it came first.
        val reports = if (checked) returnCheck.reportsAtOpen else leaseStore.reports.value
        val refreshed = client.requestRecentChats(CommandOrigin.Return)
        val reloaded = refreshChatOnReturn(CommandOrigin.Return)
        if (refreshed && reloaded) return
        Log.i(TAG, "Return refresh refused; sending it again at the next holder report")
        if (!leaseStore.awaitHolderReport(reports, foreground.isForeground, ReturnCheck.REDO_WAIT)) {
            Log.i(TAG, "No holder report before leaving or within ${ReturnCheck.REDO_WAIT}; return refresh not sent again")
            return
        }
        if (!refreshed) client.requestRecentChats(CommandOrigin.App)
        if (!reloaded) refreshChatOnReturn(CommandOrigin.App)
    }

    /**
     * Has the open chat read again if a Chat screen shows and another page changed it meanwhile, else marks
     * it for a reload when one opens. False if refused.
     */
    private suspend fun refreshChatOnReturn(origin: CommandOrigin): Boolean {
        if (visibleChats.get() > 0) return client.reloadChat(origin, onlyIfChanged = true)
        chatStale = true
        return true
    }

    private fun BridgeMessage.isChatOpened(requestId: String) =
        this is BridgeMessage.ChatOpened && this.requestId == requestId

    private suspend fun isPageReady(): Boolean {
        val isReady = withTimeoutOrNull(PAGE_READY_TIMEOUT) { bridge.isReady.first { it } } != null
        if (!isReady) Log.w(TAG, "Page not ready within $PAGE_READY_TIMEOUT; chat not opened")
        return isReady
    }

    /** Asks the page to open a chat. Null when the page went away before it answered. */
    private suspend fun requestOpen(characterId: String, chatFile: String?, reload: Boolean, leaveUnsaved: Boolean): BridgeReply? {
        val requestId = UUID.randomUUID().toString()
        val replies = channelFlow {
            launch {
                bridge.isReady.first { !it }
                send(null)
            }
            send(
                BridgeReply.Answered(
                    bridge.messages.sendAndAwait({ client.selectCharacter(requestId, characterId, chatFile, reload, leaveUnsaved) }) {
                        it.isChatOpened(requestId) || it.isErrorFrom(SOURCE_SELECT_CHARACTER) || it.isErrorFrom(SOURCE_UNSAVED_CHAT)
                    }
                )
            )
        }
        var reply: BridgeReply? = BridgeReply.TimedOut
        withTimeoutOrNull(OPEN_CHAT_TIMEOUT) { reply = replies.first() }
        return reply
    }

    /**
     * Only the waited-for command's own error ends a wait, told apart by the error's [source].
     * Any other error (a persona sync, a lorebook list) is left to the timeout.
     */
    private fun BridgeMessage.isErrorFrom(source: String) =
        this is BridgeMessage.Error && this.source == source

    internal companion object {
        private const val TAG = "CharacterRepository"
        private val REFRESH_TIMEOUT = 5.seconds

        /**
         * A safety bound on the wait for the return check, which is bounded itself: a release in
         * flight (about 5.5 s), the server wait (30 s) and one last lease read (2 s).
         */
        private val RETURN_CHECK_LIMIT = 45.seconds

        /**
         * Longer than the page's own limits (3 s to switch, 15 s to load the chat, 55 s to save the one before once more) and the
         * lease check before them (10 s): only the page's answer tells that a chat isn't saved.
         */
        val OPEN_CHAT_TIMEOUT = 85.seconds

        /** How long opening a chat waits for the page to be ready: the page load watchdog's bound. */
        val PAGE_READY_TIMEOUT = Watchdog.LOAD_TIMEOUT

        /** `error` sources from `bridge.js` for opening a chat and for the recent-chats list. */
        private const val SOURCE_SELECT_CHARACTER = "selectCharacter"
        private const val SOURCE_UNSAVED_CHAT = "unsavedChat"
        private const val SOURCE_RECENT_CHATS = "recentChats"
        val DELETE_CHAT_TIMEOUT = 10.seconds

        /** As long as persona actions: the picture is uploaded as a second request. */
        val CREATE_CHARACTER_TIMEOUT = 20.seconds

        /** After a create without an answer: how long the re-read of the list from the server may take. */
        val CREATE_RECHECK_TIMEOUT = 5.seconds

        /** Like create: `/char-update` uploads a new picture as a second request. */
        val UPDATE_CHARACTER_TIMEOUT = 20.seconds

        /** Deleting a character, including the wait for the page. */
        val DELETE_CHARACTER_TIMEOUT = 15.seconds

        /** `characterResult` errors: a new character may exist, as the connection was lost; a reply is generating; anything else. */
        private const val ERROR_NO_ANSWER = "noAnswer"
        private const val ERROR_BUSY = "busy"
        private const val ERROR_LOADING = "loading"
        private const val ERROR_FAILED = "failed"
    }
}
