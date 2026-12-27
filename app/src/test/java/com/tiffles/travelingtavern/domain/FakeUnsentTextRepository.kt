package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.repository.UnsentTextRepository

/** An in-memory [UnsentTextRepository] for one server. */
class FakeUnsentTextRepository : UnsentTextRepository {
    val texts = mutableMapOf<ChatRef, String>()

    override fun textOf(chat: ChatRef) = texts[chat].orEmpty()

    override fun keep(chat: ChatRef, text: String) {
        if (text.isEmpty()) texts.remove(chat) else texts[chat] = text
    }

    override fun forgetCharacter(characterId: String) {
        texts.keys.removeIf { it.characterId == characterId }
    }
}
