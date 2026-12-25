package com.tiffles.travelingtavern.domain.model.chats

/** Whether Mind read [isOn] in [chat]: every other reply then also shows what the character is secretly thinking. */
data class ChatMindRead(val chat: ChatRef, val isOn: Boolean)

/** How turning Mind read on or off went. */
enum class MindReadChange {
    Saved,

    /** A reply is being written or saved, so nothing was changed. */
    Busy,

    /** Not saved, or no answer in time. */
    Failed
}
