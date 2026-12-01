package com.tiffles.travelingtavern.data.bridge

import com.tiffles.travelingtavern.domain.model.LorebookPicture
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
    fun `a character picture`() {
        assertEquals(LorebookPicture.Character("Bob.png"), stored("""{"type":"character","avatar":"Bob.png"}"""))
    }

    @Test
    fun `extra fields are ignored`() {
        assertEquals(
            LorebookPicture.Character("Bob.png"),
            stored("""{"type":"character","avatar":"Bob.png","note":"x"}""")
        )
    }

    @Test
    fun `missing is none`() {
        assertNull(LorebookPictureMapper.fromStored(null))
        assertNull(LorebookPictureMapper.fromStored(JsonNull))
    }

    @Test
    fun `malformed is none`() {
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
    fun `an unknown type is none`() {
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
}
