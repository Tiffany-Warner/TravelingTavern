package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.lorebooks.ChatLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.DeletableLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration

/** In-memory [LorebookRepository] for tests. Set the flows and results directly. */
class FakeLorebookRepository : LorebookRepository {
    override val lorebooks = MutableStateFlow<List<Lorebook>?>(null)
    override val pageState = MutableStateFlow<PageState>(PageState.Ready)
    override val entriesChanged = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** When set, entry reads suspend until it completes. */
    var entriesGate: CompletableDeferred<Unit>? = null

    /** Entries per lorebook; a missing name answers NotFound. */
    val entriesByName = mutableMapOf<String, List<LorebookEntry>>()

    /** When set, every action fails with this. */
    var failure: LorebookFailure? = null

    /** When set, actions suspend until it completes. */
    var actionGate: CompletableDeferred<Unit>? = null

    var refreshCalls = 0

    /** When set, [refresh] suspends until it completes. */
    var refreshGate: CompletableDeferred<Unit>? = null
    var retryCalls = 0
    var entriesCalls = 0
    val created = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    val globalChanges = mutableListOf<Pair<String, Boolean>>()

    /** (lorebook, characterId, tied) per tie or untie. */
    val tieChanges = mutableListOf<Triple<String, String, Boolean>>()

    /** (lorebook, characterId) per Primary untie. */
    val primaryUnties = mutableListOf<Pair<String, String>>()

    /** What [chatLorebook] answers; [chatLorebookFailure] makes the read fail instead. */
    var chatBook = ChatLorebook(name = null, memoryBooksSavesHere = false)
    var chatLorebookFailure: LorebookFailure? = null
    var chatLorebookReads = 0

    /** (characterId, chatFile, lorebook) per chat lorebook write; a write also updates [chatBook]. */
    val chatLorebookChanges = mutableListOf<Triple<String, String, String?>>()
    /** The entry as the server has it by now; null: as it was loaded. */
    var onServer: LorebookEntry? = null

    val savedEntries = mutableListOf<Pair<String, LorebookEntry>>()
    val deletedEntries = mutableListOf<Pair<String, Int>>()
    val pictureChanges = mutableListOf<Pair<String, LorebookPicture?>>()
    val photoChanges = mutableListOf<Pair<String, String>>()
    val photoCrops = mutableListOf<PhotoCrop>()

    override suspend fun refresh() {
        refreshCalls++
        refreshGate?.await()
    }

    override fun retry() {
        retryCalls++
    }

    override suspend fun entries(name: String): Result<List<LorebookEntry>> {
        entriesCalls++
        entriesGate?.await()
        failure?.let { return fail(it) }
        return entriesByName[name]?.let { Result.success(it) } ?: fail(LorebookFailure.NotFound)
    }

    override suspend fun create(name: String): Result<String> = act { created += name; name }

    /** (characterId, again) per card lorebook added. */
    val addedCardLorebooks = mutableListOf<Pair<String, Boolean>>()

    override suspend fun addCardLorebook(characterId: String, again: Boolean): Result<Unit> {
        addedCardLorebooks += characterId to again
        return act { }
    }

    override suspend fun stopAddingCardLorebook() = Unit

    override suspend fun delete(name: String): Result<Unit> = act { deleted += name }

    /** What [deletableLorebook] answers; suspends until [deletableGate], when set, completes. */
    var deletable: DeletableLorebook = DeletableLorebook.None
    var deletableGate: CompletableDeferred<Unit>? = null
    val deletableReads = mutableListOf<ChatRef>()

    override suspend fun deletableLorebook(chat: ChatRef): DeletableLorebook {
        deletableReads += chat
        deletableGate?.await()
        return deletable
    }

    override suspend fun deleteUnused(name: String): Result<Unit> = act { deleted += name }

    override suspend fun setGlobal(name: String, enabled: Boolean): Result<Unit> =
        act { globalChanges += name to enabled }

    override suspend fun setCharacterLorebook(lorebook: String, characterId: String, tied: Boolean): Result<Unit> =
        act { tieChanges += Triple(lorebook, characterId, tied) }

    override suspend fun untiePrimaryLorebook(lorebook: String, characterId: String): Result<Unit> =
        act { primaryUnties += lorebook to characterId }

    override suspend fun chatLorebook(characterId: String, chatFile: String, limit: Duration): Result<ChatLorebook> {
        chatLorebookReads++
        chatLorebookFailure?.let { return fail(it) }
        return Result.success(chatBook)
    }

    override suspend fun setChatLorebook(characterId: String, chatFile: String, lorebook: String?): Result<Unit> = act {
        chatLorebookChanges += Triple(characterId, chatFile, lorebook)
        chatBook = chatBook.copy(name = lorebook)
    }

    override suspend fun saveEntry(lorebook: String, entry: LorebookEntry, loaded: LorebookEntry?): Result<Int?> = act {
        if (isChanged(loaded)) return fail(LorebookFailure.Changed)
        savedEntries += lorebook to entry
        entry.uid ?: NEW_UID
    }

    override suspend fun deleteEntry(lorebook: String, uid: Int, loaded: LorebookEntry?): Result<Unit> = act {
        if (isChanged(loaded)) return fail(LorebookFailure.Changed)
        deletedEntries += lorebook to uid
    }

    private fun isChanged(loaded: LorebookEntry?) = loaded != null && onServer != null && loaded != onServer

    /** (lorebook, uids) per clear; the entries are gone from [entriesByName], as on the server. */
    val clearedEntries = mutableListOf<Pair<String, List<Int>>>()

    override suspend fun clearEntries(lorebook: String, uids: List<Int>): Result<Unit> = act {
        clearedEntries += lorebook to uids
        entriesByName[lorebook] = entriesByName[lorebook].orEmpty().filterNot { it.uid in uids }
    }

    override suspend fun setPicture(lorebook: String, picture: LorebookPicture?): Result<Unit> =
        act { pictureChanges += lorebook to picture }

    override suspend fun setPhoto(lorebook: String, uri: String, crop: PhotoCrop): Result<Unit> = act {
        photoChanges += lorebook to uri
        photoCrops += crop
    }

    private suspend inline fun <T> act(block: () -> T): Result<T> {
        actionGate?.await()
        failure?.let { return fail(it) }
        return Result.success(block())
    }

    private fun <T> fail(reason: LorebookFailure): Result<T> = Result.failure(LorebookException(reason))

    companion object {
        const val NEW_UID = 99
    }
}

fun lorebook(
    name: String,
    global: Boolean = false,
    characterIds: List<String> = emptyList(),
    personaNames: List<String> = emptyList(),
    entryCount: Int? = 3,
    picture: LorebookPicture? = null,
    primaryCharacterIds: List<String> = emptyList()
) = Lorebook(name, entryCount, global, characterIds, personaNames, picture, primaryCharacterIds)

fun entry(uid: Int?, title: String = "Entry $uid", keywords: List<String> = listOf("k"), content: String = "c", enabled: Boolean = true) =
    LorebookEntry(uid, title, keywords, content, enabled)
