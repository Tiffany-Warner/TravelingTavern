package com.tiffles.travelingtavern.domain.model.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleChatsTest {

    private fun card(text: String) = CharacterCard(exampleChats = ExampleChats.split(text))
    private fun changed(from: String, to: List<String>) = card(from).copy(exampleChats = to).changesFrom(card(from))[CharacterField.Examples]

    @Test
    fun `no text or only the start line is no example`() {
        listOf("", "  \n", "<START>", "<START>\n<START>\n").forEach { assertEquals(it, emptyList<String>(), ExampleChats.split(it)) }
    }

    @Test
    fun `text without a start line is one example`() {
        assertEquals(listOf("{{user}}: Hi\n{{char}}: Hey"), ExampleChats.split("{{user}}: Hi\n{{char}}: Hey\n"))
    }

    @Test
    fun `it splits at every start line in any case, with text before the first one as an example too`() {
        assertEquals(listOf("zero", "one", "two\nlines", "three"), ExampleChats.split("zero\n<START>\none\n<start>\ntwo\nlines\n<Start>three"))
    }

    @Test
    fun `Windows line breaks split the same way`() {
        assertEquals(listOf("a\nb", "c"), ExampleChats.split("<START>\r\na\r\nb\r\n<START>\r\nc\r\n"))
    }

    @Test
    fun `joined examples read back the same`() {
        val examples = listOf("{{user}}: Hi\n{{char}}: \"Hey\" \\ 🍞", "two")
        assertEquals("<START>\n{{user}}: Hi\n{{char}}: \"Hey\" \\ 🍞\n<START>\ntwo\n", ExampleChats.join(examples))
        assertEquals(examples, ExampleChats.split(ExampleChats.join(examples)))
    }

    @Test
    fun `an untouched text of any shape sends nothing`() {
        listOf("odd text", "<start>\r\na\r\n\r\n<START>b", "x\n<START>\n\n<START>\ny").forEach { text ->
            assertTrue(text, card(text).changesFrom(card(text)).isEmpty())
        }
    }

    @Test
    fun `one edit rewrites the whole field`() {
        assertEquals("<START>\nzero\n<START>\nnew\n", changed("zero\n<start>\none", listOf("zero", "new")))
    }

    @Test
    fun `an untouched new example is dropped, and deleting the last one clears the field`() {
        assertEquals(null, changed("<START>\na", listOf("a", ExampleChats.STARTING_LINES)))
        assertEquals("", changed("<START>\na", emptyList()))
    }

    @Test
    fun `only the starting lines count as empty, one typed word doesn't`() {
        assertTrue(ExampleChats.isEmpty(ExampleChats.STARTING_LINES))
        assertTrue(ExampleChats.isEmpty("{{user}}:\n{{char}}:"))
        assertFalse(ExampleChats.isEmpty("{{user}}: Hi\n{{char}}: "))
    }
}
