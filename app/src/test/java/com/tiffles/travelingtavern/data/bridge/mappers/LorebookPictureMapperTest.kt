package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LorebookPictureMapperTest {

    private fun stored(json: String): LorebookPicture? =
        LorebookPictureMapper.fromStored(Json.parseToJsonElement(json))

    @Test
    fun `a saved character picture is read with the character's file name`() {
        assertEquals(LorebookPicture.Character("Bob.png"), stored("""{"type":"character","avatar":"Bob.png"}"""))
    }

    @Test
    fun `a character picture with its framing`() {
        assertEquals(
            LorebookPicture.Character("Bob.png", PhotoCrop(0f, 0.1f, 1f, 0.6625f)),
            stored("""{"type":"character","avatar":"Bob.png","crop":{"left":0,"top":0.1,"right":1,"bottom":0.6625}}""")
        )
    }

    @Test
    fun `a malformed framing keeps the character with the automatic crop`() {
        listOf(
            """"crop":"top"""",
            """"crop":{"left":0,"top":0,"right":1}""",
            """"crop":{"left":"0","top":0,"right":1,"bottom":1}""",
            """"crop":{"left":0,"top":0,"right":1.5,"bottom":1}""",
            """"crop":{"left":-0.1,"top":0,"right":1,"bottom":1}""",
            """"crop":{"left":0.6,"top":0,"right":0.4,"bottom":1}""",
            """"crop":{"left":0,"top":0.5,"right":1,"bottom":0.5}"""
        ).forEach { crop ->
            assertEquals(crop, LorebookPicture.Character("Bob.png"), stored("""{"type":"character","avatar":"Bob.png",$crop}"""))
        }
    }

    @Test
    fun `a framed character picture is stored with its crop, and reads back the same`() {
        val picture = LorebookPicture.Character("Bob.png", PhotoCrop(0.25f, 0f, 0.75f, 0.5f))

        val stored = LorebookPictureMapper.toStored(picture)

        assertEquals(
            Json.parseToJsonElement("""{"type":"character","avatar":"Bob.png","crop":{"left":0.25,"top":0.0,"right":0.75,"bottom":0.5}}"""),
            stored
        )
        assertEquals(picture, LorebookPictureMapper.fromStored(stored))
    }

    @Test
    fun `extra fields are ignored`() {
        assertEquals(
            LorebookPicture.Character("Bob.png"),
            stored("""{"type":"character","avatar":"Bob.png","note":"x"}""")
        )
    }

    @Test
    fun `a saved photo is read with its address`() {
        assertEquals(
            LorebookPicture.Photo("user/images/tt-lorebooks/a.jpg", "http://192.0.2.1:8000/user/images/tt-lorebooks/a.jpg"),
            stored("""{"type":"image","path":"user/images/tt-lorebooks/a.jpg","url":"http://192.0.2.1:8000/user/images/tt-lorebooks/a.jpg"}""")
        )
    }

    @Test
    fun `a photo without an address counts as no picture`() {
        listOf(
            """{"type":"image","path":"user/images/other/a.jpg"}""",
            """{"type":"image","path":"user/images/tt-lorebooks/a.jpg","url":""}""",
            """{"type":"image","path":"user/images/tt-lorebooks/a.jpg","url":7}""",
            """{"type":"image","url":"http://192.0.2.1:8000/user/images/tt-lorebooks/a.jpg"}""",
            """{"type":"image","path":"","url":"http://192.0.2.1:8000/x.jpg"}""",
            """{"type":"image","path":"user/images/tt-lorebooks/a.jpg","url":"http://192.0.2.99/other.jpg"}"""
        ).forEach { assertNull(it, stored(it)) }
    }

    @Test
    fun `a lorebook without saved picture data has no picture`() {
        assertNull(LorebookPictureMapper.fromStored(null))
        assertNull(LorebookPictureMapper.fromStored(JsonNull))
    }

    @Test
    fun `damaged picture data counts as no picture`() {
        listOf(
            "\"Bob.png\"",
            "[]",
            "42",
            """{"type":"character"}""",
            """{"type":"character","avatar":""}""",
            """{"type":"character","avatar":"  "}""",
            """{"type":"character","avatar":7}""",
            """{"type":"character","avatar":null}""",
            """{"avatar":"Bob.png"}""",
            """{"type":["character"],"avatar":"Bob.png"}"""
        ).forEach { assertNull(it, stored(it)) }
    }

    @Test
    fun `an unknown kind of picture counts as no picture`() {
        assertNull(stored("""{"type":"banner","avatar":"Bob.png"}"""))
        assertNull(stored("""{"type":"Character","avatar":"Bob.png"}"""))
    }

    @Test
    fun `written as the bridge stores it, and null removes`() {
        val written: JsonElement = LorebookPictureMapper.toStored(LorebookPicture.Character("Bob.png"))

        assertEquals("""{"type":"character","avatar":"Bob.png"}""", written.toString())
        assertEquals(LorebookPicture.Character("Bob.png"), LorebookPictureMapper.fromStored(written))
        assertEquals(JsonNull, LorebookPictureMapper.toStored(null))
    }

    @Test
    fun `a photo is written without its address`() {
        val written = LorebookPictureMapper.toStored(LorebookPicture.Photo("user/images/tt-lorebooks/a.jpg", "http://192.0.2.1:8000/x"))

        assertEquals("""{"type":"image","path":"user/images/tt-lorebooks/a.jpg"}""", written.toString())
    }
}
