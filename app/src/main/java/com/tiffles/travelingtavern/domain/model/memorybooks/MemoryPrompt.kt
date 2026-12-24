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

/** Memory Books' summary prompts, read fresh. [writable]: the app may change them (a Memory Books version it was checked with). */
data class MemoryPromptList(val prompts: List<MemoryPrompt>, val writable: Boolean)

/** Memory Books reset its prompt file and lost prompts; the phone has a copy taken at [takenAt]. */
data class PromptResetNotice(val takenAt: java.time.Instant)

/** A prompt made by a copy: its [key], with every prompt read again in [list]. */
data class CopiedPrompt(val key: String, val list: MemoryPromptList)

/** What Memory Books needs from a summary prompt's text. */
object MemoryPromptRules {
    /** The JSON fields Memory Books reads from a memory's reply. */
    val REPLY_FIELDS = listOf("title", "content", "keywords")

    /** False when [text] doesn't mention every field of the reply format (any case), so memories may fail. */
    fun mentionsReplyFormat(text: String): Boolean = REPLY_FIELDS.all { text.contains(it, ignoreCase = true) }

    /** The first line with more than spaces, trimmed; empty for none. */
    fun firstLine(text: String): String = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
}
