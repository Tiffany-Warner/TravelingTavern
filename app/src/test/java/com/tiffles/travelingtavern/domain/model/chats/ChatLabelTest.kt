package com.tiffles.travelingtavern.domain.model.chats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class ChatLabelTest {

    private val started = LocalDateTime.parse("2026-12-12T14:19:05")

    private fun info(file: String) = chatFileInfo(file, listOf("Mara: the Baker"))

    @Test
    fun `a chat file named by SillyTavern gives the start time and no name of its own`() {
        assertEquals(ChatFileInfo(null, null, started), info("Mara the Baker - 2026-12-12@14h19m05s123ms"))
        assertEquals(ChatFileInfo(null, null, started), info("Mara the Baker - 2026-12-12@14h19m05s123ms imported"))
        assertEquals(ChatFileInfo(null, null, started), info("2026-12-12@14h19m05s123ms"))
        assertEquals(LocalDateTime.parse("2023-06-05T14:19:05"), info("Mara the Baker - 2023-6-5 @14h 19m 05s 123ms").startedAt)
    }

    @Test
    fun `a branch or checkpoint gives its number and the start of its chat`() {
        val branch = info("Mara the Baker - 2026-12-12@14h19m05s123ms - Branch #2")
        assertEquals(ChatFileInfo(null, ChatOffshoot(ChatOffshoot.Kind.Branch, 2), started), branch)
        assertEquals(ChatOffshoot(ChatOffshoot.Kind.Checkpoint, 1), info("Beach trip - Checkpoint #1").offshoot)
    }

    @Test
    fun `a name the user gave the file in SillyTavern is kept, with or without a date`() {
        assertEquals(ChatFileInfo("Beach trip", null, null), info("Beach trip"))
        assertEquals(ChatFileInfo("Beach trip", null, started), info("Beach trip - 2026-12-12@14h19m05s123ms"))
    }

    @Test
    fun `digits that aren't a real date stay part of the name`() {
        val info = info("Plan 2026-13-40@14h19m")
        assertNull(info.startedAt)
        assertEquals("Plan 2026-13-40@14h19m", info.name)
    }
}
