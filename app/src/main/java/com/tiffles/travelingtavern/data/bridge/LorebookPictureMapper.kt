package com.tiffles.travelingtavern.data.bridge

import com.tiffles.travelingtavern.domain.model.LorebookPicture
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * A lorebook picture as stored in the lorebook file (`extensions.travelingtavern.picture`):
 * `{ "type": "character", "avatar": "<avatar file>" }`.
 */
internal object LorebookPictureMapper {

    private const val TYPE = "type"
    private const val AVATAR = "avatar"
    private const val TYPE_CHARACTER = "character"

    /** The stored value as a picture; anything missing, malformed or of an unknown type is none. */
    fun fromStored(stored: JsonElement?): LorebookPicture? {
        val obj = stored as? JsonObject ?: return null
        return when (obj.string(TYPE)) {
            TYPE_CHARACTER -> obj.string(AVATAR)?.takeIf { it.isNotBlank() }?.let(LorebookPicture::Character)
            else -> null
        }
    }

    /** [picture] as the bridge's `setLorebookPicture` takes it; null (remove) is JSON null. */
    fun toStored(picture: LorebookPicture?): JsonElement = when (picture) {
        null -> JsonNull
        is LorebookPicture.Character -> buildJsonObject {
            put(TYPE, TYPE_CHARACTER)
            put(AVATAR, picture.characterId)
        }
    }

    private fun JsonObject.string(key: String): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
}
