package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.memorybooks.CreatedProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileRef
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

    suspend fun setup(): Result<MemoryBooksSetup>

    /** Saves one phone setting. */
    suspend fun set(change: MemoryBooksSettingChange): Result<MemoryBooksSetup>

    /** Saves [fields] into [profile], keeping every field the app doesn't show; [makeDefault] also makes it the default. */
    suspend fun saveProfile(profile: ProfileRef, fields: ProfileFields, makeDefault: Boolean): Result<MemoryBooksSetup>

    /** A new profile copied from [source] (every field, a new key), then [fields]; [makeDefault] also makes it the default. */
    suspend fun createProfile(source: ProfileRef, fields: ProfileFields, makeDefault: Boolean): Result<CreatedProfile>

    suspend fun makeDefault(profile: ProfileRef): Result<MemoryBooksSetup>

    /** Deletes [profile] by Memory Books' rules (never the built-in or the last profile). */
    suspend fun deleteProfile(profile: ProfileRef): Result<MemoryBooksSetup>

    /** Memory Books' summary prompts, read fresh from its prompt file. */
    suspend fun prompts(): Result<List<MemoryPrompt>>
}
