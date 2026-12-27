package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.chats.ChatRef

/**
 * What the user typed in a chat and didn't send, per server and chat, for when they come back to it. In memory only:
 * never written to the phone and never logged.
 */
interface UnsentTextRepository {
    /** The text kept for [chat], or an empty one. */
    fun textOf(chat: ChatRef): String

    /** Keeps [text] for [chat]; an empty one leaves nothing. */
    fun keep(chat: ChatRef, text: String)

    /** [characterId] was deleted, with all of their chats. */
    fun forgetCharacter(characterId: String)
}
