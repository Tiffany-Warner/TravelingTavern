package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportResult

/** Imports character cards with SillyTavern's own import, which always adds and never replaces a character. */
interface CharacterImportRepository {

    /**
     * Hands the file behind [uri] (a content URI) to SillyTavern as it is and waits for its answer, a few
     * minutes at most. It is sent once: without an answer, the characters before and after are compared
     * instead. Cancelling stops the request; a character that had already landed then shows in the library.
     * A card whose expression pictures would replace some of another character is sent only with [replaceExpressions].
     */
    suspend fun importCard(uri: String, replaceExpressions: Boolean = false): CardImportResult
}
