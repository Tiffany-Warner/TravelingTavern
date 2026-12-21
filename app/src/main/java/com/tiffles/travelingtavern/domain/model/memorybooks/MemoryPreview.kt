package com.tiffles.travelingtavern.domain.model.memorybooks

/**
 * A memory Memory Books made and shows for review before it saves it. [id] is the app's own, unique
 * for the whole app session (a new page load starts the page's count again). [titleLocked]: a side
 * prompt (tracker) preview; its title is the tracker's name and Memory Books keeps only the content.
 * [trackerName]: on a tracker preview, its name without Memory Books' side prompt suffix.
 * [chat]: the chat it is for; Memory Books marks only that chat's messages as processed.
 */
data class MemoryPreview(
    val id: Long,
    val title: String,
    val content: String,
    val keywords: List<String>,
    val titleLocked: Boolean,
    val scene: MemoryScene,
    val chat: MemoryChat,
    val trackerName: String? = null
)

/** The chat a memory is for: SillyTavern's keys for it and the character's [characterName] ("" when unknown). */
data class MemoryChat(val characterId: String, val chatFile: String, val characterName: String)

/**
 * The preview's scene: messages [firstMessage]–[lastMessage] ([messageCount] of them) and the Memory
 * Books profile that made it. Each part is null when the page couldn't read it.
 */
data class MemoryScene(
    val firstMessage: Int? = null,
    val lastMessage: Int? = null,
    val messageCount: Int? = null,
    val profile: String? = null
)

/** What Review memory hands back to Memory Books. */
sealed interface MemoryPreviewAnswer {
    /** Memory Books' Edit & Save, with the edited fields (the title is ignored when it is locked). */
    data class Save(val title: String, val content: String, val keywords: List<String>) : MemoryPreviewAnswer {
        /** Never prints what the user typed: lengths only. */
        override fun toString() = "Save(title=${title.length}, content=${content.length}, keywords=${keywords.size})"
    }

    /** Cancel: nothing is saved and the messages stay unprocessed. */
    data object Discard : MemoryPreviewAnswer
}
