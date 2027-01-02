package com.tiffles.travelingtavern.domain.model.characters.draft

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftAnswerTest {

    private val all = DraftPart.entries

    private fun read(answer: String, asked: Collection<DraftPart> = all, cutOff: Boolean = false) = DraftAnswer.read(answer, asked, cutOff)

    private fun texts(answer: String, asked: Collection<DraftPart> = all) = (read(answer, asked) as DraftAnswer.Parts).texts.map { it.part to it.text }

    @Test
    fun `an answer is split into its parts, with the placeholders for names put back`() {
        val answer = "Sure!\n\n## Name\nWren\n\n## Description\n[CHAR] bakes.\n\nAt night.\n\n## First message\nHi [USER].\n## Scenario\nA shop.\r\n" +
            "## Example chats\n<START>\n[USER]: Open?\n[CHAR]: Yes.\n<START>\n[USER]: Bye.\n[CHAR]: Bye.\n## Other greeting\nRain.\n## Other greeting\nSnow."
        val parts = read(answer) as DraftAnswer.Parts
        assertEquals(
            listOf(
                DraftPart.Name to "Wren",
                DraftPart.Description to "{{char}} bakes.\n\nAt night.",
                DraftPart.FirstMessage to "Hi {{user}}.",
                DraftPart.Scenario to "A shop.",
                DraftPart.ExampleChats to "<START>\n{{user}}: Open?\n{{char}}: Yes.\n<START>\n{{user}}: Bye.\n{{char}}: Bye.",
                DraftPart.OtherGreeting to "Rain.",
                DraftPart.OtherGreeting to "Snow."
            ),
            parts.texts.map { it.part to it.text }
        )
        assertEquals(emptyList<DraftPart>(), parts.missing)
    }

    @Test
    fun `the parts show in the form's order, whatever their order in the answer`() {
        assertEquals(listOf(DraftPart.Description to "D", DraftPart.Scenario to "S"), texts("## Scenario\nS\n## Description\nD"))
    }

    @Test
    fun `a heading is recognized in any style when its line holds only the part's name`() {
        listOf("**Description:**", "DESCRIPTION", "### Description ###", "== description ==", "  **Description**: ", "Description:").forEach {
            assertEquals(it, listOf(DraftPart.Description to "D"), texts("$it\nD"))
        }
        listOf("## Example chat", "Other greetings", "## Other greeting 2").forEach {
            assertEquals(it, 1, texts("$it\n[USER]: x").size)
        }
        assertEquals(
            listOf(DraftPart.Description to "The description fits.\nScenario: none, they say.\nName your price."),
            texts("## Description\nThe description fits.\nScenario: none, they say.\nName your price.")
        )
    }

    @Test
    fun `when a part comes twice, the first one with text is used`() {
        assertEquals(listOf(DraftPart.Scenario to "One"), texts("## Scenario\n\n## Scenario\nOne\n## Scenario\nTwo"))
    }

    @Test
    fun `a heading the app doesn't know stays in the text above it`() {
        assertEquals(listOf(DraftPart.Description to "D\n## Looks\nTall."), texts("## Description\nD\n## Looks\nTall."))
    }

    @Test
    fun `a part that wasn't asked for is dropped, and one that didn't come is listed as missing`() {
        val parts = read("## Description\nD\n## Scenario\nS\n## First message\n ", listOf(DraftPart.Description, DraftPart.FirstMessage, DraftPart.Name))
            as DraftAnswer.Parts
        assertEquals(listOf(DraftPart.Description), parts.texts.map { it.part })
        assertEquals(listOf(DraftPart.FirstMessage), parts.missing)
    }

    @Test
    fun `an answer without headings is taken as the one part that was asked for`() {
        assertEquals(listOf(DraftPart.Scenario to "A shop at {{char}}'s."), texts("A shop at [CHAR]'s.", listOf(DraftPart.Scenario)))
        assertEquals(listOf(DraftPart.Scenario to "A shop."), texts("A shop.", listOf(DraftPart.Name, DraftPart.Scenario)))
    }

    @Test
    fun `an answer without headings to several parts is kept as one text`() {
        assertEquals(DraftAnswer.Unsplit("{{char}} bakes."), read("[CHAR] bakes."))
        // It is something else than what was asked for, but it was paid for.
        assertEquals(DraftAnswer.Unsplit("## Description\nD"), read("## Description\nD", listOf(DraftPart.Scenario)))
    }

    @Test
    fun `the AI's thinking is removed from the answer`() {
        assertEquals(listOf(DraftPart.Scenario to "S"), texts("<think>\n## Scenario\nno\n</think>\n## Scenario\nS"))
        assertEquals(listOf(DraftPart.Scenario to "S"), texts("no start\n</think>\n## Scenario\nS"))
        assertEquals(DraftAnswer.Empty(onlyThinking = true), read("<think>hmm</think>\n "))
        assertEquals(DraftAnswer.Empty(onlyThinking = true), read("<think>hmm, and no room"))
    }

    @Test
    fun `an answer without any text counts as empty`() = assertEquals(DraftAnswer.Empty(onlyThinking = false), read(" \n"))

    @Test
    fun `when the answer was cut off, the last part in it is marked as cut off`() {
        val parts = read("## Scenario\nS\n## Description\nD and th", listOf(DraftPart.Description, DraftPart.FirstMessage, DraftPart.Scenario), cutOff = true)
            as DraftAnswer.Parts
        assertEquals(listOf(DraftPart.Description to true, DraftPart.Scenario to false), parts.texts.map { it.part to it.isCutOff })
        assertEquals(listOf(DraftPart.FirstMessage), parts.missing)
    }

    @Test
    fun `a name is cleaned to one line, and a placeholder isn't accepted as a name`() {
        assertEquals(listOf(DraftPart.Name to "Wren Hale", DraftPart.Scenario to "S"), texts("## Name\n**\"Wren Hale\"**\nIt means bird.\n## Scenario\nS", listOf(DraftPart.Name, DraftPart.Scenario)))
        assertEquals(listOf(DraftPart.Scenario), texts("## Name\n[CHAR]\n## Scenario\nS").map { it.first })
    }

    @Test
    fun `when text follows the name without a heading, the whole answer is kept as one text`() {
        val answer = "## Name\nWren\n\nShe bakes at night.\n## Scenario\nS"
        assertEquals(DraftAnswer.Unsplit(answer), read(answer, listOf(DraftPart.Name, DraftPart.Description, DraftPart.Scenario)))
    }

    @Test
    fun `drafted texts replace what is in the form or are added to it, depending on the part`() {
        val card = CharacterCard(name = "Mine", description = "Old", exampleChats = listOf("One"), otherGreetings = listOf("Rain."))
        val drafts = listOf(
            DraftedText(DraftPart.Name, "Theirs"), DraftedText(DraftPart.Description, "New"),
            DraftedText(DraftPart.ExampleChats, "<START>\nTwo\n<START>\nThree"), DraftedText(DraftPart.OtherGreeting, "Snow.")
        )
        val used = drafts.fold(card) { now, draft -> draft.putInto(now) }
        assertEquals(CharacterCard(name = "Mine", description = "New", exampleChats = listOf("One", "Two", "Three"), otherGreetings = listOf("Rain.", "Snow.")), used)
        assertEquals(listOf(false, true, false, false), drafts.map { it.replacesIn(card) })
        assertEquals("Theirs", drafts.first().putInto(CharacterCard()).name)
    }

    @Test
    fun `an answer close to the length limit counts as cut off when the service doesn't say`() {
        assertTrue(DraftLength.isCutOff(saysCutOff = null, tokens = 2850, length = 3000))
        assertFalse(DraftLength.isCutOff(saysCutOff = null, tokens = 2820, length = 3000))
        assertFalse(DraftLength.isCutOff(saysCutOff = null, tokens = null, length = 3000))
        assertFalse(DraftLength.isCutOff(saysCutOff = false, tokens = 3000, length = 3000))
        assertTrue(DraftLength.isCutOff(saysCutOff = true, tokens = null, length = 3000))
    }
}
