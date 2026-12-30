package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterChanges
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.chats.ChatActivity
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.characters.CreatedCharacter
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.PageState
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The user's characters and chats as SillyTavern reports them. Today the source is the JS
 * bridge; a TravelingTavern-Bridge endpoint can replace it without touching the UI.
 */
interface CharacterRepository {

    /** The whole library, or null until SillyTavern has reported it this session. */
    val characters: Flow<List<CharacterSummary>?>

    /** Latest activity per chat file, or null until SillyTavern has reported it. */
    val chatActivity: Flow<List<ChatActivity>?>

    /** The chat SillyTavern is generating a reply in right now, or null when it isn't generating. */
    val generatingChat: Flow<ChatRef?>

    /** Whether the SillyTavern page is loading, ready or failed (server unreachable, login, …). */
    val pageState: Flow<PageState>

    /** Asks SillyTavern for fresh lists. Returns once they arrived, or after a timeout. */
    suspend fun refresh()

    /**
     * Deletes [chat] in SillyTavern (its own delete; the app never touches chat files) and
     * re-reads the lists when it did.
     */
    suspend fun deleteChat(chat: ChatRef): DeleteChatResult

    /**
     * Creates [character], all but its other greetings (see [saveOtherGreetings]), with SillyTavern's
     * own create code (the app never writes a card), then
     * refreshes the list from the page. Succeeds once the character exists, also when only its picture
     * is missing, or fails with a [CreateCharacterException] whose [CreateCharacterFailure] says why.
     */
    suspend fun createCharacter(character: NewCharacter): Result<CreatedCharacter>

    /**
     * Reads [characterId]'s card fresh from the server with SillyTavern's own code (so a change
     * made on the desktop shows). Fails with an [EditCharacterException] when it isn't known, the
     * read failed, the session lease refused it or no answer came within [limit].
     */
    suspend fun loadCharacterCard(characterId: String, limit: Duration = LOAD_CARD_LIMIT): Result<CharacterCard>

    /**
     * Saves [changes] to [characterId] with SillyTavern's own update code, which merges them into
     * the card on the server (every other field stays as it is), then refreshes the list from the
     * page. Any failure (unreadable picture, SillyTavern error, refused, no answer in time) is
     * one [EditCharacterException]: saving the same changes again is harmless.
     */
    suspend fun updateCharacter(characterId: String, changes: CharacterChanges): Result<Unit>

    /**
     * Replaces all of [characterId]'s other greetings with [greetings]; every other field stays as it
     * is. Succeeds only once the card, read again, holds exactly these. Any failure is one
     * [EditCharacterException]: saving the same list again is harmless.
     */
    suspend fun saveOtherGreetings(characterId: String, greetings: List<String>): Result<Unit>

    /**
     * Deletes [characterId], its picture and all of its chats with SillyTavern's own delete code,
     * then forgets the app's hidden-chats entries for it. Fails within the bound with a
     * [DeleteCharacterException] (refused, busy, not found, an error, no answer in time); when the
     * command was sent, the list is then re-read from the server in the background, so a delete
     * that went through late still shows as gone.
     */
    suspend fun deleteCharacter(characterId: String): Result<Unit>

    /** Reloads the SillyTavern page after an error. */
    fun retry()

    /**
     * Opens [characterId]'s chat in SillyTavern (waiting a bounded time for the page to be ready
     * first): [chatFile] (without `.jsonl`) if it exists, else the character's current chat.
     * Succeeds once SillyTavern has drawn it and it has stopped scrolling, with the chat file that
     * opened. Fails with [PageNotReadyException] when the page never got ready, and with
     * [ChatNotOpenedException] when the open was refused, failed or got no answer in time (the page
     * may still show another character, for example while that one's reply generates). A chat
     * marked stale is re-read first. Fails with [OtherChatUnsavedException] when the chat that is open now has something new
     * that can't be saved; [leaveUnsaved] opens this one all the same.
     */
    suspend fun openChat(characterId: String, chatFile: String? = null, leaveUnsaved: Boolean = false): Result<String?>

    /**
     * A Chat screen started showing ([visible] true) or closed (false); each Chat screen calls it
     * once each way, and a new one may start before the old one closes. While any is showing, the
     * open chat is re-read when the app comes back from the background; otherwise it is marked
     * stale (re-read on the next open).
     */
    fun setChatVisible(visible: Boolean)

    companion object {
        val LOAD_CARD_LIMIT = 10.seconds
    }
}

/** Why creating a character failed. */
enum class CreateCharacterFailure {
    /** The picked picture couldn't be read; nothing was sent. */
    PictureUnreadable,

    /**
     * Sent, but no answer in time: SillyTavern may still have created it, so a retry could make a
     * second card (a taken name gets a new file). The list was re-read from the server and showed
     * no new card with that name (one that did counts as a success).
     */
    MaybeSaved,

    /** SillyTavern reported an error, the session lease refused it, or the page never got ready. */
    Failed
}

class CreateCharacterException(val failure: CreateCharacterFailure) : Exception(failure.name)

/** What deleting a chat came to. */
enum class DeleteChatResult {
    Deleted,

    /** The chat's reply is generating or not saved yet; nothing was deleted. */
    Busy,

    /** It is the open chat, still being read; nothing was deleted. */
    ChatLoading,

    /** Server unreachable, already gone, a SillyTavern error or no answer in time. */
    Failed
}

/** Why deleting a character failed. */
enum class DeleteCharacterFailure {
    /** SillyTavern refused because a reply is generating. */
    Busy,

    /** The open chat is still being read; nothing was deleted. */
    ChatLoading,

    /** The session lease refused it before anything was sent; its scrim already says why. */
    Refused,

    /** Not found, a SillyTavern error, or no answer in time. */
    Failed
}

/** Deleting a character failed for [failure]; [message] is for the log only. */
class DeleteCharacterException(val failure: DeleteCharacterFailure, message: String) : Exception(message)

/** Loading or saving a character's card for Edit character failed; [message] is for the log only. */
class EditCharacterException(message: String) : Exception(message)

/** The SillyTavern page didn't report that it was ready in time, so nothing could be opened in it. */
class PageNotReadyException : Exception("Page not ready")

/**
 * The page didn't confirm opening the chat: refused by the session lease, an error, or no answer in
 * time. SillyTavern ignores a character switch while a reply generates, so the page may still show
 * the character it had.
 */
class ChatNotOpenedException(message: String) : Exception(message)

/** The chat that is open can't be saved, and what is new in it would be lost with another one opened: it stays open. */
class OtherChatUnsavedException : Exception("The open chat can't be saved")
