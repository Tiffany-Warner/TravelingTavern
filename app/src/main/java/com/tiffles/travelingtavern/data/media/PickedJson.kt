package com.tiffles.travelingtavern.data.media

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The JSON object in a picked file's [content], a byte order mark ignored; null when it holds anything else. */
internal fun jsonObjectOf(content: ByteArray): JsonObject? = parse(content) as? JsonObject

private fun parse(content: ByteArray): JsonElement? = try {
    Json.parseToJsonElement(content.decodeToString().removePrefix(BYTE_ORDER_MARK))
} catch (_: SerializationException) {
    null
} catch (_: OutOfMemoryError) {
    // Millions of tiny values: nothing the app imports, and no reason to end it.
    null
} catch (_: StackOverflowError) {
    // Thousands of lists in lists: the same.
    null
}

/** Whether this is a character card, whatever else is in it. */
internal fun JsonObject.isCharacterCard(): Boolean =
    text("spec")?.startsWith("chara_card") == true || ("first_mes" in this && "description" in this)

/** The text under [key]; null for anything else. */
internal fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private const val BYTE_ORDER_MARK = "\uFEFF"
