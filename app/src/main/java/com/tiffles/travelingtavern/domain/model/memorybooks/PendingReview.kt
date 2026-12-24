package com.tiffles.travelingtavern.domain.model.memorybooks

/**
 * Something Memory Books made and shows for review before it saves it: one memory ([MemoryPreview])
 * or a round of summaries ([SummaryPreview]). [id] is the app's own, unique for the whole app session
 * (a new page load starts the page's count again). [chat]: the chat it is for, where it is reviewed.
 */
sealed interface PendingReview {
    val id: Long
    val chat: MemoryChat
}
