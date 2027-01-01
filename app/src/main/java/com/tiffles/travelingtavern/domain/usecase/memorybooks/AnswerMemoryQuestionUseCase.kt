package com.tiffles.travelingtavern.domain.usecase.memorybooks

import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import javax.inject.Inject

/**
 * Hands the user's answer to Memory Books, with what belongs to it: a lorebook is made the chat's first, and a
 * memory that Memory Books let go of is asked for again. That uses the connected model, so only from a user tap.
 */
class AnswerMemoryQuestionUseCase @Inject constructor(
    private val memoryBooks: MemoryBooksRepository,
    private val lorebooks: LorebookRepository,
    private val summaries: SummariesRepository
) {
    suspend operator fun invoke(question: MemoryQuestion, answer: MemoryAnswer): Result<Unit> {
        // In Manual mode the page saves it in Memory Books' own setting.
        if (answer is MemoryAnswer.Lorebook && question is MemoryQuestion.NeedsLorebook && !question.isManual) {
            lorebooks.setChatLorebook(question.chat.characterId, question.chat.chatFile, answer.name).onFailure { return Result.failure(it) }
        }
        return memoryBooks.answerQuestion(question.id, answer).mapCatching {
            // Memories said of this summary that it may not have been saved.
            if (answer == MemoryAnswer.SaveSummary) summaries.dismissRun()
            val messages = question.messagesToMake(answer) ?: return@mapCatching
            memoryBooks.makeMemory(messages.first, messages.last).getOrThrow()
        }
    }

    /** The messages to ask for a memory of after [answer]; null for none. */
    private fun MemoryQuestion.messagesToMake(answer: MemoryAnswer): IntRange? = when (answer) {
        is MemoryAnswer.Lorebook, MemoryAnswer.LookAgain -> (this as? MemoryQuestion.NeedsLorebook)?.messages
        MemoryAnswer.Make -> (this as? MemoryQuestion.ConfirmMemory)?.takeUnless { it.isWaiting }?.messages
        else -> null
    }
}
