package com.tiffles.travelingtavern.ui.components

/**
 * A lorebook entry's editable fields, as typed (the lorebook entry editor and the memory editor).
 * [keywords] are the finished keywords (the chips), exactly as loaded or added; [keywordLine] is
 * the text still being typed after them, saved as keywords too.
 */
data class EntryForm(
    val title: String = "",
    val keywords: List<String> = emptyList(),
    val keywordLine: String = "",
    val content: String = "",
    val enabled: Boolean = true
)
