package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterChanges
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.chats.ChatActivity
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.characters.CreatedCharacter
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.DeleteChatResult
import com.tiffles.travelingtavern.domain.repository.ChatNotOpenedException
import com.tiffles.travelingtavern.domain.repository.CreateCharacterException
import com.tiffles.travelingtavern.domain.repository.CreateCharacterFailure
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterException
import com.tiffles.travelingtavern.domain.repository.EditCharacterException
import com.tiffles.travelingtavern.domain.repository.OtherChatUnsavedException
import com.tiffles.travelingtavern.domain.repository.PageNotReadyException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration
import java.time.Instant

/** In-memory [CharacterRepository] for tests; set the flows directly. */
class FakeCharacterRepository : CharacterRepository {
    override val characters = MutableStateFlow<List<CharacterSummary>?>(null)
    override val chatActivity = MutableStateFlow<List<ChatActivity>?>(null)
    override val pageState = MutableStateFlow<PageState>(PageState.Ready)
    override val generatingChat = MutableStateFlow<ChatRef?>(null)

    var refreshCalls = 0
    var retryCalls = 0
    val openedChats = mutableListOf<String>()
    val requestedChatFiles = mutableListOf<String?>()
    var visibleNow = false
    val deletedChats = mutableListOf<ChatRef>()

    /** What [deleteChat] reports. */
    var deleteResult = DeleteChatResult.Deleted

    /** When set, [deleteChat] suspends until it completes. */
    var deleteGate: CompletableDeferred<Unit>? = null

    /** What [openChat] reports as opened; by default the requested file, or this when none was requested. */
    var currentChatFile: String? = "current"

    /** When set, [refresh] suspends until it completes. */
    var refreshGate: CompletableDeferred<Unit>? = null

    /** When set, [openChat] suspends until it completes (SillyTavern still drawing the chat). */
    var openGate: CompletableDeferred<Unit>? = null

    override suspend fun refresh() {
        refreshCalls++
        refreshGate?.await()
    }

    override suspend fun deleteChat(chat: ChatRef): DeleteChatResult {
        deletedChats += chat
        deleteGate?.await()
        return deleteResult
    }

    val createdCharacters = mutableListOf<NewCharacter>()

    /** The avatar key [createCharacter] answers with, or null to fail with [createFailure]. */
    var createdAvatar: String? = "New.png"
    var createFailure = CreateCharacterFailure.Failed

    /** Whether [createCharacter] got the picture there too. */
    var createSavesPicture = true

    /** When set, [createCharacter] suspends until it completes. */
    var createGate: CompletableDeferred<Unit>? = null

    override suspend fun createCharacter(character: NewCharacter): Result<CreatedCharacter> {
        createdCharacters += character
        createGate?.await()
        return createdAvatar?.let { Result.success(CreatedCharacter(it, createSavesPicture)) } ?: Result.failure(CreateCharacterException(createFailure))
    }

    val loadedCards = mutableListOf<String>()

    /** The card [loadCharacterCard] answers with, or null to fail. */
    var card: CharacterCard? = CharacterCard(name = "Ash", description = "A ranger.", firstMessage = "Hello there.")

    /** When set, [loadCharacterCard] suspends until it completes. */
    var loadGate: CompletableDeferred<Unit>? = null

    override suspend fun loadCharacterCard(characterId: String, limit: Duration): Result<CharacterCard> {
        loadedCards += characterId
        loadGate?.await()
        return card?.let { Result.success(it) } ?: Result.failure(EditCharacterException("failed"))
    }

    val updates = mutableListOf<Pair<String, CharacterChanges>>()
    var updateSucceeds = true

    /** When set, [updateCharacter] suspends until it completes. */
    var updateGate: CompletableDeferred<Unit>? = null

    override suspend fun updateCharacter(characterId: String, changes: CharacterChanges): Result<Unit> {
        updates += characterId to changes
        updateGate?.await()
        return if (updateSucceeds) Result.success(Unit) else Result.failure(EditCharacterException("failed"))
    }

    /** The lists [saveOtherGreetings] was given, with their character. */
    val savedGreetings = mutableListOf<Pair<String, List<String>>>()
    var greetingsSucceed = true

    /** When set, [saveOtherGreetings] suspends until it completes. */
    var greetingsGate: CompletableDeferred<Unit>? = null

    override suspend fun saveOtherGreetings(characterId: String, greetings: List<String>): Result<Unit> {
        savedGreetings += characterId to greetings
        greetingsGate?.await()
        return if (greetingsSucceed) Result.success(Unit) else Result.failure(EditCharacterException("failed"))
    }

    /** Characters [deleteCharacter] was asked to delete, in order. */
    val deletedCharacters = mutableListOf<String>()

    /** What [deleteCharacter] answers: null = success. */
    var deleteFailure: DeleteCharacterException? = null

    /** When set, [deleteCharacter] suspends until it completes. */
    var deleteCharacterGate: CompletableDeferred<Unit>? = null

    override suspend fun deleteCharacter(characterId: String): Result<Unit> {
        deletedCharacters += characterId
        deleteCharacterGate?.await()
        return deleteFailure?.let { Result.failure(it) } ?: Result.success(Unit)
    }

    override fun retry() {
        retryCalls++
    }

    /** When false, [openChat] fails as if the page never got ready. */
    var pageGetsReady = true

    /** When true, [openChat] fails as if SillyTavern never confirmed the switch (a reply generating elsewhere). */
    var openUnconfirmed = false

    /** When true, [openChat] fails because the chat before it can't be saved, unless it may be left all the same. */
    var isOtherUnsaved = false

    override suspend fun openChat(characterId: String, chatFile: String?, leaveUnsaved: Boolean): Result<String?> {
        openedChats += characterId
        requestedChatFiles += chatFile
        openGate?.await()
        if (!pageGetsReady) return Result.failure(PageNotReadyException())
        if (isOtherUnsaved && !leaveUnsaved) return Result.failure(OtherChatUnsavedException())
        if (openUnconfirmed) return Result.failure(ChatNotOpenedException("no chatOpened"))
        return Result.success(chatFile ?: currentChatFile)
    }

    override fun setChatVisible(visible: Boolean) {
        visibleNow = visible
    }
}

fun character(name: String, id: String = "$name.png", hasGreeting: Boolean? = null) = CharacterSummary(
    id = id,
    name = name,
    avatarUrl = "http://192.0.2.1:8000/thumbnail?type=avatar&file=$id",
    portraitUrl = "http://192.0.2.1:8000/characters/$id",
    hasGreeting = hasGreeting
)

fun activity(
    characterId: String,
    lastMessage: String?,
    at: String?,
    chatFile: String? = null,
    messageCount: Int? = null,
    chatId: String? = null
) = ChatActivity(
    characterId = characterId,
    lastMessage = lastMessage,
    lastMessageAt = at?.let(Instant::parse),
    chatFile = chatFile,
    messageCount = messageCount,
    chatId = chatId
)
