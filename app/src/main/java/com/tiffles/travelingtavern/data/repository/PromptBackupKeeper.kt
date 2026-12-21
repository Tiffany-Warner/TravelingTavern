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
 * app reads (and every file its own writes leave) goes through [onFile]: a reset ([PromptResetCheck])
 * raises [reset] and never replaces the copy; any other file becomes the copy, with the time.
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

    /** Checks [file] (read from the page, or left by the app's write) against the copy, then keeps it or raises [reset]. */
    suspend fun onFile(file: JsonObject, builtinKeys: Set<String>) = lock.withLock {
        val server = server() ?: return@withLock
        lastFile = file
        val stored = backups.read(server)
        if (stored != null && PromptResetCheck.isReset(file, stored.file, builtinKeys)) {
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
