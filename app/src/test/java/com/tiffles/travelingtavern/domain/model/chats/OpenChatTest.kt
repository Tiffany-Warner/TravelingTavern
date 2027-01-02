package com.tiffles.travelingtavern.domain.model.chats

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenChatTest {

    private val mine = ChatRef("Bob.png", "Bob - 1")

    @Test
    fun `the same chat doesn't count as another one`() = assertFalse(OpenChat("Bob.png", "Bob - 1").isAnotherThan(mine))

    @Test
    fun `another file, another character or no single character is another chat`() {
        assertTrue(OpenChat("Bob.png", "Bob - 2").isAnotherThan(mine))
        assertTrue(OpenChat("Ivy.png", "Bob - 1").isAnotherThan(mine))
        assertTrue(OpenChat(null, "Bob - 1").isAnotherThan(mine))
    }

    @Test
    fun `having no chat open doesn't count as another chat`() {
        assertFalse(OpenChat("Ivy.png", null).isAnotherThan(mine))
        assertFalse(OpenChat(null, null).isAnotherThan(mine))
    }
}
