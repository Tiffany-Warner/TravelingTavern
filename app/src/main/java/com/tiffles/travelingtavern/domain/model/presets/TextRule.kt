package com.tiffles.travelingtavern.domain.model.presets

/** What a text rule does with what it finds. */
enum class RuleChange {
    Removes,

    /** Puts HTML in its place. */
    OwnLayout,

    /** Keeps some of it. */
    Changes,
    Replaces
}

/** Where a text rule looks. */
enum class RulePlace { YourMessages, Replies, SlashCommands, LorebookEntries, Thinking }

/** What a text rule changes. */
enum class RuleEffect {
    Shown,
    Sent,
    ShownAndSent,

    /** The message itself. Turning the rule off doesn't bring the old text back. */
    Saved
}

/**
 * One text rule of a preset (SillyTavern: a regex script), worked out from its own fields. What is missing or damaged
 * in it is null or empty. All of its texts are a stranger's: only ever shown as plain text, and never logged.
 *
 * [hosts]: the web addresses in what it puts there, each once. [newestMessage] and [oldestMessage]: the messages it
 * touches, counted from the last one, which is 0.
 */
data class TextRule(
    val name: String?,
    val change: RuleChange?,
    val places: List<RulePlace>,
    val effect: RuleEffect,
    val hosts: List<String> = emptyList(),
    val finds: String? = null,
    val replacesWith: String? = null,
    val leavesOut: List<String> = emptyList(),
    val newestMessage: Int? = null,
    val oldestMessage: Int? = null
) {
    override fun toString() = "TextRule($change, $effect)"
}

/** A preset's text rules: [rules] are those that can run, [offInFile] how many more the preset itself has switched off. */
data class PresetRules(val rules: List<TextRule> = emptyList(), val offInFile: Int = 0) {
    /** How many rewrite saved messages. */
    val savingCount: Int get() = rules.count { it.effect == RuleEffect.Saved }
}

/** How many text rules a preset in the list has, and whether they may run. */
data class RulesState(val count: Int, val on: Boolean)
