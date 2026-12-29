package com.tiffles.travelingtavern.data.repository

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CreatedCharacter
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.characters.ReminderFrom
import com.tiffles.travelingtavern.domain.repository.UnsavedCharacterRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [UnsavedCharacterRepository] as one JSON file and the picture's copy in a private [folder] of the
 * app, which is left out of Android backup and device transfer (`res/xml` backup rules). The picked
 * address itself stops working once the app closes, hence the copy. Files are written beside their
 * place and then moved there, so a half-written one is never read. The content is never logged.
 */
@Singleton
class UnsavedCharacterRepositoryImpl internal constructor(
    private val folder: File,
    private val scope: CoroutineScope,
    private val openPicture: (uri: String) -> InputStream?
) : UnsavedCharacterRepository {

    @Inject
    constructor(@ApplicationContext context: Context, @ApplicationScope scope: CoroutineScope) : this(
        folder = File(context.filesDir, FOLDER),
        scope = scope,
        openPicture = { context.contentResolver.openInputStream(it.toUri()) }
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    /** The picked picture that was copied last, and its copy's file name. */
    private var copied: Pair<String, String>? = null

    /**
     * Set while the kept character is being saved, one object per save. Not on disk: Android closing
     * the app ends the save too.
     */
    private var saving: Any? = null

    override suspend fun read(): NewCharacter? = locked {
        if (saving != null) return@locked null
        val file = File(folder, CHARACTER_FILE)
        if (!file.exists()) {
            // A picture may be left there ([whileSaving]).
            clear()
            return@locked null
        }
        runCatching { json.decodeFromString<Saved>(file.readText()).toDomain() }
            .onFailure {
                Log.w(TAG, "Unsaved character unreadable: ${it.javaClass.simpleName}")
                clear()
            }
            .getOrNull()
    }

    override fun keep(character: NewCharacter) {
        if (character.isBlank) return delete()
        inOrder {
            saving = null
            write(character)
        }
    }

    override fun delete() = inOrder { if (saving == null) clear() }

    override suspend fun whileSaving(character: NewCharacter, save: suspend () -> Result<CreatedCharacter>): Result<CreatedCharacter> {
        val thisSave = Any()
        inOrder {
            saving = thisSave
            write(character)
        }
        var created: CreatedCharacter? = null
        try {
            return save().also { created = it.getOrNull() }
        } finally {
            inOrder {
                if (saving === thisSave) {
                    saving = null
                    created?.let { if (it.isPictureSaved) clear() else File(folder, CHARACTER_FILE).delete() }
                }
            }
        }
    }

    /** Undispatched, so the calls queue for the lock (which is fair) in the order they were made. */
    private fun inOrder(work: () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            locked { runCatching(work).onFailure { Log.w(TAG, "Unsaved character not kept: ${it.javaClass.simpleName}") } }
        }
    }

    private suspend fun <T> locked(work: () -> T): T = mutex.withLock { withContext(Dispatchers.IO) { work() } }

    private fun write(character: NewCharacter) {
        Files.createDirectories(folder.toPath())
        val picture = character.pictureUri?.let(::pictureFile)
        val temp = File(folder, "$CHARACTER_FILE.tmp")
        temp.writeText(json.encodeToString(character.toSaved(picture)))
        temp.moveTo(File(folder, CHARACTER_FILE))
        folder.listFiles()?.filter { it.name != CHARACTER_FILE && it.name != picture }?.forEach { it.delete() }
    }

    private fun clear() {
        copied = null
        folder.deleteRecursively()
    }

    /** The name of the kept copy of [uri], copied now unless it already was; null when it can't be read. */
    private fun pictureFile(uri: String): String? {
        ownFile(uri)?.let { return it }
        copied?.let { (source, name) -> if (source == uri && File(folder, name).exists()) return name }
        val name = "picture-${UUID.randomUUID()}"
        return try {
            val temp = File(folder, "$name.tmp")
            val input = openPicture(uri) ?: throw IOException("No picture")
            input.use { from -> temp.outputStream().use { from.copyTo(it) } }
            temp.moveTo(File(folder, name))
            copied = uri to name
            name
        } catch (e: IOException) {
            pictureNotKept(e)
        } catch (e: SecurityException) {
            pictureNotKept(e)
        }
    }

    private fun pictureNotKept(e: Exception): String? {
        Log.w(TAG, "Picture not kept: ${e.javaClass.simpleName}")
        return null
    }

    /** The file name when [uri] already is a kept copy (a character that was continued). */
    private fun ownFile(uri: String): String? =
        uri.removePrefix(FILE_SCHEME).takeIf { it != uri }?.let(::File)?.takeIf { it.parentFile == folder && it.exists() }?.name

    private fun File.moveTo(target: File) {
        Files.move(toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun Saved.toDomain(): NewCharacter {
        val file = picture?.let { File(folder, it) }?.takeIf { it.exists() }
        return NewCharacter(
            card = CharacterCard(
                name = name, description = description, firstMessage = firstMessage, scenario = scenario,
                personality = personality, reminder = reminder, reminderDepth = reminderDepth,
                reminderFrom = ReminderFrom.of(reminderFrom), startInstructions = startInstructions,
                endInstructions = endInstructions, notes = notes, tags = tags, madeBy = madeBy, version = version,
                exampleChats = exampleChats, otherGreetings = otherGreetings
            ),
            pictureUri = file?.let { FILE_SCHEME + it.path },
            pictureCrop = if (file == null) PhotoCrop.Full else PhotoCrop(cropLeft, cropTop, cropRight, cropBottom),
            idea = idea
        )
    }

    private fun NewCharacter.toSaved(picture: String?) = Saved(
        name = card.name, description = card.description, firstMessage = card.firstMessage, scenario = card.scenario,
        personality = card.personality, reminder = card.reminder, reminderDepth = card.reminderDepth,
        reminderFrom = card.reminderFrom.role, startInstructions = card.startInstructions,
        endInstructions = card.endInstructions, notes = card.notes, tags = card.tags, madeBy = card.madeBy,
        version = card.version, exampleChats = card.exampleChats, otherGreetings = card.otherGreetings.orEmpty(),
        picture = picture, cropLeft = pictureCrop.left, cropTop = pictureCrop.top,
        cropRight = pictureCrop.right, cropBottom = pictureCrop.bottom, idea = idea
    )

    /**
     * The file's content. [picture] is the copy's file name in the same folder. A field added later needs
     * a default, or characters kept by an older version can't be read any more.
     */
    @Serializable
    private data class Saved(
        val name: String,
        val description: String,
        val firstMessage: String,
        val scenario: String,
        val personality: String,
        val reminder: String,
        val reminderDepth: String,
        val reminderFrom: String,
        val startInstructions: String,
        val endInstructions: String,
        val notes: String,
        val tags: String,
        val madeBy: String,
        val version: String,
        val exampleChats: List<String>,
        val otherGreetings: List<String>,
        val picture: String?,
        val cropLeft: Float,
        val cropTop: Float,
        val cropRight: Float,
        val cropBottom: Float,
        val idea: String = ""
    )

    private companion object {
        const val TAG = "UnsavedCharacter"
        const val FOLDER = "unsaved-character"
        const val CHARACTER_FILE = "character.json"
        const val FILE_SCHEME = "file://"
    }
}
