package com.tiffles.travelingtavern.domain.model.characters.draft

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftPromptTest {

    private fun prompt(card: CharacterCard = CharacterCard(), idea: String = "", vararg parts: DraftPart) =
        DraftPrompt.of(idea, card, parts.toSet()).user

    @Test
    fun `only the ticked parts are asked for, in a fixed order, and empty sections are left out`() {
        assertEquals(
            "Write these parts:\nDescription\nScenario\n\nThe idea:\nA baker.",
            prompt(CharacterCard(name = " "), " A baker. ", DraftPart.Scenario, DraftPart.Description).replace("Name\n", "")
        )
        assertEquals(
            "Write these parts:\nExample chats: two short exchanges\nOther greeting: two, each under its own heading\n\n" +
                "Already written, keep to it:\nName:\nWren",
            prompt(CharacterCard(name = "Wren"), "", DraftPart.OtherGreeting, DraftPart.ExampleChats)
        )
    }

    @Test
    fun `a name is asked for only when the character has none`() {
        assertTrue(prompt(CharacterCard(), "x", DraftPart.Scenario).startsWith("Write these parts:\nName\nScenario\n"))
        assertFalse(prompt(CharacterCard(name = "Wren"), "x", DraftPart.Scenario).startsWith("Write these parts:\nName"))
    }

    @Test
    fun `existing text is sent along, except what is being replaced and the card's notes for people`() {
        val card = CharacterCard(
            name = "Wren", description = "Old text.", firstMessage = "Hello.", personality = "dry", reminder = "Stay calm.",
            startInstructions = "S.", endInstructions = "E.", notes = "secret note", tags = "sometag", madeBy = "maker", version = "v9",
            exampleChats = listOf("{{user}}: Hi\n{{char}}: Yes?"), otherGreetings = listOf("Rain.")
        )
        val text = prompt(card, "", DraftPart.Description, DraftPart.OtherGreeting)
        val written = text.substringAfter("Already written, keep to it:\n")
        assertEquals(
            "Name:\nWren\n\nFirst message:\nHello.\n\nExample chats:\n[USER]: Hi\n[CHAR]: Yes?\n\nOther greeting:\nRain.\n\n" +
                "Personality in short:\ndry\n\nReminder during the chat:\nStay calm.\n\nInstructions at the start:\nS.\n\nInstructions at the end:\nE.",
            written
        )
    }

    @Test
    fun `no placeholder that SillyTavern would fill in is left in the request`() {
        val text = prompt(
            CharacterCard(name = "Wren", scenario = "{{Char}} meets {{ user }}. {{setvar::a::b}} {{{{ <USER> <bot> a lone {{"),
            "{{CHAR}}'s {{random:a,b}}", DraftPart.Description
        )
        assertFalse(text.contains("{{"))
        assertTrue(text.contains("[CHAR] meets [USER]. { {setvar::a::b}} { { { { [USER] [CHAR] a lone { {"))
        assertTrue(text.contains("[CHAR]'s { {random:a,b}}"))
        assertFalse(DraftPrompt.INSTRUCTIONS.contains("{{"))
    }

    @Test
    fun `the markers in an answer become SillyTavern's placeholders, and nothing else changes`() {
        assertEquals(
            "{{char}} waves at {{user}} and {{user}}. [Later] { x }",
            DraftNames.fromMarkers("[CHAR] waves at [USER] and [user]. [Later] { x }")
        )
    }

    @Test
    fun `a draft needs an idea, or another part that already has text`() {
        val described = CharacterCard(description = "A baker.")
        assertFalse(DraftPrompt.hasMaterial(" ", CharacterCard(), setOf(DraftPart.Scenario)))
        assertTrue(DraftPrompt.hasMaterial("x", CharacterCard(), setOf(DraftPart.Scenario)))
        assertTrue(DraftPrompt.hasMaterial("", described, setOf(DraftPart.Scenario)))
        // The only text there is would be replaced, so it isn't sent.
        assertFalse(DraftPrompt.hasMaterial("", described, setOf(DraftPart.Description)))
    }

    @Test
    fun `the texts of a draft never show in toString`() {
        assertFalse(DraftPrompt.of("secret idea", CharacterCard(), setOf(DraftPart.Scenario)).toString().contains("secret"))
        assertFalse(DraftResult.Written("secret", cutOff = false).toString().contains("secret"))
        assertFalse(DraftResult.Failed(DraftFailure(DraftFailureCause.Unknown, "secret")).toString().contains("secret"))
        assertFalse(DraftErrorFacts(words = "secret").toString().contains("secret"))
    }
}
