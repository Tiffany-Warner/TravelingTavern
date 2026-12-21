package com.tiffles.travelingtavern.data.settings

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The phone's copy of one of Memory Books' prompt files, as the app last read it, and when. [resetOpen]: a
 * reset was found and the user hasn't chosen Restore or Dismiss yet; the copy then stays as it is.
 */
data class StoredPrompts(val file: JsonObject, val takenAt: Instant, val resetOpen: Boolean = false)

/** Which of Memory Books' prompt files a copy is of. */
enum class PromptFileKind {
    /** Its summary prompts (Memory prompts). */
    Summary,

    /** Its side prompts. */
    Side
}

/** The phone's copy of each of Memory Books' prompt files, one per server and file. */
interface PromptBackups {
    /** The copy of [kind] kept for [server], or null when there is none (or it can't be read). */
    suspend fun read(server: String, kind: PromptFileKind): StoredPrompts?

    suspend fun write(server: String, kind: PromptFileKind, prompts: StoredPrompts)
}

/**
 * [PromptBackups] as one JSON file per server and prompt file in the app's private files folder,
 * named by a hash of the server address so the address itself isn't in the name. The content is never logged, and
 * the folder is left out of Android backup and device transfer (`res/xml` backup rules).
 */
@Singleton
class PromptBackupStore @Inject constructor(
    @ApplicationContext private val context: Context
) : PromptBackups {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun read(server: String, kind: PromptFileKind): StoredPrompts? = withContext(Dispatchers.IO) {
        val file = fileFor(server, kind)
        if (!file.exists()) return@withContext null
        runCatching { json.decodeFromString<Saved>(file.readText()) }
            .onFailure { Log.w(TAG, "Prompt copy unreadable: ${it.javaClass.simpleName}") }
            .getOrNull()
            ?.let { StoredPrompts(it.file, Instant.ofEpochMilli(it.takenAt), it.resetOpen) }
    }

    override suspend fun write(server: String, kind: PromptFileKind, prompts: StoredPrompts) = withContext(Dispatchers.IO) {
        val file = fileFor(server, kind)
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(json.encodeToString(Saved(prompts.takenAt.toEpochMilli(), prompts.file, prompts.resetOpen)))
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
        Unit
    }

    /** The summary prompts' copy keeps the name it had before side prompts had one: `<hash>.json`. */
    private fun fileFor(server: String, kind: PromptFileKind): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(server.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val suffix = when (kind) {
            PromptFileKind.Summary -> ""
            PromptFileKind.Side -> "-side"
        }
        return File(File(context.filesDir, FOLDER), "$hash$suffix.json")
    }

    @Serializable
    private data class Saved(val takenAt: Long, val file: JsonObject, val resetOpen: Boolean = false)

    private companion object {
        const val TAG = "PromptBackupStore"
        const val FOLDER = "memory-prompt-copies"
    }
}
