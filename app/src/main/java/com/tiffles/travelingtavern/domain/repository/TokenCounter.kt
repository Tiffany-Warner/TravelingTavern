package com.tiffles.travelingtavern.domain.repository

/** Counts tokens the way SillyTavern does, for the editors that show how long a text is. */
interface TokenCounter {

    /** Tokens in [text] with SillyTavern's current tokenizer, or null if it had no number. */
    suspend fun count(text: String): Int?
}
