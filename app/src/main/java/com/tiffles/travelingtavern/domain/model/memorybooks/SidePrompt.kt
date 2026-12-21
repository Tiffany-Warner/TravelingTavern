package com.tiffles.travelingtavern.domain.model.memorybooks

/**
 * When Memory Books runs a side prompt: [afterMemory] (after each memory), every [everyMessages]
 * messages (null for none), and when run by hand ([byHand]). The automatic ones count only when
 * Memory Books would really run them: a custom macro in the prompt stops them.
 */
data class SidePromptRuns(val afterMemory: Boolean = false, val everyMessages: Int? = null, val byHand: Boolean = false) {
    /** Memory Books runs it by itself while it is on. */
    val automatic: Boolean get() = afterMemory || everyMessages != null
}

/**
 * One of Memory Books' side prompts: its [key], [name], on or off ([enabled]), its [prompt] and
 * [responseFormat], and when it [runs]. [assistance]: Memory Assistance, which Memory Books keeps off
 * and sets up itself, so the app never changes it. [builtin]: one of Memory Books' own.
 */
data class SidePrompt(
    val key: String,
    val name: String,
    val enabled: Boolean,
    val prompt: String,
    val responseFormat: String,
    val runs: SidePromptRuns = SidePromptRuns(),
    val assistance: Boolean = false,
    val builtin: Boolean = false
) {
    /** The on/off switch matters only for a prompt that runs by itself. */
    val canSwitch: Boolean get() = !assistance && runs.automatic
}

/**
 * Memory Books' side prompts, read fresh. [writable]: the app may change them (a Memory Books version
 * it was checked with). [hasSets]: the file has a side prompt set, which can limit the automatic runs.
 */
data class SidePromptList(val prompts: List<SidePrompt>, val writable: Boolean, val hasSets: Boolean = false)
