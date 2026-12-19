package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreviewAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryScene
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** An in-memory [MemoryBooksRepository]: tests set [preview] and decide each answer's [result]. */
class FakeMemoryBooksRepository : MemoryBooksRepository {
    override val preview = MutableStateFlow<MemoryPreview?>(null)

    val answers = mutableListOf<Pair<Long, MemoryPreviewAnswer>>()
    val claimed = mutableSetOf<Long>()

    /** The next answer's result; null: success. */
    var failure: MemoryBooksFailure? = null

    /** When set, answers wait for it to complete. */
    var gate: CompletableDeferred<Unit>? = null

    override fun claimReview(id: Long): Boolean = claimed.add(id)

    override fun requestReview(id: Long) {
        claimed.remove(id)
    }

    override suspend fun answer(id: Long, answer: MemoryPreviewAnswer): Result<Unit> {
        answers += id to answer
        gate?.await()
        return failure?.let { Result.failure(MemoryBooksException(it)) } ?: Result.success(Unit)
    }
}

fun memoryPreview(
    id: Long = 1,
    title: String = "The keeper",
    content: String = "Mara met the keeper.",
    keywords: List<String> = listOf("lighthouse"),
    titleLocked: Boolean = false,
    chat: MemoryChat = MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara")
) = MemoryPreview(id, title, content, keywords, titleLocked, MemoryScene(firstMessage = 1, lastMessage = 9, messageCount = 9), chat)
