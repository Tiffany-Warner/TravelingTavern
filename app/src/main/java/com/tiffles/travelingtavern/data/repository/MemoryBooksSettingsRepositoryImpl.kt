package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.PromptFileAnswer
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.bridge.mappers.toPage
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.settings.PromptFileKind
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
import com.tiffles.travelingtavern.domain.repository.LastingSaves
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [MemoryBooksSettingsRepository] backed by the JS bridge (`memory-books.js`): every read and change
 * answers with Memory Books' settings and profiles, or one of its prompt files, read again from the page.
 */
@Singleton
class MemoryBooksSettingsRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val reloader: PromptReloader,
    private val backup: PromptBackupKeeper,
    private val saves: LastingSaves
) : MemoryBooksSettingsRepository {

    private val nextRequestId = AtomicLong()
    private val _latest = MutableStateFlow<MemoryBooksSetup?>(null)
    override val latest: StateFlow<MemoryBooksSetup?> = _latest.asStateFlow()
    private val _latestPrompts = MutableStateFlow<MemoryPromptList?>(null)
    override val latestPrompts: StateFlow<MemoryPromptList?> = _latestPrompts.asStateFlow()
    override val promptReload: StateFlow<PromptReload> = reloader.state
    override val promptReset: StateFlow<PromptResetNotice?> = backup.reset(PromptFileKind.Summary)
    private val _latestSidePrompts = MutableStateFlow<SidePromptList?>(null)
    override val latestSidePrompts: StateFlow<SidePromptList?> = _latestSidePrompts.asStateFlow()
    override val sidePromptReset: StateFlow<PromptResetNotice?> = backup.reset(PromptFileKind.Side)

    override suspend fun setup(): Result<MemoryBooksSetup> =
        exchange("Memory Books settings read") { client.requestMemoryBooksSettings(it) }.map { it.toDomain() }

    override suspend fun set(change: MemoryBooksSettingChange): Result<MemoryBooksSetup> = saves.run {
        val (name, value) = change.toPage()
        exchange("Memory Books setting") { client.setMemoryBooksSetting(it, name, value) }.map { it.toDomain() }
    }

    override suspend fun setSummaryMinimum(kind: SummaryKind, minimum: Int): Result<MemoryBooksSetup> = saves.run {
        exchange("Memory Books minimum") { client.setSummaryMinimum(it, kind.tier, minimum) }.map { it.toDomain() }
    }

    override suspend fun saveProfile(profile: ProfileRef, fields: ProfileFields, makeDefault: Boolean): Result<MemoryBooksSetup> = saves.run {
        exchange("Memory Books profile save") {
            client.saveMemoryBooksProfile(it, profile.index, profile.key, fields.toPage(), makeDefault)
        }.map { it.toDomain() }
    }

    override suspend fun createProfile(source: ProfileRef, fields: ProfileFields, makeDefault: Boolean): Result<CreatedProfile> = saves.run {
        exchange("Memory Books new profile") {
            client.createMemoryBooksProfile(it, source.index, source.key, fields.toPage(), makeDefault)
        }.mapCatching { answer ->
            val index = answer.created ?: throw MemoryBooksException(MemoryBooksFailure.Failed)
            CreatedProfile(answer.toDomain(), index)
        }
    }

    override suspend fun makeDefault(profile: ProfileRef): Result<MemoryBooksSetup> = saves.run {
        exchange("Memory Books default profile") { client.setDefaultMemoryBooksProfile(it, profile.index, profile.key) }.map { it.toDomain() }
    }

    override suspend fun deleteProfile(profile: ProfileRef): Result<MemoryBooksSetup> = saves.run {
        exchange("Memory Books profile delete") { client.deleteMemoryBooksProfile(it, profile.index, profile.key) }.map { it.toDomain() }
    }

    override suspend fun prompts(): Result<MemoryPromptList> =
        promptExchange("Memory prompts read", ACTION_TIMEOUT, write = false) { client.requestMemoryPrompts(it) }.map { it.toList() }

    override suspend fun savePrompt(key: String, name: String, text: String, loaded: MemoryPrompt?): Result<MemoryPromptList> = saves.run {
        promptExchange("Memory prompt save", PROMPT_WRITE_TIMEOUT, write = true) {
            client.saveMemoryPrompt(it, key, name, text, loaded?.text, loaded?.name)
        }.map { it.toList() }
    }

    override suspend fun copyPrompt(key: String, name: String, text: String?): Result<CopiedPrompt> = saves.run {
        promptExchange("Memory prompt copy", PROMPT_WRITE_TIMEOUT, write = true) { client.copyMemoryPrompt(it, key, name, text) }.mapCatching { answer ->
            CopiedPrompt(answer.created ?: throw MemoryBooksException(MemoryBooksFailure.Failed), answer.toList())
        }
    }

    override suspend fun deletePrompt(key: String): Result<MemoryPromptList> = saves.run {
        promptExchange("Memory prompt delete", PROMPT_WRITE_TIMEOUT, write = true) { client.deleteMemoryPrompt(it, key) }.map { it.toList() }
    }

    override suspend fun restorePrompts(): Result<MemoryPromptList> = saves.run {
        val stored = backup.stored(PromptFileKind.Summary) ?: return@run Result.failure(MemoryBooksException(MemoryBooksFailure.Failed))
        promptExchange("Memory prompts restore", PROMPT_WRITE_TIMEOUT, write = true) {
            client.restoreMemoryPrompts(it, stored)
        }.map { it.toList(restored = true) }
    }

    override suspend fun dismissPromptReset() = backup.dismiss(PromptFileKind.Summary)

    override suspend fun sidePrompts(): Result<SidePromptList> =
        sideExchange("Side prompts read", ACTION_TIMEOUT, write = false) { client.requestSidePrompts(it) }.map { it.toList() }

    override suspend fun saveSidePrompt(
        key: String,
        name: String,
        prompt: String,
        responseFormat: String,
        loaded: SidePrompt?
    ): Result<SidePromptList> = saves.run {
        sideExchange("Side prompt save", PROMPT_WRITE_TIMEOUT, write = true) {
            client.saveSidePrompt(it, key, name, prompt, responseFormat, loaded?.name, loaded?.prompt, loaded?.responseFormat)
        }.map { it.toList() }
    }

    override suspend fun setSidePromptEnabled(key: String, enabled: Boolean): Result<SidePromptList> = saves.run {
        sideExchange("Side prompt switch", PROMPT_WRITE_TIMEOUT, write = true) {
            // Memory Books' own command saves from its copy in the page, which is older than the file
            // while a reload is still to come; then the switch is a file write that joins that reload.
            client.setSidePromptEnabled(it, key, enabled, useCommand = reloader.state.value == PromptReload.Idle)
        }.map { it.toList() }
    }

    override suspend fun restoreSidePrompts(): Result<SidePromptList> = saves.run {
        val stored = backup.stored(PromptFileKind.Side) ?: return@run Result.failure(MemoryBooksException(MemoryBooksFailure.Failed))
        sideExchange("Side prompts restore", PROMPT_WRITE_TIMEOUT, write = true) {
            client.restoreSidePrompts(it, stored)
        }.map { it.toList(restored = true) }
    }

    override suspend fun dismissSidePromptReset() = backup.dismiss(PromptFileKind.Side)

    private suspend fun promptExchange(
        what: String,
        timeout: Duration,
        write: Boolean,
        send: suspend (requestId: String) -> Boolean
    ): Result<BridgeMessage.MemoryPrompts> = fileExchange(what, timeout, write, send) { it as? BridgeMessage.MemoryPrompts }

    private suspend fun sideExchange(
        what: String,
        timeout: Duration,
        write: Boolean,
        send: suspend (requestId: String) -> Boolean
    ): Result<BridgeMessage.SidePrompts> = fileExchange(what, timeout, write, send) { it as? BridgeMessage.SidePrompts }

    /**
     * Sends one prompt file command and waits for its answer ([answerOf] picks the answer's type), at
     * most [timeout]. After a [write] that wrote the file, or got no answer (it may have), the page
     * reloads once it is safe. A refused side prompt save carries the macros that refused it.
     */
    private suspend fun <T : PromptFileAnswer> fileExchange(
        what: String,
        timeout: Duration,
        write: Boolean,
        send: suspend (requestId: String) -> Boolean,
        answerOf: (BridgeMessage) -> T?
    ): Result<T> {
        val requestId = "mbp${nextRequestId.incrementAndGet()}"
        var sent = false
        val reply = awaitReply({ send(requestId).also { sent = it } }, timeout) {
            answerOf(it)?.requestId == requestId
        }?.let(answerOf)
        if (write && (reply?.written == true || (reply == null && sent))) reloader.request()
        if (reply?.ok == true) return Result.success(reply)
        Log.w(TAG, "$what failed: ${reply?.error ?: "no answer"}")
        val failure = when (reply?.error) {
            ERROR_GONE -> MemoryBooksFailure.Gone
            ERROR_UNREADABLE -> MemoryBooksFailure.Unreadable
            ERROR_CHANGED -> MemoryBooksFailure.Changed
            ERROR_MACRO -> MemoryBooksFailure.Macro
            ERROR_KEYWORD_MACRO -> MemoryBooksFailure.KeywordMacro
            else -> MemoryBooksFailure.Failed
        }
        return Result.failure(MemoryBooksException(failure, (reply as? BridgeMessage.SidePrompts)?.macros.orEmpty()))
    }

    /** The answer's prompts, kept as the latest; its file goes to the phone's copy (or raises a reset). */
    private suspend fun BridgeMessage.MemoryPrompts.toList(restored: Boolean = false): MemoryPromptList {
        file?.let { backup.onFile(PromptFileKind.Summary, it, prompts.filter { p -> p.builtin }.map { p -> p.key }.toSet(), before, restored) }
        return MemoryPromptList(prompts.map { it.toDomain() }, writable = checked).also { _latestPrompts.value = it }
    }

    /** As [MemoryPrompts.toList], for the side prompt file. */
    private suspend fun BridgeMessage.SidePrompts.toList(restored: Boolean = false): SidePromptList {
        file?.let { backup.onFile(PromptFileKind.Side, it, prompts.filter { p -> p.builtin }.map { p -> p.key }.toSet(), before, restored) }
        return SidePromptList(prompts.map { it.toDomain() }, writable = checked, hasSets = hasSets).also { _latestSidePrompts.value = it }
    }

    /** Sends one settings command and waits for its `memoryBooksSettings` answer. */
    private suspend fun exchange(
        what: String,
        send: suspend (requestId: String) -> Boolean
    ): Result<BridgeMessage.MemoryBooksSettings> {
        val requestId = "mbs${nextRequestId.incrementAndGet()}"
        val reply = awaitReply({ send(requestId) }) {
            it is BridgeMessage.MemoryBooksSettings && it.requestId == requestId
        } as? BridgeMessage.MemoryBooksSettings
        return when {
            reply?.ok == true -> Result.success(reply).also { _latest.value = reply.toDomain() }
            reply?.error == ERROR_GONE -> Result.failure(MemoryBooksException(MemoryBooksFailure.Gone))
            else -> {
                Log.w(TAG, "$what failed: ${reply?.error ?: "no answer"}")
                Result.failure(MemoryBooksException(MemoryBooksFailure.Failed))
            }
        }
    }

    /**
     * Sends once the page is ready and no prompt reload is about to start or running (the reload would cut the command
     * off), at most [RELOAD_WAIT], then waits for the answer, at most [timeout].
     * Null when none came in time.
     */
    private suspend fun awaitReply(
        send: suspend () -> Boolean,
        timeout: Duration = ACTION_TIMEOUT,
        matches: (BridgeMessage) -> Boolean
    ): BridgeMessage? {
        withTimeoutOrNull(RELOAD_WAIT) {
            reloader.state.first { it == PromptReload.Idle || it is PromptReload.Waiting }
        }
        return withTimeoutOrNull(timeout) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait(send, matches)
        }
    }

    private companion object {
        const val TAG = "MemoryBooksSettings"
        const val ERROR_GONE = "gone"
        const val ERROR_UNREADABLE = "unreadable"
        const val ERROR_CHANGED = "changed"
        const val ERROR_MACRO = "macro"
        const val ERROR_KEYWORD_MACRO = "keywordMacro"
        val ACTION_TIMEOUT = 10.seconds

        /** A prompt write reads the file, then uploads it whole: two server round trips. */
        val PROMPT_WRITE_TIMEOUT = 20.seconds

        /** The longest a command waits for a prompt reload: the reload's page-ready bound and a slow load after it. */
        val RELOAD_WAIT = 45.seconds
    }
}
