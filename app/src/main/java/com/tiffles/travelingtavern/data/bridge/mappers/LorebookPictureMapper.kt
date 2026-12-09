package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.put

/**
 * A lorebook picture as stored in the lorebook file (`extensions.travelingtavern.picture`):
 * `{ "type": "character", "avatar": "<avatar file>", "crop": { "left", "top", "right", "bottom" } }`
 * (the crop, fractions of the picture, is optional) or
 * `{ "type": "image", "path": "user/images/tt-lorebooks/<file>" }`. For a photo, `bridge.js`
 * adds `url` (its address) only when the path is in the app's own photo folder.
 */
internal object LorebookPictureMapper {

    private const val TYPE = "type"
    private const val AVATAR = "avatar"
    private const val PATH = "path"
    private const val URL = "url"
    private const val CROP = "crop"
    private const val LEFT = "left"
    private const val TOP = "top"
    private const val RIGHT = "right"
    private const val BOTTOM = "bottom"
    private const val TYPE_CHARACTER = "character"
    private const val TYPE_IMAGE = "image"

    /** The stored value as a picture; anything missing, malformed or of an unknown type is none. */
    fun fromStored(stored: JsonElement?): LorebookPicture? {
        val obj = stored as? JsonObject ?: return null
        return when (obj.string(TYPE)) {
            TYPE_CHARACTER -> obj.string(AVATAR)?.takeIf { it.isNotBlank() }?.let { avatar ->
                LorebookPicture.Character(avatar, crop(obj[CROP]))
            }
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
            picture.crop?.let { crop ->
                put(CROP, buildJsonObject {
                    put(LEFT, crop.left)
                    put(TOP, crop.top)
                    put(RIGHT, crop.right)
                    put(BOTTOM, crop.bottom)
                })
            }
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

    /** A stored framing, or null (the automatic crop) for none or anything malformed. */
    private fun crop(stored: JsonElement?): PhotoCrop? {
        val obj = stored as? JsonObject ?: return null
        val values = listOf(LEFT, TOP, RIGHT, BOTTOM).map { key ->
            (obj[key] as? JsonPrimitive)?.takeIf { !it.isString }?.floatOrNull?.takeIf { it in 0f..1f } ?: return null
        }
        val (left, top, right, bottom) = values
        return if (left < right && top < bottom) PhotoCrop(left, top, right, bottom) else null
    }

    private fun JsonObject.string(key: String): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
}
