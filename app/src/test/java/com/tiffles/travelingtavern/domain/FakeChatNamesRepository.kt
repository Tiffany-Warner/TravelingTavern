package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.RecentChat
import com.tiffles.travelingtavern.domain.repository.ChatNamesRepository
import com.tiffles.travelingtavern.domain.repository.chatNameKeys
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [ChatNamesRepository] for tests. */
class FakeChatNamesRepository : ChatNamesRepository {
    override val names = MutableStateFlow<Map<String, String>>(emptyMap())

    override suspend fun rename(chat: RecentChat, name: String) = names.update { all ->
        val keys = chatNameKeys(chat)
        val others = all - keys.toSet()
        if (name.isBlank()) others else others + (keys.first() to name)
    }
}
