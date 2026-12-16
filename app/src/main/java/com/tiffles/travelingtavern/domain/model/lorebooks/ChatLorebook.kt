package com.tiffles.travelingtavern.domain.model.lorebooks

/**
 * One chat's lorebook as SillyTavern uses it: [name] is null when the chat has none.
 * [memoryBooksSavesHere]: the Memory Books extension is installed, on and in Automatic mode,
 * so it saves new memories into this chat's lorebook.
 */
data class ChatLorebook(val name: String?, val memoryBooksSavesHere: Boolean)
