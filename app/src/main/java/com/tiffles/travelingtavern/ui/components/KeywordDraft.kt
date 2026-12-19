package com.tiffles.travelingtavern.ui.components

import com.tiffles.travelingtavern.domain.model.LorebookKeywords

/**
 * What a [KeywordChipsField] holds while it is edited, kept by the screen's ViewModel. [keywords] are
 * the finished keywords (the chips), exactly as loaded or added; [line] is the text still being typed
 * after them. [added]: keywords added since the screen opened, which stay visible while the field is
 * collapsed. [editedAt]: where the chip tapped for editing was, so the edited keyword goes back to its
 * place. Every change returns a new draft.
 */
data class KeywordDraft(
    val keywords: List<String> = emptyList(),
    val line: String = "",
    val added: Set<String> = emptySet(),
    val editedAt: Int? = null
) {
    /** The keywords as a save would take them: text left in the line added as keywords. */
    val committed: List<String> get() = withKeywords(LorebookKeywords.split(line), line = "").keywords

    /**
     * Adds the new ones of [added] as chips and sets the line to [line]. The first new one goes where
     * the chip being edited was ([editedAt]), the rest at the end; all of them are remembered as added.
     */
    fun withKeywords(added: List<String>, line: String): KeywordDraft {
        val new = LorebookKeywords.merge(keywords, added).drop(keywords.size)
        if (new.isEmpty()) return copy(line = line)
        val at = editedAt?.coerceAtMost(keywords.size)
        val merged = if (at == null) keywords + new
        else keywords.take(at) + new.first() + keywords.drop(at) + new.drop(1)
        return copy(keywords = merged, line = line, added = this.added + new, editedAt = null)
    }

    /**
     * The line's text after an edit. Keywords a comma has finished become chips, or every keyword in
     * it when [pasted]; the line keeps the rest without leading spaces, so a space typed after a comma
     * leaves it empty. The field takes the new [line] back.
     */
    fun type(text: String, pasted: Boolean): KeywordDraft {
        val (finished, rest) = if (pasted) LorebookKeywords.Tokens(LorebookKeywords.split(text), "")
        else LorebookKeywords.takeFinished(text)
        return withKeywords(finished, line = rest.trimStart())
    }

    /** Enter or Done in the line: everything in it becomes chips and the line empties. */
    fun commitLine(): KeywordDraft = withKeywords(LorebookKeywords.split(line), line = "").copy(editedAt = null)

    fun remove(keyword: String): KeywordDraft {
        val index = keywords.indexOf(keyword)
        if (index < 0) return this
        return copy(keywords = keywords - keyword, editedAt = editedAt?.let { if (index < it) it - 1 else it })
    }

    /**
     * A tapped chip goes back into the line to be edited; the first keyword finished in the line then
     * takes its place. Text already in the line becomes chips first, so nothing typed is lost.
     */
    fun edit(keyword: String): KeywordDraft {
        val committed = withKeywords(LorebookKeywords.split(line), line = keyword)
        val index = committed.keywords.indexOf(keyword)
        if (index < 0) return committed
        return committed.copy(keywords = committed.keywords - keyword, editedAt = index)
    }
}
