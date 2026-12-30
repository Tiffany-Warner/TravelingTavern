package com.tiffles.travelingtavern.ui.components

import androidx.lifecycle.SavedStateHandle
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * What the user changed in an editor and hasn't saved, kept through Android closing the app. One longer than
 * [MAX_LENGTH] isn't kept: Android ends an app that hands it too much.
 */
class EditorDraft<T : Any>(private val handle: SavedStateHandle, private val serializer: KSerializer<T>) {

    /** What was kept, or null: nothing was changed. */
    fun read(): T? = handle.get<String>(KEY)?.let { Json.decodeFromString(serializer, it) }

    /** Keeps [draft] in place of the one before; null when nothing is unsaved. */
    fun keep(draft: T?) {
        val text = draft?.let { Json.encodeToString(serializer, it) }?.takeIf { it.length <= MAX_LENGTH }
        if (text == null) handle.remove<String>(KEY) else handle[KEY] = text
    }

    internal companion object {
        private const val KEY = "editorDraft"
        const val MAX_LENGTH = 100_000
    }
}
