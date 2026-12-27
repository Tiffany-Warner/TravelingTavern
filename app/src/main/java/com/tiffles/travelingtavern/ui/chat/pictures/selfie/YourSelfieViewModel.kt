package com.tiffles.travelingtavern.ui.chat.pictures.selfie

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.MomentToCheck
import com.tiffles.travelingtavern.domain.model.pictures.PictureKind
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.SelfieDetails
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatPictureRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The sheet Your selfie for a picture in [chat], made with profile [profileId]. [checkId]: an AI wrote the texts, and the page
 * waits for the user. [isByProfile]: that was a connection profile, not the chat's AI. Without [isSelfie] it is another
 * picture the user asked for, and [scene] is all of it.
 * [position]: null when the app has none to change. [problem]: why it wasn't begun.
 */
data class YourSelfieUiState(
    val chat: ChatRef,
    val profileId: String,
    val characterName: String,
    val isSelfie: Boolean = true,
    val checkId: String? = null,
    val isByProfile: Boolean = false,
    val outfit: String = "",
    val scene: String = "",
    val looks: String = "",
    val position: String? = null,
    val isStarting: Boolean = false,
    val problem: PictureStart? = null
) {
    val isWrittenByAi: Boolean get() = checkId != null

    val canMake: Boolean get() = !isStarting && (outfit.isNotBlank() || scene.isNotBlank())

    /** Never shows the texts. */
    override fun toString() = "YourSelfieUiState(isSelfie=$isSelfie, isWrittenByAi=$isWrittenByAi)"
}

/** What a selfie shows, written by the user or checked by them. Only Make picture makes one: every way of closing the sheet drops it. */
@HiltViewModel
class YourSelfieViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val characters: CharacterRepository,
    private val profiles: PictureRepository,
    private val pictures: ChatPictureRepository,
    private val chats: ChatSessionRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    private val state = MutableStateFlow<YourSelfieUiState?>(null)

    /** Null while the sheet is closed. */
    val uiState: StateFlow<YourSelfieUiState?> = state.asStateFlow()

    init {
        viewModelScope.launch {
            pictures.toCheck.collect { check -> if (check != null && check.chat.characterId == characterId) open(check) }
        }
        viewModelScope.launch {
            chats.chatChanges.collect { open ->
                val mine = state.value?.chat ?: return@collect
                if (open.chatFile != null && (open.characterId != mine.characterId || open.chatFile != mine.chatFile)) state.value = null
            }
        }
    }

    /** The user writes a selfie in [chatFile] themselves; the outfit starts with what they wrote last. */
    fun setUp(chatFile: String, profileId: String) {
        val outfit = profiles.settings.value?.lastOutfits?.get(characterId).orEmpty()
        viewModelScope.launch {
            val name = characterName()
            state.value =
                YourSelfieUiState(ChatRef(characterId, chatFile), profileId, name, outfit = outfit, looks = looks(), position = positionFor(name))
        }
    }

    private suspend fun open(check: MomentToCheck) {
        if (state.value?.checkId == check.id) return
        val name = characterName()
        state.value = YourSelfieUiState(
            chat = check.chat,
            profileId = check.profileId,
            characterName = name,
            isSelfie = check.isSelfie,
            checkId = check.id,
            isByProfile = profiles.settings.value?.profile(check.profileId)?.describer != null,
            outfit = check.outfit,
            scene = check.scene,
            looks = if (check.isSelfie) looks() else "",
            position = positionFor(name).takeIf { check.isSelfie }
        )
    }

    private suspend fun characterName(): String =
        characters.characters.first { it != null }?.find { it.id == characterId }?.name.orEmpty()

    private fun looks(): String = profiles.settings.value?.looks?.get(characterId).orEmpty()

    /** How a selfie is taken, by the user's own prompt. */
    private fun positionFor(name: String): String? = profiles.settings.value?.selfiePosition?.replace("{{char}}", name)

    fun setOutfit(text: String) = change { it.copy(outfit = text) }

    fun setScene(text: String) = change { it.copy(scene = text) }

    fun setLooks(text: String) = change { it.copy(looks = text) }

    fun setPosition(text: String) = change { it.copy(position = text) }

    private fun change(change: (YourSelfieUiState) -> YourSelfieUiState) = state.update { if (it == null || it.isStarting) it else change(it) }

    /** Makes the picture. The sheet closes once it is begun; otherwise it says why not. */
    fun make() {
        val now = state.value?.takeIf { it.canMake } ?: return
        val starting = now.copy(isStarting = true, problem = null)
        state.value = starting
        viewModelScope.launch {
            val result = pictures.make(now.chat, now.toWish())
            // Closed meanwhile, or another chat is open: the page needn't wait for a text that wasn't used.
            if (state.value != starting) {
                if (now.checkId != null && result != PictureStart.Begun) pictures.dropCheck(now.checkId)
                return@launch
            }
            state.value = if (result == PictureStart.Begun) null else now.copy(problem = result)
            if (result == PictureStart.Stale) chats.reloadChat()
        }
    }

    private fun YourSelfieUiState.toWish(): PictureWish = if (isSelfie) {
        // Left as it was, the page fills it in itself: a model that only reads words gets a shorter text.
        val changedPosition = position?.trim().takeIf { it != positionFor(characterName)?.trim() }
        val selfie = SelfieDetails(outfit.trim(), scene.trim(), looks.trim(), changedPosition, isOwn = !isWrittenByAi)
        PictureWish(PictureKind.Selfie, profileId, selfie = selfie)
    } else {
        PictureWish(PictureKind.Other, profileId, description = scene.trim(), isCharacterInIt = false, isAskedFor = true)
    }

    /** Back, a swipe or a tap outside: no picture is made. One that is just being begun goes on. */
    fun close() {
        val now = state.value ?: return
        state.value = null
        if (now.checkId != null && !now.isStarting) viewModelScope.launch { pictures.dropCheck(now.checkId) }
    }
}
