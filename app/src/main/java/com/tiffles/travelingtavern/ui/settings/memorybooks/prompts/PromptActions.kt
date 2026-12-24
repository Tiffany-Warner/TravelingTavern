package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts

import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt

/** What a prompt's ⋮ offers. */
enum class PromptAction { Duplicate, UseInProfile, Delete, Reset }

/** A change that asks first: deleting a custom prompt, or resetting an edited built-in. */
sealed interface PromptConfirm {
    val prompt: MemoryPrompt

    data class Delete(override val prompt: MemoryPrompt) : PromptConfirm
    data class Reset(override val prompt: MemoryPrompt) : PromptConfirm
}

/**
 * Duplicate and Delete (Reset to original for a built-in) need the prompt's entry in the file and a
 * version the app may write; Use in a profile only changes a profile, so a built-in Memory Books keeps
 * in its own code may be picked too.
 */
internal fun promptActions(prompt: MemoryPrompt, writable: Boolean): List<PromptAction> = buildList {
    if (writable && prompt.inFile) add(PromptAction.Duplicate)
    add(PromptAction.UseInProfile)
    if (writable && prompt.inFile) add(if (prompt.builtin) PromptAction.Reset else PromptAction.Delete)
}

/** The ask for [action] on [prompt], or null for an action that doesn't ask. */
internal fun confirmFor(action: PromptAction, prompt: MemoryPrompt): PromptConfirm? = when (action) {
    PromptAction.Delete -> PromptConfirm.Delete(prompt)
    PromptAction.Reset -> PromptConfirm.Reset(prompt)
    PromptAction.Duplicate, PromptAction.UseInProfile -> null
}

/**
 * The profiles whose prompt the app may set: not read-only, without old prompt text of their own
 * (it wins over the picked prompt), with a key to find them by.
 */
internal fun List<MemoryBooksProfile>.thatCanUsePrompts(): List<MemoryBooksProfile> =
    filter { it.lock == null && !it.oldCustomPrompt && it.key.isNotEmpty() }
