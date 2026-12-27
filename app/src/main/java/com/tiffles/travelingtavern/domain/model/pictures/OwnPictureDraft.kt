package com.tiffles.travelingtavern.domain.model.pictures

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftNames
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPrompt

/** Has the chat's AI write what one picture of a character shows. */
object OwnPictureDraft {
    /** [DraftNames] explains the marker. */
    const val INSTRUCTIONS =
        "You describe one picture of a character, for a painter who has never seen them. " +
            "Read the description of [CHAR] and write down what the picture shows: only [CHAR], with their hair, eyes, skin, face, build, " +
            "clothes, a pose, and a simple place that suits them. " +
            "Take what the description says. Where it says nothing about clothes or a place, pick something that suits them. " +
            "Answer with one short paragraph in plain words and in English, at most 100 words, without a heading and without the name."

    /** Stands for a character who has no name yet. */
    private const val NAMELESS = "the character"

    /** The request, from [card]'s name and description. */
    fun prompt(card: CharacterCard): DraftPrompt = LooksDraft.promptWith(INSTRUCTIONS, card.copy(name = card.name.ifBlank { NAMELESS }))

    /** What [answer] says the picture shows, as [LooksDraft.read] does it. */
    fun read(answer: String, name: String, cutOff: Boolean): String =
        LooksDraft.read(answer, name.ifBlank { NAMELESS }, cutOff, PictureWish.MAX_DESCRIPTION)
}
