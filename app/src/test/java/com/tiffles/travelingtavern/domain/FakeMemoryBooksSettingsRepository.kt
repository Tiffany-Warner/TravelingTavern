package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.memorybooks.AutoMemoryCount
import com.tiffles.travelingtavern.domain.model.memorybooks.CreatedProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.HideAfterMemory
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettings
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileConnection
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileLock
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileRef
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import com.tiffles.travelingtavern.ui.settings.memorybooks.with
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Keeps one [MemoryBooksSetup] and records each call. [failNext] makes the next write fail with that
 * reason; [failReads] makes reads fail.
 */
class FakeMemoryBooksSettingsRepository(var current: MemoryBooksSetup = fakeSetup()) : MemoryBooksSettingsRepository {
    override val latest = MutableStateFlow<MemoryBooksSetup?>(null)
    val changes = mutableListOf<MemoryBooksSettingChange>()
    val saved = mutableListOf<Triple<ProfileRef, ProfileFields, Boolean>>()
    val created = mutableListOf<Triple<ProfileRef, ProfileFields, Boolean>>()
    val defaults = mutableListOf<ProfileRef>()
    val deleted = mutableListOf<ProfileRef>()
    var failNext: MemoryBooksFailure? = null
    var failReads = false

    /** The next write saves, then answers Failed (as an answer that didn't come in time). */
    var saveThenFail = false

    /** While set, writes wait for it: a test can see what shows before SillyTavern answers. */
    var writeGate: CompletableDeferred<Unit>? = null
    var promptList: Result<List<MemoryPrompt>> = Result.success(listOf(MemoryPrompt("summary", "Summary"), MemoryPrompt("minimal", "Minimal")))

    override suspend fun setup(): Result<MemoryBooksSetup> =
        if (failReads) Result.failure(MemoryBooksException(MemoryBooksFailure.Failed)) else ok(current)

    override suspend fun set(change: MemoryBooksSettingChange): Result<MemoryBooksSetup> {
        changes += change
        return write { it.copy(settings = it.settings.with(change)) }
    }

    override suspend fun saveProfile(profile: ProfileRef, fields: ProfileFields, makeDefault: Boolean): Result<MemoryBooksSetup> {
        saved += Triple(profile, fields, makeDefault)
        return write { setup ->
            setup.copy(
                profiles = setup.profiles.map { if (it.index == profile.index) it.with(fields) else it },
                defaultIndex = if (makeDefault) profile.index else setup.defaultIndex
            )
        }
    }

    override suspend fun createProfile(source: ProfileRef, fields: ProfileFields, makeDefault: Boolean): Result<CreatedProfile> {
        created += Triple(source, fields, makeDefault)
        val result = write { setup ->
            val copy = setup.profiles.first { it.index == source.index }
                .copy(index = setup.profiles.size, key = "new${setup.profiles.size}", builtin = false)
                .with(fields)
            setup.copy(profiles = setup.profiles + copy, defaultIndex = if (makeDefault) copy.index else setup.defaultIndex)
        }
        return result.map { CreatedProfile(it, it.profiles.last().index) }
    }

    override suspend fun makeDefault(profile: ProfileRef): Result<MemoryBooksSetup> {
        defaults += profile
        return write { it.copy(defaultIndex = profile.index) }
    }

    override suspend fun deleteProfile(profile: ProfileRef): Result<MemoryBooksSetup> {
        deleted += profile
        return write { setup ->
            val rest = setup.profiles.filter { it.index != profile.index }.mapIndexed { i, p -> p.copy(index = i) }
            val default = when {
                setup.defaultIndex == profile.index -> 0
                setup.defaultIndex > profile.index -> setup.defaultIndex - 1
                else -> setup.defaultIndex
            }
            setup.copy(profiles = rest, defaultIndex = default)
        }
    }

    override suspend fun prompts(): Result<List<MemoryPrompt>> = promptList

    private suspend fun write(change: (MemoryBooksSetup) -> MemoryBooksSetup): Result<MemoryBooksSetup> {
        writeGate?.await()
        failNext?.let {
            failNext = null
            return Result.failure(MemoryBooksException(it))
        }
        current = change(current)
        if (saveThenFail) {
            saveThenFail = false
            return Result.failure(MemoryBooksException(MemoryBooksFailure.Failed))
        }
        return ok(current)
    }

    private fun ok(setup: MemoryBooksSetup): Result<MemoryBooksSetup> = Result.success(setup).also { latest.value = setup }

    private fun MemoryBooksProfile.with(fields: ProfileFields) = copy(
        name = fields.name ?: name,
        connection = fields.connection ?: connection,
        model = fields.model ?: model,
        temperature = fields.temperature ?: temperature,
        prompt = fields.prompt ?: prompt
    )
}

fun fakeSettings(writable: Boolean = true) = MemoryBooksSettings(
    writable = writable, reviewMemories = false, autoMemories = false, autoCount = AutoMemoryCount.Messages, autoMessages = 50,
    autoTokens = 4000, reviewSummaries = false, hide = HideAfterMemory.UpToLastMemory, keepVisible = 2, earlierMemories = 0, maxLength = 4000
)

fun fakeProfile(
    index: Int,
    name: String,
    connection: ProfileConnection = ProfileConnection.Provider("openrouter", "OpenRouter"),
    builtin: Boolean = false,
    lock: ProfileLock? = null,
    oldCustomPrompt: Boolean = false
) = MemoryBooksProfile(
    index = index, key = "k$index", name = name, connection = connection, model = "m$index", temperature = 0.7,
    prompt = "summary", builtin = builtin, oldCustomPrompt = oldCustomPrompt, lock = lock
)

fun fakeSetup(settings: MemoryBooksSettings = fakeSettings()) = MemoryBooksSetup(
    settings = settings,
    profiles = listOf(
        fakeProfile(0, "Current SillyTavern Settings", ProfileConnection.SameAsSillyTavern, builtin = true),
        fakeProfile(1, "Main"),
        fakeProfile(2, "Manual", ProfileConnection.OwnKey, lock = ProfileLock.OwnKey)
    ),
    defaultIndex = 1,
    providers = listOf(ProfileConnection.Provider("openrouter", "OpenRouter"), ProfileConnection.Provider("openai", "OpenAI"))
)
