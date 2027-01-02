package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExpressionMapperTest {

    private val server = "http://192.0.2.1:8000"

    private fun pictures(vararg paths: String) =
        BridgeMessage.Expressions("r", ok = true, files = paths.map { BridgeMessage.Expressions.Item(it) }).toDomain(server)

    @Test
    fun `when an emotion has several files, the one named exactly after it shows, and all are known for deleting`() {
        val now = pictures(
            "/characters/Ivy/joy-1.png?t=1", "/characters/Ivy/JOY.webp?t=2", "/characters/Ivy/joy.alt.png?t=3", "/characters/Ivy/joy.png?t=4",
            "/characters/Ivy/Anger-2.png?t=5", "/characters/Ivy/anger-1.png?t=6"
        )
        assertEquals(setOf(Emotion.Joy, Emotion.Anger), now.keys)
        assertEquals("$server/characters/Ivy/joy.png?t=4", now.getValue(Emotion.Joy).url)
        assertEquals(
            listOf("joy.png?t=4", "JOY.webp?t=2", "joy-1.png?t=1", "joy.alt.png?t=3").map { "/characters/Ivy/$it" },
            now.getValue(Emotion.Joy).paths
        )
        assertEquals(2, now.getValue(Emotion.Anger).paths.size)
    }

    @Test
    fun `files that aren't named after an emotion, and files outside the character's folder, are left out`() {
        assertEquals(
            emptyMap<Emotion, Any>(),
            pictures("/characters/Ivy/background.png", "/characters/Ivy/joyful.png", "https://example.com/joy.png", "/user/images/joy.png", "/characters/joy.png", "")
        )
    }

    @Test
    fun `special characters in a folder name are encoded in the address, for both versions of SillyTavern`() {
        fun url(path: String) = expressionUrl(server, path)
        // 1.19.1 lists the name as it was asked for, 1.20.1 the folder on the disk.
        assertEquals("$server/characters/A%20%23%20B%20%2525%20C%20/joy.webp?t=7".replace("%20/", "/"), url("/characters/A # B % C ?/joy.webp?t=7"))
        assertEquals("$server/characters/A%20%23%20B%20%2525%20C/joy.webp?t=7", url("/characters/A %23 B % C/joy.webp?t=7"))
        assertEquals("$server/characters/Zo%C3%AB%20%C3%85ngstr%C3%B6m/joy.png", url("/characters/Zoë Ångström/joy.png"))
        assertEquals("$server/characters/Dr.%20J/joy.png", url("/characters/Dr. J./joy.png"))
        assertEquals("$server/characters/Ivy/night/joy.png", url("/characters/Ivy/night/joy.png"))
        assertNull(url("/characters/../joy.png"))
    }
}
