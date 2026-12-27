package com.tiffles.travelingtavern.domain.model.characters.draft

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.ExampleChats as ExampleTexts

/** A part of a character the AI can draft. [heading] marks it in the request and in the answer. */
enum class DraftPart(val heading: String) {
    Name("Name"),
    Description("Description"),
    FirstMessage("First message"),
    Scenario("Scenario"),
    ExampleChats("Example chats"),
    OtherGreeting("Other greeting");

    /** A draft of this part is added to what is there; any other takes its place. */
    val isAdded: Boolean get() = this == ExampleChats || this == OtherGreeting

    /** [card] has something in this part. */
    fun isWrittenIn(card: CharacterCard): Boolean = writtenIn(card).isNotEmpty()

    /** What [card] holds in this part, without what is empty: one text, or one per example and greeting. */
    fun writtenIn(card: CharacterCard): List<String> = when (this) {
        Name -> listOf(card.name.trim())
        Description -> listOf(card.description)
        FirstMessage -> listOf(card.firstMessage)
        Scenario -> listOf(card.scenario)
        ExampleChats -> card.exampleChats.filterNot(ExampleTexts::isEmpty)
        OtherGreeting -> card.writtenGreetings.orEmpty()
    }.filter { it.isNotBlank() }

    companion object {
        /** The parts the user can ask for. The name is asked for by itself when there is none. */
        val choices: List<DraftPart> = entries - Name

        /** Asked for until the user says otherwise, when empty. */
        val byDefault: Set<DraftPart> = setOf(Description, FirstMessage, Scenario)
    }
}
