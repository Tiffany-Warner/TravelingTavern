package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.settings.PromptBackups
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
 * Keeps the phone's copy of Memory Books' prompt file up to date and spots a reset. Every file the
 * app reads (and every file its own writes leave) goes through [onFile]. The file as read is checked
 * (for a write, the file before its change: an edit made on a reset file doesn't hide the reset): a
 * reset ([PromptResetCheck]) raises [reset] and never replaces the copy; any other file becomes the
 * copy, with the time. Only Restore and Dismiss end a reset.
 */
@Singleton
class PromptBackupKeeper internal constructor(
    private val backups: PromptBackups,
    private val servers: ServerConfigRepository,
    private val clock: Clock
) {
    @Inject constructor(backups: PromptBackups, servers: ServerConfigRepository) : this(backups, servers, Clock.systemUTC())

    private val lock = Mutex()
    private val _reset = MutableStateFlow<PromptResetNotice?>(null)

    /** Set while the last file read looks like Memory Books' reset; the copy's time. */
    val reset: StateFlow<PromptResetNotice?> = _reset.asStateFlow()

    /** The file of the last read, kept for [dismiss]. */
    private var lastFile: JsonObject? = null

    /**
     * Checks a file from the page against the copy, then keeps it or raises [reset]. [file]: as read,
     * or as the app's write left it; [before]: for a write, the file as read before the change.
     * [restored]: the answer to Restore, which always becomes the copy.
     */
    suspend fun onFile(file: JsonObject, builtinKeys: Set<String>, before: JsonObject? = null, restored: Boolean = false) =
        lock.withLock {
            val server = server() ?: return@withLock
            lastFile = file
            val stored = backups.read(server)
            val wasReset = !restored && stored != null && PromptResetCheck.isReset(before ?: file, stored.file, builtinKeys)
            if (wasReset && stored != null) {
                _reset.value = PromptResetNotice(stored.takenAt)
            } else {
                backups.write(server, StoredPrompts(file, clock.instant()))
                _reset.value = null
            }
        }

    /** The copy to write back on Restore, or null when there is none. */
    suspend fun stored(): JsonObject? = lock.withLock { server()?.let { backups.read(it)?.file } }

    /** Keeps the reset file: it becomes the copy, and [reset] clears. */
    suspend fun dismiss() = lock.withLock {
        val server = server() ?: return@withLock
        lastFile?.let { backups.write(server, StoredPrompts(it, clock.instant())) }
        _reset.value = null
    }

    private suspend fun server(): String? = servers.observe().first()?.baseUrl
}
