package com.tiffles.travelingtavern.data.presets

import com.tiffles.travelingtavern.domain.model.presets.PresetFile
import com.tiffles.travelingtavern.domain.model.presets.PresetFileResult
import com.tiffles.travelingtavern.domain.model.presets.PresetImportFailure
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PresetFileParserTest {

    private fun parse(content: String) = PresetFileParser.parse("Secret.json", content.toByteArray())

    private fun fileOf(content: String): PresetFile = (parse(content) as PresetFileResult.Read).file

    private fun assertFails(failure: PresetImportFailure, vararg contents: String) =
        contents.forEach { assertEquals(it, PresetFileResult.Failed(failure), parse(it)) }

    @Test
    fun `current and older chat completion presets are recognized`() {
        listOf(
            """{"prompts":[]}""",
            """{"prompt_order":[]}""",
            """{"main_prompt":""}""",
            """{"jailbreak_prompt":"x"}""",
            """{"openai_max_context":4095,"temperature":1}""",
            // Also when it has a name, or looks a little like something else.
            """{"name":"Mine","content":"x","prompts":[]}""",
            """{"prompts":[],"temp":1,"rep_pen":1,"instruct":{}}""",
            """{"spec":7,"prompts":[]}"""
        ).forEach { assertEquals(it, 0, fileOf(it).rules.rules.size) }
    }

    @Test
    fun `a character card is recognized as one, even when it also looks like a preset`() = assertFails(
        PresetImportFailure.IsCharacter,
        """{"spec":"chara_card_v2","data":{}}""",
        """{"spec":"chara_card_v3","prompts":[]}""",
        """{"name":"Wren","description":"","first_mes":""}"""
    )

    @Test
    fun `a preset for Text Completion is recognized as one`() = assertFails(
        PresetImportFailure.ForTextCompletion,
        """{"temp":1,"rep_pen":1.1}""",
        """{"input_sequence":"","name":"x"}""",
        """{"story_string":""}""",
        """{"name":"x","content":"y"}""",
        """{"instruct":{}}""", """{"context":{}}""", """{"sysprompt":{}}""", """{"preset":{}}""", """{"reasoning":{}}"""
    )

    @Test
    fun `any other file isn't a preset`() = assertFails(
        PresetImportFailure.NotAPreset,
        "", "   ", "[]", "null", "12", "\"text\"", "{", "{}", "\u0089PNG", """{"entries":{}}""",
        """{"prompts":{}}""", """{"temperature":1}""", """{"openai_max_context":1}""", """{"temp":1}""", """{"instruct":"x"}""",
        "[".repeat(20_000)
    )

    @Test
    fun `the file's content is kept byte for byte, and its name isn't logged`() {
        val text = "\uFEFF{\"prompts\": [ ],\n\"odd\":{\"a\":1}}"
        val file = fileOf(text)
        assertArrayEquals(text.toByteArray(), file.content)
        assertEquals("Secret.json", file.fileName)
        assertFalse("Secret" in file.toString())
    }

    @Test
    fun `only text rules that are turned on in the file count`() {
        val rules = fileOf("""{"prompts":[],"extensions":{"regex_scripts":[{"scriptName":"a"},{"disabled":true},{"disabled":false},7]}}""").rules
        assertEquals(2 to 1, rules.rules.size to rules.offInFile)
        listOf("null", "7", "[]", """{"regex_scripts":{}}""").forEach {
            assertEquals(it, 0, fileOf("""{"prompts":[],"extensions":$it}""").rules.rules.size)
        }
    }
}
