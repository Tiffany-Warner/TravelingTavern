package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.settings.PromptBackups
import com.tiffles.travelingtavern.data.settings.PromptFileKind
import com.tiffles.travelingtavern.data.settings.StoredPrompts
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the phone's copy of each of Memory Books' prompt files up to date and spots a reset. Every
 * file the app reads (and every file its own writes leave) goes through [onFile]. The file as read
 * is checked (for a write, the file before its change: an edit made on a reset file doesn't hide the
 * reset): a reset ([PromptResetCheck] for the summary prompts, [SidePromptResetCheck] for the side
 * prompts) raises [reset] and never replaces the copy; any other file becomes the copy, with the
 * time. A reset found stays open, saved with the copy (so a restart keeps it), until Restore or
 * Dismiss: meanwhile no read or write replaces the copy. Each file kind has its own copy and reset.
 */
@Singleton
class PromptBackupKeeper internal constructor(
    private val backups: PromptBackups,
    private val servers: ServerConfigRepository,
    private val clock: Clock
) {
    @Inject constructor(backups: PromptBackups, servers: ServerConfigRepository) : this(backups, servers, Clock.systemUTC())

    private val lock = Mutex()
    private val resets = PromptFileKind.entries.associateWith { MutableStateFlow<PromptResetNotice?>(null) }

    /** The file of the last read of each kind, kept for [dismiss]. */
    private val lastFiles = mutableMapOf<PromptFileKind, JsonObject>()

    /** Set while the last [kind] file read looks like Memory Books' reset; the copy's time. */
    fun reset(kind: PromptFileKind): StateFlow<PromptResetNotice?> = resets.getValue(kind).asStateFlow()

    /**
     * Checks a [kind] file from the page against the copy, then keeps it or raises [reset]. [file]:
     * as read, or as the app's write left it; [before]: for a write, the file as read before the
     * change. [builtinKeys]: the keys of Memory Books' own prompts. [restored]: the answer to
     * Restore, which always becomes the copy.
     */
    suspend fun onFile(
        kind: PromptFileKind,
        file: JsonObject,
        builtinKeys: Set<String>,
        before: JsonObject? = null,
        restored: Boolean = false
    ) = lock.withLock {
        val server = server() ?: return@withLock
        lastFiles[kind] = file
        val stored = backups.read(server, kind)
        when {
            restored || stored == null -> keep(server, kind, file)
            stored.resetOpen -> resets.getValue(kind).value = PromptResetNotice(stored.takenAt)
            isReset(kind, before ?: file, stored.file, builtinKeys) -> {
                backups.write(server, kind, stored.copy(resetOpen = true))
                resets.getValue(kind).value = PromptResetNotice(stored.takenAt)
            }
            else -> keep(server, kind, file)
        }
    }

    /** The [kind] copy to write back on Restore, or null when there is none. */
    suspend fun stored(kind: PromptFileKind): JsonObject? = lock.withLock { server()?.let { backups.read(it, kind)?.file } }

    /** Keeps the reset [kind] file: it becomes the copy, and its [reset] clears. */
    suspend fun dismiss(kind: PromptFileKind) = lock.withLock {
        val server = server() ?: return@withLock
        lastFiles[kind]?.let { keep(server, kind, it) }
        resets.getValue(kind).value = null
    }

    private fun isReset(kind: PromptFileKind, file: JsonObject, stored: JsonObject, builtinKeys: Set<String>): Boolean = when (kind) {
        PromptFileKind.Summary -> PromptResetCheck.isReset(file, stored, builtinKeys)
        PromptFileKind.Side -> SidePromptResetCheck.isReset(file, stored, builtinKeys)
    }

    /** [file] becomes the [kind] copy, taken now; no reset open. */
    private suspend fun keep(server: String, kind: PromptFileKind, file: JsonObject) {
        backups.write(server, kind, StoredPrompts(file, clock.instant()))
        resets.getValue(kind).value = null
    }

    private suspend fun server(): String? = servers.observe().first()?.baseUrl
}
