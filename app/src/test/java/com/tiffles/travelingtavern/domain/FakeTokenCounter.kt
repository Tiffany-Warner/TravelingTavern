package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.repository.TokenCounter

/** Answers every count with [tokenCount], or with [answer] when a test sets it. */
class FakeTokenCounter : TokenCounter {
    val countedTexts = mutableListOf<String>()
    var tokenCount: Int? = 5
    var answer: suspend (String) -> Int? = { tokenCount }

    override suspend fun count(text: String): Int? {
        countedTexts += text
        return answer(text)
    }
}
