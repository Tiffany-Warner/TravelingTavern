package com.tiffles.travelingtavern.domain.model.characters.draft

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard

/** What Draft with AI sends: the instructions and the user's part. [toString] never shows the text. */
data class DraftPrompt(val system: String, val user: String) {
    override fun toString() = "DraftPrompt"

    companion object {
        /** What the AI is told before every draft. The headings are [DraftPart.heading]s; [DraftNames] explains the markers. */
        const val INSTRUCTIONS =
            "You help write characters for roleplay. Write only the parts asked for, each under its heading. " +
                "Write [CHAR] for the character's name and [USER] for the person they talk to. " +
                "Be specific: a few telling details beat a list of adjectives. Give them a want, a flaw and a way of speaking. " +
                "In the first message, set the scene, let [CHAR] speak, and end with something [USER] can answer. " +
                "Never write what [USER] says, does or feels, except [USER]'s lines in example chats. " +
                "Start each part with a line that holds only its heading, spelled exactly like this: " +
                "## Name, ## Description, ## First message, ## Scenario, ## Example chats, ## Other greeting. " +
                "In example chats, start each exchange with a line <START> and write lines as \"[USER]: …\" and \"[CHAR]: …\". " +
                "Write nothing before the first heading and nothing after the last part."

        /** The request for [parts] from the user's [idea] and what [card] already holds. */
        fun of(idea: String, card: CharacterCard, parts: Set<DraftPart>): DraftPrompt {
            val sections = listOf(
                "Write these parts:" to askedParts(card, parts).joinToString("\n", transform = ::request),
                "The idea:" to idea.trim(),
                "Already written, keep to it:" to alreadyWritten(card, parts).joinToString("\n\n") { (label, text) -> "$label:\n${text.trim()}" }
            )
            val user = sections.filter { (_, text) -> text.isNotEmpty() }.joinToString("\n\n") { (title, text) -> "$title\n$text" }
            return DraftPrompt(system = INSTRUCTIONS, user = DraftNames.toMarkers(user))
        }

        /** [parts] in order, with the name when [card] has none. */
        fun askedParts(card: CharacterCard, parts: Set<DraftPart>): List<DraftPart> =
            DraftPart.entries.filter { if (it == DraftPart.Name) !it.isWrittenIn(card) else it in parts }

        /** There is something to write from: an idea, or a part of [card] that would go along. */
        fun hasMaterial(idea: String, card: CharacterCard, parts: Set<DraftPart>): Boolean =
            idea.isNotBlank() || alreadyWritten(card, parts).isNotEmpty()

        private fun request(part: DraftPart): String = when (part) {
            DraftPart.ExampleChats -> "${part.heading}: two short exchanges"
            DraftPart.OtherGreeting -> "${part.heading}: two, each under its own heading"
            else -> part.heading
        }

        /**
         * What the new parts have to fit, by name: everything the character's AI is sent, except the
         * [parts] about to be replaced. Notes, tags, who made it and its version are for people only.
         */
        private fun alreadyWritten(card: CharacterCard, parts: Set<DraftPart>): List<Pair<String, String>> {
            val drafted = DraftPart.entries.filter { it.isAdded || it !in parts }
                .flatMap { part -> part.writtenIn(card).map { part.heading to it } }
            val others = listOf(
                "Personality in short" to card.personality,
                "Reminder during the chat" to card.reminder,
                "Instructions at the start" to card.startInstructions,
                "Instructions at the end" to card.endInstructions
            )
            return drafted + others.filter { (_, text) -> text.isNotBlank() }
        }
    }
}
