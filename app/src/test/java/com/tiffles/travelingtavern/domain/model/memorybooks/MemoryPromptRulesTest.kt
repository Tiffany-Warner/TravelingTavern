package com.tiffles.travelingtavern.domain.model.memorybooks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryPromptRulesTest {

    @Test
    fun `the reply format counts when title, content and keywords are all mentioned, in any case`() {
        assertTrue(MemoryPromptRules.mentionsReplyFormat("""Return { "Title": "", "CONTENT": "", "keywords": [] }"""))
        assertFalse(MemoryPromptRules.mentionsReplyFormat("Return a title and content."))
        assertFalse(MemoryPromptRules.mentionsReplyFormat(""))
    }

    @Test
    fun `the first line skips empty lines and spaces`() {
        assertEquals("You are a careful archivist.", MemoryPromptRules.firstLine("\n   \n  You are a careful archivist.  \nMore"))
        assertEquals("", MemoryPromptRules.firstLine(" \n "))
    }

    @Test
    fun `a prompt without text isn't in the file`() {
        assertFalse(MemoryPrompt("minimal", "Minimal", builtin = true).inFile)
        assertTrue(MemoryPrompt("mine", "Mine", "text").inFile)
    }
}
