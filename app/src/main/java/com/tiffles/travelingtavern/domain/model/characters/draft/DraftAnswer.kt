package com.tiffles.travelingtavern.domain.model.characters.draft

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.ExampleChats

/** One part the AI wrote. [isCutOff]: its end is missing, the answer stopped in it. */
data class DraftedText(val part: DraftPart, val text: String, val isCutOff: Boolean = false) {

    /** It takes the place of something in [card]. A name never does, see [putInto]. */
    fun replacesIn(card: CharacterCard): Boolean = part != DraftPart.Name && !part.isAdded && part.isWrittenIn(card)

    /** [card] with this in it: greetings and examples after those there are, a name only where there is none. */
    fun putInto(card: CharacterCard): CharacterCard = when (part) {
        DraftPart.Name -> if (part.isWrittenIn(card)) card else card.copy(name = text)
        DraftPart.Description -> card.copy(description = text)
        DraftPart.FirstMessage -> card.copy(firstMessage = text)
        DraftPart.Scenario -> card.copy(scenario = text)
        DraftPart.ExampleChats -> card.copy(exampleChats = card.exampleChats + ExampleChats.split(text))
        DraftPart.OtherGreeting -> card.copy(otherGreetings = card.otherGreetings?.plus(text))
    }
}

/** What the AI's answer holds. */
sealed interface DraftAnswer {
    /** The asked [texts], in the form's order; [missing] were asked for and didn't come. */
    data class Parts(val texts: List<DraftedText>, val missing: List<DraftPart>) : DraftAnswer

    /** It can't be told which part is which. */
    data class Unsplit(val text: String) : DraftAnswer

    /** No text; [onlyThinking]: the AI thought and wrote nothing after it. */
    data class Empty(val onlyThinking: Boolean) : DraftAnswer

    companion object {
        private const val THINKING_START = "<think>"
        private const val THINKING_END = "</think>"

        /** A line with nothing but a part's name, with or without `#`, `*`, `=` or a colon around it. */
        private val heading = Regex(
            """^[\s#*=:]*(name|description|first message|scenario|example chats?|other greetings?(?:\s+\d+)?)[\s#*=:]*$""",
            RegexOption.IGNORE_CASE
        )

        /**
         * Reads [answer] to a request for [asked]. Text before the first heading is dropped, and so is a
         * part nobody asked for. [cutOff]: the answer stopped at its length limit, so in its last part.
         */
        fun read(answer: String, asked: Collection<DraftPart>, cutOff: Boolean): DraftAnswer {
            val text = withoutThinking(answer.replace("\r\n", "\n")).trim()
            if (text.isEmpty()) return Empty(onlyThinking = answer.isNotBlank())
            val sections = sectionsIn(text).filter { it.hasText }
            val texts = sections
                .filterIndexed { index, section ->
                    section.part in asked &&
                        (section.part == DraftPart.OtherGreeting || sections.indexOfFirst { it.part == section.part } == index)
                }
                .map { DraftedText(it.part, DraftNames.fromMarkers(it.text), isCutOff = cutOff && it === sections.last()) }
                .sortedBy { it.part }
            val wanted = asked.filter { it != DraftPart.Name }
            val missing = wanted.filter { part -> texts.none { it.part == part } }.sorted()
            return when {
                // What stands under the name may be a missing part whose heading was forgotten: nothing is dropped then.
                missing.isNotEmpty() && sections.any { it.hasMoreThanName } -> Unsplit(DraftNames.fromMarkers(text))
                texts.isNotEmpty() -> Parts(texts, missing)
                wanted.size == 1 && sections.isEmpty() ->
                    Parts(listOf(DraftedText(wanted.single(), DraftNames.fromMarkers(text), isCutOff = cutOff)), missing = emptyList())
                else -> Unsplit(DraftNames.fromMarkers(text))
            }
        }

        /** Thinking that came in the text itself. Its start can be missing, and its end when the room ran out. */
        internal fun withoutThinking(text: String): String {
            val end = text.lastIndexOf(THINKING_END, ignoreCase = true)
            return when {
                end >= 0 -> text.substring(end + THINKING_END.length)
                text.trimStart().startsWith(THINKING_START, ignoreCase = true) -> ""
                else -> text
            }
        }

        private class Section(val part: DraftPart, lines: List<String>) {
            val hasMoreThanName = part == DraftPart.Name && lines.count { it.isNotBlank() } > 1
            val text: String = lines.joinToString("\n").trim().let { if (part == DraftPart.Name) nameIn(it) else it }
            val hasText: Boolean = if (part == DraftPart.ExampleChats) ExampleChats.split(text).isNotEmpty() else text.isNotEmpty()
        }

        private fun sectionsIn(text: String): List<Section> {
            val lines = text.lines()
            val starts = lines.indices.filter { heading.matches(lines[it]) }
            return starts.mapIndexed { i, start ->
                Section(partNamed(lines[start]), lines.subList(start + 1, starts.getOrElse(i + 1) { lines.size }))
            }
        }

        private fun partNamed(line: String): DraftPart {
            val name = heading.matchEntire(line)!!.groupValues[1].lowercase()
            return when {
                name.startsWith("example") -> DraftPart.ExampleChats
                name.startsWith("other") -> DraftPart.OtherGreeting
                else -> DraftPart.entries.first { it.heading.equals(name, ignoreCase = true) }
            }
        }

        /** The name alone, from its first line. The marker for it is no name. */
        private fun nameIn(text: String): String {
            val name = text.lineSequence().first().trim { it.isWhitespace() || it in "*#\"“”" }
            return if (DraftNames.fromMarkers(name).contains("{{")) "" else name
        }
    }
}
