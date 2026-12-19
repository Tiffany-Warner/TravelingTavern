package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreviewAnswer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Why answering a memory preview failed. */
enum class MemoryBooksFailure {
    /** The preview isn't open in the page any more (answered there, closed by Memory Books, or reloaded). */
    Gone,

    /** Not sent (the session lease refused it), SillyTavern reported an error, or no answer in time. */
    Failed
}

/** Carries a [MemoryBooksFailure] inside a [Result]. */
class MemoryBooksException(val failure: MemoryBooksFailure) : Exception(failure.name)

/**
 * The Memory Books extension, as its page shows it. The app never makes or saves a memory itself:
 * every answer presses Memory Books' own button through the JS bridge.
 */
interface MemoryBooksRepository {

    /**
     * The memory preview open in the page, or null: none, closed, the page reloaded, or parked by
     * the session lease. A new preview replaces the old one.
     */
    val preview: StateFlow<MemoryPreview?>

    /** Emits when Memory Books ended a Try again without a new preview (an error, or its retry limit). */
    val retryEnded: Flow<Unit>

    /**
     * True the first time it is called for preview [id], false after: Review memory opens once per
     * preview, not again each time Chat shows while it waits.
     */
    fun claimReview(id: Long): Boolean

    /** Hands [answer] to Memory Books for preview [id]. Success means its button was pressed. */
    suspend fun answer(id: Long, answer: MemoryPreviewAnswer): Result<Unit>
}
