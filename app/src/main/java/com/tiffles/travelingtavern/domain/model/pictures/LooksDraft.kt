package com.tiffles.travelingtavern.domain.model.pictures

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftAnswer
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftNames
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPrompt

/** Has the chat's AI write what never changes about how a character looks. */
object LooksDraft {
    /** [DraftNames] explains the marker. */
    const val INSTRUCTIONS =
        "You write short notes on how a character looks, for a painter who has never seen them. " +
            "Read the description of [CHAR] and write down only what never changes: hair, eyes, skin, face, glasses, " +
            "height, build, and marks like scars or freckles. " +
            "Leave out clothes, mood, personality and the place. Take only what the description says, and don't make anything up. " +
            "Answer with one short paragraph in plain words and in English, at most 60 words, without a heading and without the name."

    private val sentenceEnd = Regex("""[.!?…]["”')]*(?=\s|$)""")

    /** The request, from [card]'s name and description. */
    fun prompt(card: CharacterCard): DraftPrompt = DraftPrompt(
        system = INSTRUCTIONS,
        user = DraftNames.toMarkers("The character's name: ${card.name.trim()}\n\nThe description:\n${card.description.trim()}")
    )

    /**
     * What [answer] says about the character called [name], at most [PictureSettings.MAX_LOOKS] characters and always ending with a
     * whole sentence when something had to go. [cutOff]: its end is missing. Empty when nothing is left.
     */
    fun read(answer: String, name: String, cutOff: Boolean): String {
        val text = DraftNames.fromMarkers(DraftAnswer.withoutThinking(answer)).replace("{{char}}", name).trim()
        if (!cutOff && text.length <= PictureSettings.MAX_LOOKS) return text
        val room = text.take(PictureSettings.MAX_LOOKS)
        return sentenceEnd.findAll(room).lastOrNull()?.let { room.take(it.range.last + 1) }.orEmpty()
    }
}
