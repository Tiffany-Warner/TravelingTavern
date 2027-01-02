package com.tiffles.travelingtavern.data.lorebooks

import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFileResult
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookImportFailure
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LorebookFileParserTest {

    private fun parse(content: String) = LorebookFileParser.parse("Secret.json", content.toByteArray())

    private fun fileOf(content: String): LorebookFile = (parse(content) as LorebookFileResult.Read).file

    private fun assertBook(content: String, entries: Int, isCardFormat: Boolean = false, name: String = "Secret.json") {
        val file = fileOf(content)
        assertEquals(content, Triple(entries, isCardFormat, name), Triple(file.entryCount, file.isCardFormat, file.name))
    }

    private fun assertFails(failure: LorebookImportFailure, vararg contents: String) =
        contents.forEach { assertEquals(it, LorebookFileResult.Failed(failure), parse(it)) }

    @Test
    fun `SillyTavern's own lorebook files are read, with entries as an object or a list`() {
        assertBook("""{"entries":{}}""", 0)
        assertBook("""{"entries":{"0":{"key":["a"]},"7":{"key":[]}},"name":"Inside","extensions":{}}""", 2)
        assertBook("""{"entries":[{"key":["a"]}]}""", 1)
        assertBook("""{"entries":[]}""", 0)
    }

    @Test
    fun `lorebook files from other programs that SillyTavern converts are read`() {
        assertBook("""{"lorebookVersion":5,"entries":[{"keys":["a"]},{"keys":["b"]}]}""", 2)
        assertBook("""{"kind":"memory","name":"x","entries":[{"keywords":["a"]}]}""", 1)
        assertBook("""{"type":"risu","ver":1,"data":[{"key":"a"},{"key":"b"},{"key":"c"}]}""", 3)
    }

    @Test
    fun `lorebooks in both card formats are read, with their own name when they have one`() {
        assertBook("""{"spec":"lorebook_v3","data":{"name":"The Coast","entries":[{"keys":["a"]}]}}""", 1, isCardFormat = true, name = "The Coast")
        assertBook("""{"spec":"lorebook_v3","data":{"entries":[]}}""", 0, isCardFormat = true)
        assertBook("""{"name":"Shared","entries":[{"keys":["a"]},{"keys":[]}]}""", 2, isCardFormat = true, name = "Shared")
        listOf("\"\"", "\" \"", "7", "null").forEach { assertBook("""{"name":$it,"entries":[{"keys":[]}]}""", 1, isCardFormat = true) }
    }

    @Test
    fun `a character card isn't a lorebook, even when it has entries in it`() = assertFails(
        LorebookImportFailure.IsCharacter,
        """{"spec":"chara_card_v2","data":{"character_book":{"entries":[]}}}""",
        """{"spec":"chara_card_v3","entries":{}}""",
        """{"first_mes":"","description":"","entries":{}}"""
    )

    @Test
    fun `a picture isn't a lorebook`() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2)
        assertEquals(LorebookFileResult.Failed(LorebookImportFailure.IsPicture), LorebookFileParser.parse("Book.json", png))
    }

    @Test
    fun `any other file isn't a lorebook`() = assertFails(
        LorebookImportFailure.NotALorebook,
        "", "hello", "[]", "{", "7", "null", "{}",
        """{"entries":7}""",
        """{"prompts":[]}""",
        """{"lorebookVersion":5}""",
        """{"type":"risu","data":{}}""",
        """{"spec":"lorebook_v3"}""",
        """{"spec":"lorebook_v3","data":{"entries":{}}}""",
        "[".repeat(100_000)
    )

    @Test
    fun `a byte order mark is accepted, and the content is kept byte for byte`() {
        val content = "\uFEFF{\"entries\":{\"0\":{}}}"
        assertBook(content, 1)
        assertArrayEquals(content.toByteArray(), fileOf(content).content)
        assertFalse("Secret" in fileOf(content).toString())
    }
}
