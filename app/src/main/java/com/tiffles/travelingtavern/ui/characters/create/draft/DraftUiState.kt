package com.tiffles.travelingtavern.ui.characters.create.draft

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPart
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPrompt
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftedText
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import kotlin.time.ComparableTimeMark

/** Where Draft with AI is. */
sealed interface DraftStep {

    /** The sheet with the idea and the parts to write. [failure]: why the last request brought nothing. */
    data class Asking(val failure: DraftFailure? = null) : DraftStep

    /**
     * One request is on its way since [since]. [takingLong]: long enough to say that it can take
     * minutes. [over] is the result of an earlier one, which stays until a new one is there.
     */
    data class Writing(val since: ComparableTimeMark, val takingLong: Boolean = false, val over: Result? = null) : DraftStep

    /**
     * Something came back. [cutOff]: its end is missing. [failure]: why writing it again brought nothing.
     * Its texts are the only copy.
     */
    sealed interface Result : DraftStep {
        val cutOff: Boolean
        val failure: DraftFailure?

        fun withFailure(failure: DraftFailure?): Result
    }

    /** The parts that came, to choose from: [kept] are the places in [texts] of those turned on. */
    data class Choosing(
        val texts: List<DraftedText>,
        val missing: List<DraftPart> = emptyList(),
        override val cutOff: Boolean = false,
        val kept: Set<Int> = texts.indices.toSet(),
        override val failure: DraftFailure? = null
    ) : Result {
        val keptTexts: List<DraftedText> get() = texts.filterIndexed { index, _ -> index in kept }

        override fun withFailure(failure: DraftFailure?) = copy(failure = failure)
    }

    /** An answer that can't be split into parts. */
    data class Raw(val text: String, override val cutOff: Boolean = false, override val failure: DraftFailure? = null) : Result {
        override fun withFailure(failure: DraftFailure?) = copy(failure = failure)
    }
}

/** A question over a [DraftStep.Result]. */
enum class DraftQuestion { Discard, WriteAgain }

/**
 * Draft with AI on the character form. [step] is null while it is closed. [idea] and [ticked] stay for as
 * long as the form does. [counts]: tokens of the drafted texts, by text.
 */
data class DraftUiState(
    val step: DraftStep? = null,
    val idea: String = "",
    val ticked: Set<DraftPart> = DraftPart.byDefault,
    val blocker: DraftBlocker? = null,
    val question: DraftQuestion? = null,
    val counts: Map<String, Int> = emptyMap()
) {
    /** The result on show, also while it is being written again. */
    val result: DraftStep.Result? get() = step as? DraftStep.Result ?: (step as? DraftStep.Writing)?.over

    /** The parts to ask for, for a form that holds [card]. */
    fun askedOf(card: CharacterCard): Set<DraftPart> = ticked intersect choicesFor(card).toSet()

    fun canDraft(card: CharacterCard): Boolean =
        blocker == null && askedOf(card).let { it.isNotEmpty() && DraftPrompt.hasMaterial(idea, card, it) }

    companion object {
        /** The parts offered for [card]. Greetings the app can't read can't be added to either. */
        fun choicesFor(card: CharacterCard): List<DraftPart> =
            DraftPart.choices.filter { it != DraftPart.OtherGreeting || card.otherGreetings != null }
    }
}
