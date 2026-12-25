package com.tiffles.travelingtavern.domain.model.chats

/** What the Scene sheet asks the model for: each has a prompt the user can change, the same for all chats. */
enum class ScenePromptKind { MindRead, StirThingsUp, TheirSide }

/** Mind read shows a thought in every [everyNth] reply. */
enum class HowOften(val everyNth: Int) { EveryReply(1), EveryOther(2), EveryThird(3) }

/**
 * One prompt: its [text] now, the app's [original], and whether the user has something saved for it
 * ([isEdited]). [howOften]: Mind read only, null for the others. [toString] never shows a text.
 */
data class ScenePrompt(
    val kind: ScenePromptKind,
    val text: String,
    val original: String,
    val isEdited: Boolean = false,
    val howOften: HowOften? = null
) {
    override fun toString() = "ScenePrompt($kind, isEdited=$isEdited, howOften=$howOften)"
}

/** Every prompt. [isNewer]: a newer version of the app saved them, so these are the originals and can't be changed here. */
data class ScenePrompts(val prompts: List<ScenePrompt>, val isNewer: Boolean = false) {
    operator fun get(kind: ScenePromptKind): ScenePrompt = prompts.first { it.kind == kind }
}

/** How saving or resetting a prompt went. */
enum class ScenePromptChange {
    Saved,

    /** Prompts a newer version of the app saved are never written over. */
    Newer,

    /** Not saved, or no answer in time. */
    Failed
}
