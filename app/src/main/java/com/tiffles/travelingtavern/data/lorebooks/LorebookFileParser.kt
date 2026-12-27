package com.tiffles.travelingtavern.data.lorebooks

import com.tiffles.travelingtavern.data.media.isCharacterCard
import com.tiffles.travelingtavern.data.media.jsonObjectOf
import com.tiffles.travelingtavern.data.media.text
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFileResult
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookImportFailure
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** Tells from a file's content alone what it is: phones often call a `.json` something else. */
object LorebookFileParser {

    /** [content], a file called [fileName], when it is a lorebook; else what it is instead. */
    fun parse(fileName: String, content: ByteArray): LorebookFileResult {
        if (content.isPng()) return LorebookFileResult.Failed(LorebookImportFailure.IsPicture)
        val file = jsonObjectOf(content)
        if (file?.isCharacterCard() == true) return LorebookFileResult.Failed(LorebookImportFailure.IsCharacter)
        val book = file?.let(::bookIn) ?: return LorebookFileResult.Failed(LorebookImportFailure.NotALorebook)
        val name = book.ownName?.takeIf { it.isNotBlank() } ?: fileName
        return LorebookFileResult.Read(LorebookFile(name, content, book.entryCount, book.isCardFormat))
    }

    /** The first format that fits. SillyTavern's import converts the first three itself. */
    private fun bookIn(file: JsonObject): Book? {
        val entries = file["entries"]
        return when {
            "lorebookVersion" in file && entries is JsonArray -> Book(entries.size)
            file.text("kind") == "memory" && entries is JsonArray -> Book(entries.size)
            file.text("type") == "risu" && file["data"] is JsonArray -> Book((file["data"] as JsonArray).size)
            file.text("spec") == "lorebook_v3" -> (file["data"] as? JsonObject)?.let(::cardBook)
            entries is JsonArray && entries.isInCardFormat() -> cardBook(file)
            entries is JsonArray -> Book(entries.size)
            entries is JsonObject -> Book(entries.size)
            else -> null
        }
    }

    private fun cardBook(book: JsonObject): Book? =
        (book["entries"] as? JsonArray)?.let { Book(it.size, isCardFormat = true, ownName = book.text("name")) }

    private fun JsonArray.isInCardFormat(): Boolean = (firstOrNull() as? JsonObject)?.get("keys") is JsonArray

    private fun ByteArray.isPng(): Boolean = size >= PNG_START.size && PNG_START.indices.all { this[it] == PNG_START[it] }

    private class Book(val entryCount: Int, val isCardFormat: Boolean = false, val ownName: String? = null)

    private val PNG_START = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
}
