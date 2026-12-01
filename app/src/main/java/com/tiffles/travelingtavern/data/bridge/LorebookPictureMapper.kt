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
 * `{ "type": "character", "avatar": "<avatar file>" }` or
 * `{ "type": "image", "path": "user/images/tt-lorebooks/<file>" }`. For a photo, `bridge.js`
 * adds `url` (its address) only when the path is in the app's own photo folder.
 */
internal object LorebookPictureMapper {

    private const val TYPE = "type"
    private const val AVATAR = "avatar"
    private const val PATH = "path"
    private const val URL = "url"
    private const val TYPE_CHARACTER = "character"
    private const val TYPE_IMAGE = "image"

    /** The stored value as a picture; anything missing, malformed or of an unknown type is none. */
    fun fromStored(stored: JsonElement?): LorebookPicture? {
        val obj = stored as? JsonObject ?: return null
        return when (obj.string(TYPE)) {
            TYPE_CHARACTER -> obj.string(AVATAR)?.takeIf { it.isNotBlank() }?.let(LorebookPicture::Character)
            TYPE_IMAGE -> photo(obj)
            else -> null
        }
    }

    /**
     * [picture] as the bridge's `setLorebookPicture` takes it; null (remove) is JSON null. The
     * bridge refuses a photo there: photos are set with `setLorebookPhoto`, which uploads them.
     */
    fun toStored(picture: LorebookPicture?): JsonElement = when (picture) {
        null -> JsonNull
        is LorebookPicture.Character -> buildJsonObject {
            put(TYPE, TYPE_CHARACTER)
            put(AVATAR, picture.characterId)
        }
        is LorebookPicture.Photo -> buildJsonObject {
            put(TYPE, TYPE_IMAGE)
            put(PATH, picture.path)
        }
    }

    /** A photo only when its address is its own path (as the bridge builds it), never anything else. */
    private fun photo(obj: JsonObject): LorebookPicture.Photo? {
        val path = obj.string(PATH)?.takeIf { it.isNotBlank() } ?: return null
        val url = obj.string(URL)?.takeIf { it.endsWith("/$path") } ?: return null
        return LorebookPicture.Photo(path, url)
    }

    private fun JsonObject.string(key: String): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
}
