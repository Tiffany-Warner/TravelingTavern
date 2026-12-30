package com.tiffles.travelingtavern.data.repository

import android.content.Context
import android.util.Log
import com.tiffles.travelingtavern.data.media.BackgroundPictures
import com.tiffles.travelingtavern.data.media.UnreadablePicture
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackground
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackgroundResult
import com.tiffles.travelingtavern.domain.repository.ChatBackgroundRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ChatBackgroundRepository] as a list (JSON) and two pictures per character in a private [folder] of the app, which is left out of Android
 * backup and device transfer (`res/xml` backup rules). Every picture gets a new file name, so nothing shows an older one it has kept.
 * The list is what counts: it changes only once the new files are there, and old files go after it. A character that is missing
 * loses nothing; only [remove] deletes. Call [start] once, from `Application.onCreate`. Names, paths and pictures are never logged.
 */
@Singleton
class ChatBackgroundRepositoryImpl internal constructor(
    private val folder: File,
    private val pictures: BackgroundPictures,
    private val scope: CoroutineScope
) : ChatBackgroundRepository {

    @Inject
    constructor(@ApplicationContext context: Context, pictures: BackgroundPictures, @ApplicationScope scope: CoroutineScope) :
        this(File(context.filesDir, FOLDER), pictures, scope)

    private val json = Json { ignoreUnknownKeys = true }

    /** One read or change at a time. */
    private val mutex = Mutex()

    /** The list as it is in its file; null until it could be read. */
    private var saved: Map<String, Saved>? = null

    private val _backgrounds = MutableStateFlow<Map<String, ChatBackground>?>(null)
    override val backgrounds: StateFlow<Map<String, ChatBackground>?> = _backgrounds.asStateFlow()

    /** Reads the list, without holding up the app's start. */
    fun start() {
        scope.launch {
            locked {
                try {
                    deleteAllBut(read())
                } catch (e: IOException) {
                    Log.w(TAG, "Backgrounds not read: ${e.javaClass.simpleName}")
                }
            }
        }
    }

    override suspend fun set(characterId: String, uri: String, crop: PhotoCrop): ChatBackgroundResult = save(characterId) {
        val original = newFile()
        val aspect = pictures.copy(uri, original)
        saved(original, aspect, crop)
    }

    override suspend fun recrop(characterId: String, crop: PhotoCrop): ChatBackgroundResult = save(characterId) { before ->
        if (before == null) throw UnreadablePicture()
        saved(File(folder, before.original), before.aspect, crop)
    }

    override suspend fun remove(characterId: String): Boolean = locked {
        try {
            val list = saved ?: read()
            if (characterId in list) write(list - characterId)
            true
        } catch (e: IOException) {
            Log.w(TAG, "Background not removed: ${e.javaClass.simpleName}")
            false
        }
    }

    private suspend fun save(characterId: String, make: suspend (before: Saved?) -> Saved): ChatBackgroundResult = locked {
        try {
            Files.createDirectories(folder.toPath())
            val list = saved ?: read()
            write(list + (characterId to make(list[characterId])))
            ChatBackgroundResult.Saved
        } catch (e: IOException) {
            Log.w(TAG, "Background not saved: ${e.javaClass.simpleName}")
            // What was made of it before it failed.
            saved?.let(::deleteAllBut)
            if (e is UnreadablePicture) ChatBackgroundResult.Unreadable else ChatBackgroundResult.NotSaved
        }
    }

    private suspend fun <T> locked(work: suspend () -> T): T = mutex.withLock { withContext(Dispatchers.IO) { work() } }

    /** Cuts the [crop] part into a new file. */
    private suspend fun saved(original: File, aspect: Float, crop: PhotoCrop): Saved {
        val picture = newFile()
        val brightness = pictures.cut(original, crop, picture)
        return Saved(picture.name, original.name, aspect, crop.left, crop.top, crop.right, crop.bottom, brightness)
    }

    private fun newFile() = File(folder, "${UUID.randomUUID()}.jpg")

    /** A list that is damaged counts as empty; one that can't be read now throws, so that nothing takes its place. */
    private fun read(): Map<String, Saved> {
        val file = File(folder, LIST_FILE)
        val list = if (!file.exists()) emptyMap() else {
            try {
                json.decodeFromString<Map<String, Saved>>(file.readText())
            } catch (e: SerializationException) {
                Log.w(TAG, "Backgrounds unreadable: ${e.javaClass.simpleName}")
                emptyMap()
            }
        }
        show(list)
        return list
    }

    private fun write(list: Map<String, Saved>) {
        val temp = File(folder, "$LIST_FILE.tmp")
        temp.writeText(json.encodeToString(list))
        Files.move(temp.toPath(), File(folder, LIST_FILE).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        show(list)
        deleteAllBut(list)
    }

    private fun show(list: Map<String, Saved>) {
        saved = list
        _backgrounds.value = list.mapNotNull { (id, background) -> background.toDomain()?.let { id to it } }.toMap()
    }

    private fun deleteAllBut(list: Map<String, Saved>) {
        val kept = list.values.flatMapTo(hashSetOf(LIST_FILE)) { listOf(it.picture, it.original) }
        folder.listFiles()?.filter { it.name !in kept }?.forEach { it.delete() }
    }

    /** Null when a file of it is gone: the character has no background then. */
    private fun Saved.toDomain(): ChatBackground? {
        val (shown, whole) = File(folder, picture) to File(folder, original)
        if (!shown.exists() || !whole.exists()) return null
        return ChatBackground(FILE_SCHEME + shown.path, FILE_SCHEME + whole.path, PhotoCrop(left, top, right, bottom), aspect, brightness)
    }

    /** [picture] and [original]: file names in the folder. A field added later needs a default. */
    @Serializable
    private data class Saved(
        val picture: String,
        val original: String,
        val aspect: Float,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        /** One saved without it counts as white, which keeps text readable. */
        val brightness: Float = 1f
    )

    private companion object {
        const val TAG = "ChatBackgrounds"
        const val FOLDER = "chat-backgrounds"
        const val LIST_FILE = "backgrounds.json"
        const val FILE_SCHEME = "file://"
    }
}
