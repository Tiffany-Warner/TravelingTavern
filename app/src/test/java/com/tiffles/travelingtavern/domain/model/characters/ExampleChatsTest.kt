package com.tiffles.travelingtavern.domain.model.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleChatsTest {

    private fun card(text: String) = CharacterCard(exampleChats = ExampleChats.split(text))
    private fun changed(from: String, to: List<String>) = card(from).copy(exampleChats = to).changesFrom(card(from))[CharacterField.Examples]

    @Test
    fun `an empty text, or only start lines, gives no examples`() {
        listOf("", "  \n", "<START>", "<START>\n<START>\n").forEach { assertEquals(it, emptyList<String>(), ExampleChats.split(it)) }
    }

    @Test
    fun `text without a start line is one example`() {
        assertEquals(listOf("{{user}}: Hi\n{{char}}: Hey"), ExampleChats.split("{{user}}: Hi\n{{char}}: Hey\n"))
    }

    @Test
    fun `examples are split at every start line, and text before the first one is an example too`() {
        assertEquals(listOf("zero", "one", "two\nlines", "three"), ExampleChats.split("zero\n<START>\none\n<start>\ntwo\nlines\n<Start>three"))
    }

    @Test
    fun `Windows line breaks are read like ordinary ones`() {
        assertEquals(listOf("a\nb", "c"), ExampleChats.split("<START>\r\na\r\nb\r\n<START>\r\nc\r\n"))
    }

    @Test
    fun `examples that were joined into one text are read back the same`() {
        val examples = listOf("{{user}}: Hi\n{{char}}: \"Hey\" \\ 🍞", "two")
        assertEquals("<START>\n{{user}}: Hi\n{{char}}: \"Hey\" \\ 🍞\n<START>\ntwo\n", ExampleChats.join(examples))
        assertEquals(examples, ExampleChats.split(ExampleChats.join(examples)))
    }

    @Test
    fun `an example text that wasn't edited isn't saved, however it is written`() {
        listOf("odd text", "<start>\r\na\r\n\r\n<START>b", "x\n<START>\n\n<START>\ny").forEach { text ->
            assertTrue(text, card(text).changesFrom(card(text)).isEmpty())
        }
    }

    @Test
    fun `editing one example saves the whole field in the usual form`() {
        assertEquals("<START>\nzero\n<START>\nnew\n", changed("zero\n<start>\none", listOf("zero", "new")))
    }

    @Test
    fun `a new example left untouched isn't saved, and deleting the last one clears the field`() {
        assertEquals(null, changed("<START>\na", listOf("a", ExampleChats.STARTING_LINES)))
        assertEquals("", changed("<START>\na", emptyList()))
    }

    @Test
    fun `an example with only the two names counts as empty, with one typed word it doesn't`() {
        assertTrue(ExampleChats.isEmpty(ExampleChats.STARTING_LINES))
        assertTrue(ExampleChats.isEmpty("{{user}}:\n{{char}}:"))
        assertFalse(ExampleChats.isEmpty("{{user}}: Hi\n{{char}}: "))
    }
}
