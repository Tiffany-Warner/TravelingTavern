package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPrompt
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult

/** Has the AI SillyTavern is connected to write parts of a character. */
interface CharacterDraftRepository {
    /**
     * Sends [prompt] once, only ever for a user's tap, and waits for its answer. Doesn't give up by
     * itself: cancelling the call stops the request, without waiting for SillyTavern.
     */
    suspend fun draft(prompt: DraftPrompt): DraftResult
}
