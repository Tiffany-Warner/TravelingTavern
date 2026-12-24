package com.tiffles.travelingtavern.ui.characters.create.draft

import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPart
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterViewModel

/** Draft with AI's taps and edits. */
class DraftEvents(
    val onOpen: () -> Unit = {},
    val onIdeaChange: (String) -> Unit = {},
    val onTick: (DraftPart, Boolean) -> Unit = { _, _ -> },
    val onDraft: () -> Unit = {},
    val onStop: () -> Unit = {},
    /** Back, or the sheet or page is closed. */
    val onBack: () -> Unit = {},
    val onKeep: (index: Int, on: Boolean) -> Unit = { _, _ -> },
    val onUse: () -> Unit = {},
    /** Asks a question over the results, or takes it away (null). */
    val onAsk: (DraftQuestion?) -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onWriteAgain: () -> Unit = {},
    val onOpenApiConnections: () -> Unit = {}
) {
    companion object {
        fun of(viewModel: CreateCharacterViewModel, onOpenApiConnections: () -> Unit): DraftEvents {
            val drafter = viewModel.drafter
            return DraftEvents(
                onOpen = viewModel::openDraft,
                onIdeaChange = drafter::setIdea,
                onTick = drafter::tick,
                onDraft = drafter::draft,
                onStop = drafter::stop,
                onBack = viewModel::back,
                onKeep = drafter::keep,
                onUse = drafter::use,
                onAsk = drafter::ask,
                onDiscard = drafter::discard,
                onWriteAgain = drafter::writeAgain,
                onOpenApiConnections = onOpenApiConnections
            )
        }
    }
}
