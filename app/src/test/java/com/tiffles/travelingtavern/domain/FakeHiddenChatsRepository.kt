package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.repository.HiddenChatsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [HiddenChatsRepository] for tests. */
class FakeHiddenChatsRepository : HiddenChatsRepository {
    override val hiddenChats = MutableStateFlow<Set<ChatRef>>(emptySet())

    override suspend fun hide(chat: ChatRef) = hiddenChats.update { it + chat }

    override suspend fun unhide(chat: ChatRef) = hiddenChats.update { it - chat }

    override suspend fun unhideCharacter(characterId: String) =
        hiddenChats.update { chats -> chats.filterNot { it.characterId == characterId }.toSet() }

    override suspend fun showAll() {
        hiddenChats.value = emptySet()
    }
}
