package com.tiffles.travelingtavern.domain.model.memorybooks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryPromptRulesTest {

    @Test
    fun `a prompt has the reply format when it mentions title, content and keywords`() {
        assertTrue(MemoryPromptRules.mentionsReplyFormat("""Return { "Title": "", "CONTENT": "", "keywords": [] }"""))
        assertFalse(MemoryPromptRules.mentionsReplyFormat("Return a title and content."))
        assertFalse(MemoryPromptRules.mentionsReplyFormat(""))
    }

    @Test
    fun `the first line of a prompt skips empty lines`() {
        assertEquals("You are a careful archivist.", MemoryPromptRules.firstLine("\n   \n  You are a careful archivist.  \nMore"))
        assertEquals("", MemoryPromptRules.firstLine(" \n "))
    }

    @Test
    fun `a built-in prompt without text of its own isn't in the file`() {
        assertFalse(MemoryPrompt("minimal", "Minimal", builtin = true).inFile)
        assertTrue(MemoryPrompt("mine", "Mine", "text").inFile)
    }
}
