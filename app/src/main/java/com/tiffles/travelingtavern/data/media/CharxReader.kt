package com.tiffles.travelingtavern.data.media

import com.tiffles.travelingtavern.data.expressions.ZipEnd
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

/** The expression pictures a card brings. */
sealed interface CharxPictures {
    data object None : CharxPictures

    /** SillyTavern puts them in the folder [name]: the character's name. */
    data class InFolder(val name: String) : CharxPictures

    /** The app can't look into the file. SillyTavern may still be able to. */
    data object Unknown : CharxPictures
}

/** Looks into a character card in CHARX form, a ZIP file that can hold pictures too. */
fun interface CharxReader {

    /** The expression pictures of the card at [uri]. */
    suspend fun expressions(uri: String): CharxPictures
}

internal class ZipCharxReader @Inject constructor(
    private val zips: ZipFiles,
    @param:CacheFolder private val cache: File
) : CharxReader {

    override suspend fun expressions(uri: String): CharxPictures {
        val file = File(cache, "charx-${UUID.randomUUID()}")
        try {
            var text: String? = null
            val end = zips.walk(
                uri = uri,
                target = { _, name -> file.takeIf { name.endsWith(CARD) && !name.startsWith(NOT_THE_CARD) } },
                onFile = {
                    text = withContext(Dispatchers.IO) { if (file.length() > MAX_CARD_BYTES) null else file.readText() }
                    false
                }
            )
            // One without a card is refused by SillyTavern itself.
            return text?.let { card -> folderIn(card)?.let(CharxPictures::InFolder) ?: CharxPictures.None }
                ?: if (end == ZipEnd.Done) CharxPictures.None else CharxPictures.Unknown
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
        /** SillyTavern takes any file whose name ends so, but none of the copies a Mac adds. */
        const val CARD = "card.json"
        const val NOT_THE_CARD = "__MACOSX"
        const val MAX_CARD_BYTES = 10L * 1024 * 1024
        val EXPRESSION_TYPES = setOf("emotion", "expression")
        val NOT_IN_FOLDER_NAMES = Regex("""[/?<>\\:*|"\x00-\x1f\x80-\x9f]""")
    }
}
