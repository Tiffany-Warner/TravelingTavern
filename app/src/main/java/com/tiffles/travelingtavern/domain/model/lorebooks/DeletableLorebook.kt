package com.tiffles.travelingtavern.domain.model.lorebooks

/** Whether the lorebook of a chat that is about to be deleted can be deleted with it. */
sealed interface DeletableLorebook {
    /** The chat has no lorebook. */
    data object None : DeletableLorebook

    /** It couldn't be read whether the chat has one, or whether anything else uses it. */
    data object Unknown : DeletableLorebook

    /** The lorebook [name] stays: [usedBy] needs it too. */
    data class InUse(val name: String, val usedBy: LorebookUse) : DeletableLorebook

    /** Nothing but the chat uses [name], which holds [memories] of Memory Books and [otherEntries]. */
    data class Unused(val name: String, val memories: Int, val otherEntries: Int) : DeletableLorebook
}

/** What keeps a chat's lorebook. [MemoryBooks]: a memory is being made, which would be saved into it. */
enum class LorebookUse { AllChats, Character, Persona, OtherChat, MemoryBooks }
