package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.domain.model.memorybooks.AutoMemoryCount
import com.tiffles.travelingtavern.domain.model.memorybooks.CreatedProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.HideAfterMemory
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettings
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.model.memorybooks.CopiedPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPromptList
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileConnection
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileLock
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileRef
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptList
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptRuns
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
    override val latestPrompts = MutableStateFlow<MemoryPromptList?>(null)
    override val promptReload = MutableStateFlow<PromptReload>(PromptReload.Idle)
    override val promptReset = MutableStateFlow<PromptResetNotice?>(null)
    override val latestSidePrompts = MutableStateFlow<SidePromptList?>(null)
    override val sidePromptReset = MutableStateFlow<PromptResetNotice?>(null)
    var restoreCalls = 0
    var dismissCalls = 0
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
    /** The prompt file as the fake keeps it; [promptsWritable]: the version allows writes. */
    var prompts: MutableList<MemoryPrompt> = mutableListOf(
        MemoryPrompt("summary", "Summary", "Summary text with title, content and keywords", builtin = true, usedBy = listOf("Current SillyTavern Settings")),
        MemoryPrompt("minimal", "Minimal", "Minimal text with title, content and keywords", builtin = true)
    )
    var promptsWritable = true

    /** When set, prompt reads fail with this. */
    var failPromptReads: MemoryBooksFailure? = null
    val savedPrompts = mutableListOf<Triple<String, String, String>>()
    val copiedPrompts = mutableListOf<Pair<String, String>>()
    val copiedTexts = mutableListOf<String?>()
    val deletedPrompts = mutableListOf<String>()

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

    override suspend fun prompts(): Result<MemoryPromptList> =
        failPromptReads?.let { Result.failure(MemoryBooksException(it)) } ?: Result.success(promptList())

    /** As the page: with [loaded], refuses as Changed when the prompt's text or name differs from it. */
    override suspend fun savePrompt(key: String, name: String, text: String, loaded: MemoryPrompt?): Result<MemoryPromptList> {
        savedPrompts += Triple(key, name, text)
        return promptWrite {
            val i = prompts.indexOfFirst { it.key == key && it.inFile }
            if (i < 0) return@promptWrite MemoryBooksFailure.Gone
            if (loaded != null && (prompts[i].text != loaded.text || prompts[i].name != loaded.name)) return@promptWrite MemoryBooksFailure.Changed
            prompts[i] = prompts[i].copy(name = name.trim(), text = text.trim())
            null
        }.map { promptList() }
    }

    /** As the page: the copy's key is its name in lower case with '-' for anything else, -2 … while taken. */
    override suspend fun copyPrompt(key: String, name: String, text: String?): Result<CopiedPrompt> {
        copiedPrompts += key to name
        copiedTexts += text
        var newKey = ""
        return promptWrite {
            val source = prompts.firstOrNull { it.key == key && it.inFile } ?: return@promptWrite MemoryBooksFailure.Gone
            val newName = name.ifBlank { source.name + " (Copy)" }
            val base = newName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            newKey = base
            var n = 2
            while (prompts.any { it.key == newKey }) newKey = "$base-${n++}"
            prompts.add(0, MemoryPrompt(newKey, newName, text?.takeIf { it.isNotBlank() } ?: source.text))
            null
        }.map { CopiedPrompt(newKey, promptList()) }
    }

    override suspend fun deletePrompt(key: String): Result<MemoryPromptList> {
        deletedPrompts += key
        return promptWrite {
            val i = prompts.indexOfFirst { it.key == key && it.inFile }
            if (i < 0) return@promptWrite MemoryBooksFailure.Gone
            if (prompts[i].builtin) prompts[i] = prompts[i].copy(text = null) else prompts.removeAt(i)
            null
        }.map { promptList() }
    }

    override suspend fun restorePrompts(): Result<MemoryPromptList> {
        restoreCalls++
        return promptWrite { promptReset.value = null; null }.map { promptList() }
    }

    override suspend fun dismissPromptReset() {
        dismissCalls++
        promptReset.value = null
    }

    /** The side prompt file as the fake keeps it; [sideWritable]: the version allows writes. */
    var sidePrompts: MutableList<SidePrompt> = mutableListOf(
        SidePrompt("assess", "Assess", enabled = false, prompt = "Assess text", responseFormat = "Format", runs = SidePromptRuns(afterMemory = true, byHand = true)),
        SidePrompt("notes", "Notes", enabled = false, prompt = "Notes text", responseFormat = "", runs = SidePromptRuns(byHand = true)),
        SidePrompt("clip-review", "Memory Assistance", enabled = false, prompt = "MA", responseFormat = "", assistance = true)
    )
    var sideWritable = true
    var sideHasSets = false

    /** When set, side prompt reads fail with this. */
    var failSideReads: MemoryBooksFailure? = null

    /** When set, the next side prompt save is refused for these custom macros (Macro). */
    var refuseMacros: List<String>? = null
    val savedSidePrompts = mutableListOf<List<String>>()
    val switched = mutableListOf<Pair<String, Boolean>>()
    var sideRestoreCalls = 0
    var sideDismissCalls = 0

    override suspend fun sidePrompts(): Result<SidePromptList> =
        failSideReads?.let { Result.failure(MemoryBooksException(it)) } ?: Result.success(sideList())

    /** As the page: with [loaded], refuses as Changed when the prompt's name or texts differ from it. */
    override suspend fun saveSidePrompt(key: String, name: String, prompt: String, responseFormat: String, loaded: SidePrompt?): Result<SidePromptList> {
        savedSidePrompts += listOf(key, name, prompt, responseFormat)
        refuseMacros?.let {
            refuseMacros = null
            return Result.failure(MemoryBooksException(MemoryBooksFailure.Macro, it))
        }
        return promptWrite {
            val i = sidePrompts.indexOfFirst { it.key == key }
            if (i < 0) return@promptWrite MemoryBooksFailure.Gone
            val now = sidePrompts[i]
            if (loaded != null && (now.name != loaded.name || now.prompt != loaded.prompt || now.responseFormat != loaded.responseFormat)) {
                return@promptWrite MemoryBooksFailure.Changed
            }
            sidePrompts[i] = now.copy(name = name.trim(), prompt = prompt.trim(), responseFormat = responseFormat.trim())
            null
        }.map { sideList() }
    }

    override suspend fun setSidePromptEnabled(key: String, enabled: Boolean): Result<SidePromptList> {
        switched += key to enabled
        return promptWrite {
            val i = sidePrompts.indexOfFirst { it.key == key && it.canSwitch }
            if (i < 0) return@promptWrite MemoryBooksFailure.Failed
            sidePrompts[i] = sidePrompts[i].copy(enabled = enabled)
            null
        }.map { sideList() }
    }

    override suspend fun restoreSidePrompts(): Result<SidePromptList> {
        sideRestoreCalls++
        return promptWrite { sidePromptReset.value = null; null }.map { sideList() }
    }

    override suspend fun dismissSidePromptReset() {
        sideDismissCalls++
        sidePromptReset.value = null
    }

    /** Every minimum saved: the kind and its number. */
    val minimums = mutableListOf<Pair<SummaryKind, Int>>()

    override suspend fun setSummaryMinimum(kind: SummaryKind, minimum: Int) = write {
        minimums += kind to minimum
        it
    }

    private fun sideList() = SidePromptList(sidePrompts.toList(), sideWritable, sideHasSets).also { latestSidePrompts.value = it }

    private fun promptList() = MemoryPromptList(prompts.toList(), promptsWritable).also { latestPrompts.value = it }

    private suspend fun promptWrite(change: () -> MemoryBooksFailure?): Result<Unit> {
        writeGate?.await()
        failNext?.let {
            failNext = null
            return Result.failure(MemoryBooksException(it))
        }
        return change()?.let { Result.failure(MemoryBooksException(it)) } ?: Result.success(Unit)
    }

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
    autoTokens = 4000, reviewSummaries = false, hide = HideAfterMemory.UpToLastMemory, keepVisible = 2, earlierMemories = 0, maxLength = 4000,
    suggestSummaries = true, rollBack = false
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
