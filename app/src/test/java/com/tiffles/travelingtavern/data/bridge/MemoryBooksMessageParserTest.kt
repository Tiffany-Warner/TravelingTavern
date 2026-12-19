package com.tiffles.travelingtavern.data.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryBooksMessageParserTest {

    @Test
    fun `a memory preview with every field`() {
        val raw = """{"v":1,"type":"memoryPreview","id":3,"title":"The keeper","content":"Mara met the keeper.",""" +
            """"keywords":["lighthouse","keeper"],"titleLocked":false,"scene":{"start":120,"end":160,"count":41,"profile":"Main"},""" +
            """"chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"}}"""

        assertEquals(
            BridgeMessage.MemoryPreview(
                id = 3,
                title = "The keeper",
                content = "Mara met the keeper.",
                keywords = listOf("lighthouse", "keeper"),
                titleLocked = false,
                scene = MemorySceneDto(start = 120, end = 160, count = 41, profile = "Main"),
                chat = MemoryChatDto(characterId = "Mara.png", chatFile = "Mara - 1", name = "Mara")
            ),
            BridgeMessageParser.parse(raw)
        )
    }

    @Test
    fun `missing keywords, lock, scene and name take their defaults, and unknown fields are ignored`() {
        val raw = """{"v":1,"type":"memoryPreview","id":1,"title":"T","content":"C","future":{"x":1},""" +
            """"chat":{"characterId":"Mara.png","chatFile":"Mara - 1"}}"""

        assertEquals(
            BridgeMessage.MemoryPreview(id = 1, title = "T", content = "C", chat = MemoryChatDto("Mara.png", "Mara - 1")),
            BridgeMessageParser.parse(raw)
        )
    }

    @Test
    fun `a locked title and a scene the page could only half read`() {
        val raw = """{"v":1,"type":"memoryPreview","id":2,"title":"Relationship tracker","content":"C","titleLocked":true,"scene":{"profile":"SidePrompt"},""" +
            """"chat":{"characterId":"Mara.png","chatFile":"Mara - 1","name":"Mara"}}"""

        val message = BridgeMessageParser.parse(raw) as BridgeMessage.MemoryPreview

        assertTrue(message.titleLocked)
        assertEquals(MemorySceneDto(profile = "SidePrompt"), message.scene)
    }

    @Test
    fun `a preview without its id, title, content or chat is dropped`() {
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","id":1,"title":"T","content":"C"}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","id":1,"title":"T","content":"C","chat":{"characterId":"Mara.png"}}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","title":"T","content":"C"}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","id":1,"content":"C"}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","id":1,"title":"T"}"""))
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreview","id":"one","title":"T","content":"C"}"""))
    }

    @Test
    fun `closed and the answer`() {
        assertEquals(BridgeMessage.MemoryPreviewClosed(4), BridgeMessageParser.parse("""{"v":1,"type":"memoryPreviewClosed","id":4}"""))
        assertEquals(
            BridgeMessage.MemoryPreviewResult("mb1", ok = false, error = "gone"),
            BridgeMessageParser.parse("""{"v":1,"type":"memoryPreviewResult","requestId":"mb1","ok":false,"error":"gone"}""")
        )
        assertNull(BridgeMessageParser.parse("""{"v":1,"type":"memoryPreviewClosed"}"""))
    }
}
