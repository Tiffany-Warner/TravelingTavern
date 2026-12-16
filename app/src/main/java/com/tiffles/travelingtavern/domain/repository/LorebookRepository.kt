package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.lorebooks.ChatLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow

/** Why a lorebook action failed. */
enum class LorebookFailure {
    /** The lorebook or entry no longer exists. */
    NotFound,

    /** A lorebook with that name (ignoring case and accents) already exists. */
    NameTaken,

    /** SillyTavern reported an error, or didn't answer in time. */
    Failed,

    /** A reply is generating or not saved yet, so the chat can't be saved now. */
    Busy,

    /**
     * A create (lorebook or new entry) got no answer in time: SillyTavern may still have saved it,
     * so a retry could make a second one.
     */
    MaybeSaved
}

/** Carries a [LorebookFailure] inside a [Result]. */
class LorebookException(val failure: LorebookFailure) : Exception(failure.name)

/**
 * The user's lorebooks (World Info) as SillyTavern reports them. Every read and write runs
 * SillyTavern's own World Info code through the JS bridge.
 */
interface LorebookRepository {

    /** Every lorebook, or null until SillyTavern has reported them this session. */
    val lorebooks: Flow<List<Lorebook>?>

    /** Whether the SillyTavern page is loading, ready or failed. */
    val pageState: Flow<PageState>

    /** Emits a lorebook's name after one of its entries was saved or deleted. */
    val entriesChanged: SharedFlow<String>

    /** Re-reads the list and every lorebook from the server. Returns once done, or after a timeout. */
    suspend fun refresh()

    /** Reloads the SillyTavern page after an error. */
    fun retry()

    /**
     * Emits each time a freshly loaded SillyTavern page reports it is ready (after a reload, Use
     * here or a takeover). An event, never the current state: a page that is about to be replaced
     * doesn't count.
     */
    val pageReady: Flow<Unit>

    /**
     * Reloads the SillyTavern page and waits for the new page to be ready, at most the page-ready
     * bound. False if it wasn't ready in time (server unreachable, page parked or stuck).
     */
    suspend fun reloadPage(): Boolean

    /** The entries of [name], read fresh from the server, in SillyTavern's display order. */
    suspend fun entries(name: String): Result<List<LorebookEntry>>

    /** Creates an empty lorebook; returns the name SillyTavern saved it under. */
    suspend fun create(name: String): Result<String>

    /** Deletes a lorebook the way SillyTavern's own Delete button does. */
    suspend fun delete(name: String): Result<Unit>

    /** Turns [name] on or off for every chat. */
    suspend fun setGlobal(name: String, enabled: Boolean): Result<Unit>

    /**
     * Ties [lorebook] to character [characterId] as one of its Additional Lorebooks ([tied] true),
     * or unties it. SillyTavern works out the new list from its current settings; the card and
     * its Primary Lorebook are never written. [LorebookFailure.NotFound]: the character or the
     * lorebook is gone.
     */
    suspend fun setCharacterLorebook(lorebook: String, characterId: String, tied: Boolean): Result<Unit>

    /**
     * Unties [lorebook] as character [characterId]'s Primary Lorebook: one card write that clears
     * the Primary and drops the card's embedded copy of it, so the desktop can't later offer to
     * import that old copy over the lorebook. The lorebook itself stays. [LorebookFailure.NotFound]:
     * the character is gone; [LorebookFailure.Failed] also when its Primary had already changed.
     */
    suspend fun untiePrimaryLorebook(lorebook: String, characterId: String): Result<Unit>

    /**
     * Character [characterId]'s chat [chatFile]'s lorebook, read from the page.
     * [LorebookFailure.NotFound]: that chat isn't the one the page has open.
     */
    suspend fun chatLorebook(characterId: String, chatFile: String): Result<ChatLorebook>

    /**
     * Makes [lorebook] character [characterId]'s chat [chatFile]'s lorebook (null removes it),
     * saved in the chat file's metadata by SillyTavern. [LorebookFailure.Busy]: a reply is
     * generating or not saved yet; [LorebookFailure.NotFound]: the chat isn't the page's open
     * chat; [LorebookFailure.Failed] also when the lorebook is gone.
     */
    suspend fun setChatLorebook(characterId: String, chatFile: String, lorebook: String?): Result<Unit>

    /**
     * Saves [entry] into [lorebook] (a new one if its uid is null); returns its uid, or null for
     * a new entry when SillyTavern's answer didn't include one. Fields the app doesn't edit stay
     * as SillyTavern has them.
     */
    suspend fun saveEntry(lorebook: String, entry: LorebookEntry): Result<Int?>

    suspend fun deleteEntry(lorebook: String, uid: Int): Result<Unit>

    /**
     * Saves [picture] as [lorebook]'s cover (null removes it), in the lorebook file through
     * SillyTavern's own load and save. Nothing else in the file changes.
     */
    suspend fun setPicture(lorebook: String, picture: LorebookPicture?): Result<Unit>

    /**
     * Keeps the [crop] part of the photo at [uri] (a content URI from the photo picker or the
     * file browser), shrinks it, uploads it into
     * SillyTavern's user images and saves it as [lorebook]'s cover. A photo it replaces is
     * deleted once the new one is saved.
     */
    suspend fun setPhoto(lorebook: String, uri: String, crop: PhotoCrop): Result<Unit>

    /** Tokens in [text] with SillyTavern's current tokenizer, or null if it didn't answer. */
    suspend fun countTokens(text: String): Int?
}
