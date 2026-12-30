package com.tiffles.travelingtavern.data.media

import com.tiffles.travelingtavern.data.expressions.ZipFiles
import com.tiffles.travelingtavern.di.CacheFolder
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Looks into a character card in CHARX form, a ZIP file that can hold pictures too. */
fun interface CharxReader {

    /**
     * The folder SillyTavern puts the expression pictures of the card at [uri] in: the character's name. Null when the
     * card has none, or can't be read.
     */
    suspend fun expressionsFolder(uri: String): String?
}

internal class ZipCharxReader @Inject constructor(
    private val zips: ZipFiles,
    @param:CacheFolder private val cache: File
) : CharxReader {

    override suspend fun expressionsFolder(uri: String): String? {
        val file = File(cache, "charx-${UUID.randomUUID()}")
        try {
            var text: String? = null
            zips.walk(
                uri = uri,
                target = { _, name -> file.takeIf { name == CARD } },
                onFile = {
                    text = withContext(Dispatchers.IO) { file.readText() }
                    false
                }
            )
            return text?.let(::folderIn)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
    }

    /** The same fields SillyTavern goes by. */
    private fun folderIn(card: String): String? {
        val whole = runCatching { Json.parseToJsonElement(card) }.getOrNull() as? JsonObject ?: return null
        val data = whole["data"] as? JsonObject ?: return null
        val assets = (data["assets"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        if (assets.none { it.text("type")?.lowercase() in EXPRESSION_TYPES }) return null
        val name = data.text("name")?.ifEmpty { null } ?: whole.text("name")
        return name?.replace(NOT_IN_FOLDER_NAMES, "")?.ifEmpty { null }
    }

    private fun JsonObject.text(field: String) = (this[field] as? JsonPrimitive)?.contentOrNull

    private companion object {
        const val CARD = "card.json"
        val EXPRESSION_TYPES = setOf("emotion", "expression")
        val NOT_IN_FOLDER_NAMES = Regex("""[/?<>\\:*|"\x00-\x1f\x80-\x9f]""")
    }
}
