package com.tiffles.travelingtavern.domain.model.memorybooks

/**
 * One of Memory Books' summary prompts: its [key] (what a profile stores) and its [name].
 *
 * [text]: null for a built-in that has no entry in Memory Books' prompt file. Memory Books then uses
 * the text in its own code, which the app can't read, so such a prompt can't be edited or copied
 * from the app. [builtin]: one of Memory Books' own prompts; removing an edited built-in's entry
 * brings back its original text. [usedBy]: the names of the profiles that use it.
 */
data class MemoryPrompt(
    val key: String,
    val name: String,
    val text: String? = null,
    val builtin: Boolean = false,
    val usedBy: List<String> = emptyList()
) {
    /** In Memory Books' prompt file, with text the app can show and change. */
    val inFile: Boolean get() = text != null
}
