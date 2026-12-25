package com.tiffles.travelingtavern.domain.model.presets

/**
 * SillyTavern's Chat Completion presets: their [names] in its own order and the one in use, [selected]
 * (null when SillyTavern's settings name one that no longer exists). [apiName] is the connected API as
 * SillyTavern calls it; the presets only count while [isChatCompletion]. [rules]: by name, the presets whose text rules
 * count.
 */
data class Presets(
    val names: List<String>,
    val selected: String?,
    val isChatCompletion: Boolean = true,
    val apiName: String = "",
    val rules: Map<String, RulesState> = emptyMap()
) {
    /** The user's own names stay out of every log. */
    override fun toString() = "Presets(${names.size}, isChatCompletion=$isChatCompletion)"
}

/** A preset's text rules as SillyTavern has them now, or why they aren't here. */
sealed interface SavedRules {
    data class Read(val rules: PresetRules) : SavedRules
    data object Failed : SavedRules
}

/** What to do with settings that were changed and never saved to a preset. */
enum class UnsavedChanges { SaveCopy, Drop }

/** How a switch to another preset ended. */
enum class PresetSwitch {
    Done,

    /** Nothing was switched: it would replace settings that aren't saved in a preset. */
    HasUnsavedChanges,

    /** Nothing was switched: the copy of those settings couldn't be saved. */
    CopyFailed,
    Failed,

    /** The session lease refused it, and says why itself. */
    Refused
}

/** How a rename ended. */
sealed interface PresetRename {
    data object Done : PresetRename

    /** Nothing changed: SillyTavern can't use the name. */
    data class NameRefused(val error: PresetNameError) : PresetRename

    /** Nothing changed. */
    data object Failed : PresetRename

    /** The new one is there, and the old one too. */
    data object BothThere : PresetRename

    /** SillyTavern didn't answer, and its list couldn't be read either. */
    data object Unknown : PresetRename

    /** The session lease refused it, and says why itself. */
    data object Refused : PresetRename
}
