package com.tiffles.travelingtavern.domain.repository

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
import kotlinx.coroutines.flow.Flow

/**
 * The open chat in SillyTavern: what happens in it and the commands the Chat screen sends.
 * Everything runs through SillyTavern's own code (the JS bridge).
 */
interface ChatSessionRepository {

    /** True while SillyTavern is generating (a reply or impersonate). */
    val generating: Flow<Boolean>

    /** True while a message is open in SillyTavern's editor. */
    val isEditing: Flow<Boolean>

    /**
     * What SillyTavern has been stuck at for longer than the bridge's bound, null for nothing. Only a
     * page reload ends it if the server never answers.
     */
    val stuckPage: Flow<StuckPage?>

    /** Messages the user tapped in the page. */
    val messageTaps: Flow<TappedMessage>

    /** Taps on Regenerate or Continue under the latest message. */
    val latestActionTaps: Flow<LatestActionTap>

    /** Text impersonate wrote for the user, with the chat it is for. */
    val impersonations: Flow<WrittenForMe>

    /**
     * Chats with a message that SillyTavern never took, although it was handed over: its text is already back in
     * [UnsentTextRepository], in front of what was typed since.
     */
    val untakenMessages: Flow<ChatRef>

    /** Each time the page switches chats (branch, new chat, restart, another character). */
    val chatChanges: Flow<OpenChat>

    /**
     * The chat the page has open now: null while the page is loading or reloading, then its open
     * chat once it is ready ([OpenChat.characterId] null for none or a group chat).
     */
    val pageChat: Flow<OpenChat?>

    /**
     * Runs [action] on message [messageId], unless it no longer has [sendDate] (it changed
     * meanwhile) or the page doesn't show character [characterId]: [ChatActionResult.Stale].
     */
    suspend fun runAction(messageId: Int, sendDate: String, action: MessageAction, characterId: String): ChatActionResult

    /**
     * Sends [text] into character [characterId]'s chat through SillyTavern's own send.
     * [ChatActionResult.Stale]: the page shows another character, nothing sent.
     * [ChatActionResult.NotConnected]: no model is connected, nothing sent.
     * [ChatActionResult.Failed]: refused by the session lease, nothing sent.
     * [ChatActionResult.NotSent]: it took too long to get it to the page, and it won't be sent any more.
     * [ChatActionResult.TimedOut]: sent, no answer in time (the message may be in the chat).
     * [onHandedOver]: the page has it now; a cancel before that means that nothing was sent.
     */
    suspend fun send(text: String, characterId: String, onHandedOver: () -> Unit = {}): ChatActionResult

    /**
     * A reply to the user's message that's last in the chat, with SillyTavern's own regenerate
     * (nothing deleted or added again). [ChatActionResult.Stale] when the last message isn't the
     * user's or the page doesn't show character [characterId].
     */
    suspend fun regenerateReply(characterId: String): ChatActionResult

    /** SillyTavern's impersonate (Write for me) in character [characterId]'s chat; its text arrives on [impersonations]. */
    suspend fun impersonate(characterId: String): ChatActionResult

    /**
     * Starts the one reply [action] asks for in [chat]; done once it started, however long it then takes.
     * [ChatActionResult.Stale]: [chat] isn't the page's open one. [ChatActionResult.Busy]: a reply is being
     * written or saved. After these and [ChatActionResult.NotConnected] nothing was sent.
     */
    suspend fun writeScene(chat: ChatRef, action: SceneAction): ChatActionResult

    /** What [writeScene] would answer now. Starts nothing. */
    suspend fun canWriteScene(chat: ChatRef, action: SceneAction): ChatActionResult

    suspend fun stop()

    /** Closes the message editor, keeping what was typed ([save]) or not. While the chat is being read a save is refused and the editor stays. */
    suspend fun finishEdit(save: Boolean): ChatActionResult

    /**
     * Start new chat, or Restart chat (the current chat is deleted) when [deleteCurrent], for
     * character [characterId]: [ChatActionResult.Stale], nothing done, when the page shows another.
     * [ChatActionResult.Unsaved], nothing done, when the current chat stays and can't be saved. [ChatActionResult.OldChatLeft] when the new chat was
     * started but the old one wasn't deleted.
     */
    suspend fun startNewChat(deleteCurrent: Boolean, characterId: String): ChatActionResult

    /** Re-reads the open chat from the server (after a running generation ends). */
    suspend fun reloadChat()

    /** Where the page's open chat stands, each time that changed, once [followPlace] was called for this page. */
    val places: Flow<ChatPlace>

    /**
     * [chat] is open in the page: [places] tells from now on where it stands. A [place] from there, of the same
     * chat, is where the page scrolls it first; null leaves it where it is.
     */
    suspend fun followPlace(chat: ChatRef, place: String?)

}
