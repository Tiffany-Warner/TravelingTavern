package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.memorybooks.CreatedProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.model.memorybooks.CopiedPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPromptList
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileRef
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptList
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import kotlinx.coroutines.flow.StateFlow

/**
 * Memory Books' settings and profiles, read and changed in the page through Memory Books' own
 * settings and SillyTavern's settings save (the desktop gets every change too). Each change answers
 * with everything read again. A failure carries a [MemoryBooksException]: [MemoryBooksFailure.Gone]
 * when the profile moved or went since it was read, else [MemoryBooksFailure.Failed].
 *
 * Separate from [MemoryBooksRepository], which covers a chat's book, memories and jobs: these are
 * Memory Books' extension-wide settings, used only by the Settings screens.
 */
interface MemoryBooksSettingsRepository {

    /** The last setup read or saved (null before the first read), so every screen shows the same. */
    val latest: StateFlow<MemoryBooksSetup?>

    /** The prompts last read or written (null before the first read). */
    val latestPrompts: StateFlow<MemoryPromptList?>

    /**
     * The page reload after a prompt write: Memory Books reads the new text only after it. It waits
     * until nothing would be lost (a reply, a memory, a review, a chat save, a message edit).
     */
    val promptReload: StateFlow<PromptReload>

    /** Set while the prompt file last read looks like Memory Books reset it and lost prompts. */
    val promptReset: StateFlow<PromptResetNotice?>

    /** The side prompts last read or written (null before the first read). */
    val latestSidePrompts: StateFlow<SidePromptList?>

    /** Set while the side prompt file last read looks like Memory Books reset it and lost prompts or sets. */
    val sidePromptReset: StateFlow<PromptResetNotice?>

    suspend fun setup(): Result<MemoryBooksSetup>

    /** Saves one phone setting. */
    suspend fun set(change: MemoryBooksSettingChange): Result<MemoryBooksSetup>

    /** Saves how many available entries Memory Books wants before it makes, or suggests, a summary of [kind] (at least 1). */
    suspend fun setSummaryMinimum(kind: SummaryKind, minimum: Int): Result<MemoryBooksSetup>

    /** Saves [fields] into [profile], keeping every field the app doesn't show; [makeDefault] also makes it the default. */
    suspend fun saveProfile(profile: ProfileRef, fields: ProfileFields, makeDefault: Boolean): Result<MemoryBooksSetup>

    /** A new profile copied from [source] (every field, a new key), then [fields]; [makeDefault] also makes it the default. */
    suspend fun createProfile(source: ProfileRef, fields: ProfileFields, makeDefault: Boolean): Result<CreatedProfile>

    suspend fun makeDefault(profile: ProfileRef): Result<MemoryBooksSetup>

    /** Deletes [profile] by Memory Books' rules (never the built-in or the last profile). */
    suspend fun deleteProfile(profile: ProfileRef): Result<MemoryBooksSetup>

    /**
     * Memory Books' summary prompts, read fresh from its prompt file. [MemoryBooksFailure.Unreadable]
     * when the file can't be read or isn't Memory Books' shape.
     */
    suspend fun prompts(): Result<MemoryPromptList>

    /**
     * Saves prompt [key]'s [name] and [text] (neither empty), on the prompt file read fresh just
     * before; every other prompt and field stays as read. [MemoryBooksFailure.Gone] when the prompt
     * has no entry any more; [MemoryBooksFailure.Unreadable] when the file can't be read (nothing written).
     * With [loaded] (the prompt as the editor opened it), [MemoryBooksFailure.Changed] when the file's
     * entry no longer has its text or name (nothing written); null saves over whatever is there.
     */
    suspend fun savePrompt(key: String, name: String, text: String, loaded: MemoryPrompt? = null): Result<MemoryPromptList>

    /**
     * A new prompt with prompt [key]'s text (or [text], when not blank), named [name] (Memory
     * Books' "(Copy)" name when empty).
     */
    suspend fun copyPrompt(key: String, name: String = "", text: String? = null): Result<CopiedPrompt>

    /** Removes prompt [key]'s entry: a custom prompt goes; a built-in gets its original text back. */
    suspend fun deletePrompt(key: String): Result<MemoryPromptList>

    /** Writes the phone's copy of the prompt file back over a reset one. */
    suspend fun restorePrompts(): Result<MemoryPromptList>

    /** Keeps the reset prompt file: it becomes the phone's copy. */
    suspend fun dismissPromptReset()

    /**
     * Memory Books' side prompts, read fresh from its side prompt file. [MemoryBooksFailure.Unreadable]
     * when the file can't be read or isn't Memory Books' shape.
     */
    suspend fun sidePrompts(): Result<SidePromptList>

    /**
     * Saves side prompt [key]'s [name], [prompt] (neither empty) and [responseFormat], on the file
     * read fresh just before; every other field, prompt and set stays as read, and the page reloads
     * afterwards as for a summary prompt. With [loaded] (the prompt as the editor opened it),
     * [MemoryBooksFailure.Changed] when the file's entry no longer has its name or texts. Refused
     * with [MemoryBooksFailure.Macro] or [MemoryBooksFailure.KeywordMacro] (the macros named in the
     * exception); [MemoryBooksFailure.Gone] and [MemoryBooksFailure.Unreadable] as for summary prompts.
     */
    suspend fun saveSidePrompt(key: String, name: String, prompt: String, responseFormat: String, loaded: SidePrompt? = null): Result<SidePromptList>

    /**
     * Turns side prompt [key] on or off (only one that runs by itself). While no prompt reload is
     * waiting, through Memory Books' own command, which needs no reload; otherwise a file write
     * that joins the waiting reload.
     */
    suspend fun setSidePromptEnabled(key: String, enabled: Boolean): Result<SidePromptList>

    /** Writes the phone's copy of the side prompt file back over a reset one. */
    suspend fun restoreSidePrompts(): Result<SidePromptList>

    /** Keeps the reset side prompt file: it becomes the phone's copy. */
    suspend fun dismissSidePromptReset()
}
