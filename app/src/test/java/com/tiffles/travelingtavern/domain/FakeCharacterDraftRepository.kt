package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPrompt
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult
import com.tiffles.travelingtavern.domain.repository.CharacterDraftRepository
import kotlinx.coroutines.CompletableDeferred

/** [CharacterDraftRepository] for tests: each request waits for its own [answers] entry. */
class FakeCharacterDraftRepository : CharacterDraftRepository {
    val prompts = mutableListOf<DraftPrompt>()
    val answers = mutableListOf<CompletableDeferred<DraftResult>>()

    /** Requests whose caller stopped waiting before the answer. */
    var stopped = 0

    override suspend fun draft(prompt: DraftPrompt): DraftResult {
        prompts += prompt
        val answer = CompletableDeferred<DraftResult>().also { answers += it }
        var answered = false
        try {
            return answer.await().also { answered = true }
        } finally {
            if (!answered) stopped++
        }
    }
}
