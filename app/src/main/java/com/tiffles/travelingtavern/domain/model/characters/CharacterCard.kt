package com.tiffles.travelingtavern.domain.model.characters

/**
 * A character's text fields, as SillyTavern's file holds them or as typed on the form.
 *
 * The reminder (SillyTavern's Character's Note) is repeated in the chat above the last
 * [reminderDepth] messages, as if it came from [reminderFrom]. [reminderDepth] is the text of its
 * box: whole digits, or empty for [DEFAULT_REMINDER_DEPTH]. [startInstructions] and
 * [endInstructions] replace the preset's Main Prompt and Post-History Instructions. [tags] are
 * separated by commas.
 *
 * [exampleChats] are shown one by one (see [ExampleChats]). [otherGreetings] are more ways a new chat can
 * start, after [firstMessage]; null when the card holds something there the app can't read, which it then
 * neither shows nor writes. Items the user left empty count for nothing in both.
 *
 * [lorebookEntries]: how many entries the lorebook inside the card has. Only read, never saved.
 */
data class CharacterCard(
    val name: String = "",
    val description: String = "",
    val firstMessage: String = "",
    val scenario: String = "",
    val personality: String = "",
    val reminder: String = "",
    val reminderDepth: String = DEFAULT_REMINDER_DEPTH.toString(),
    val reminderFrom: ReminderFrom = ReminderFrom.Note,
    val startInstructions: String = "",
    val endInstructions: String = "",
    val notes: String = "",
    val tags: String = "",
    val madeBy: String = "",
    val version: String = "",
    val exampleChats: List<String> = emptyList(),
    val otherGreetings: List<String>? = emptyList(),
    val lorebookEntries: Int = 0
) {
    /** [otherGreetings] as they are saved: without the empty ones. */
    val writtenGreetings: List<String>? get() = otherGreetings?.filter { it.isNotBlank() }

    /** Every field's value, for a new character. */
    fun allValues(): Map<CharacterField, String> = CharacterField.entries.associateWith { it.valueIn(this) }

    /**
     * The value of each field that differs from [original]'s, and of those in [unsure], whose value on
     * the card isn't known. The one rule for what counts as changed.
     */
    fun changesFrom(original: CharacterCard, unsure: Set<CharacterField> = emptySet()): Map<CharacterField, String> =
        allValues().filter { (field, value) -> field in unsure || value != field.valueIn(original) }

    /**
     * The other greetings to save when they differ from [original]'s, or when what the card holds isn't
     * known ([unsure]); null when there is nothing to save. Always the whole list, in order.
     */
    fun greetingsChangedFrom(original: CharacterCard, unsure: Boolean = false): List<String>? =
        writtenGreetings?.takeIf { unsure || it != original.writtenGreetings }

    companion object {
        /** SillyTavern's own default and limit. */
        const val DEFAULT_REMINDER_DEPTH = 4
        const val MAX_REMINDER_DEPTH = 9999
    }
}

/** Who a character's reminder comes from; [role] is SillyTavern's word for it. */
enum class ReminderFrom(val role: String) {
    Note("system"),
    You("user"),
    Character("assistant");

    companion object {
        /** SillyTavern treats a missing or unknown role as `system`. */
        fun of(role: String?): ReminderFrom = entries.firstOrNull { it.role == role } ?: Note
    }
}

/**
 * One field of a [CharacterCard] that SillyTavern takes as text (all but the other greetings).
 * [valueIn] is what SillyTavern would be sent for it: as typed, except the name without its outer
 * spaces and an empty reminder depth as the default.
 */
enum class CharacterField(val valueIn: (CharacterCard) -> String) {
    Name({ it.name.trim() }),
    Description({ it.description }),
    FirstMessage({ it.firstMessage }),
    Scenario({ it.scenario }),
    Personality({ it.personality }),
    Reminder({ it.reminder }),
    ReminderDepth({ (it.reminderDepth.toIntOrNull() ?: CharacterCard.DEFAULT_REMINDER_DEPTH).toString() }),
    ReminderRole({ it.reminderFrom.role }),
    StartInstructions({ it.startInstructions }),
    EndInstructions({ it.endInstructions }),
    Notes({ it.notes }),
    Tags({ it.tags }),
    MadeBy({ it.madeBy }),
    Version({ it.version }),
    Examples({ ExampleChats.join(it.exampleChats) })
}
