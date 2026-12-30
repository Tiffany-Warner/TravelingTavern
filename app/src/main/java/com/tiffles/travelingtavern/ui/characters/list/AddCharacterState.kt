package com.tiffles.travelingtavern.ui.characters.list

import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportFailure

/** What the sheet over Characters shows. */
sealed interface AddCharacterStep {
    /** Make a new one, or import a card. */
    data object Choosing : AddCharacterStep
    data object Importing : AddCharacterStep
    /** The card at [uri] would replace expression pictures that SillyTavern has for a character called [name]; null: nobody can tell. */
    data class ReplacesExpressions(val uri: String, val name: String?) : AddCharacterStep {
        override fun toString() = "ReplacesExpressions"
    }

    data class ImportFailed(val failure: CardImportFailure) : AddCharacterStep
}

/** The + on Characters. [step] is null while its sheet is closed. [canImport] is false while a reply is written. */
data class AddCharacterState(val step: AddCharacterStep? = null, val canImport: Boolean = true)

/** What the sheet can do. */
data class AddCharacterEvents(
    val onMakeNew: () -> Unit = {},
    val onChooseFile: () -> Unit = {},
    val onImportAnyway: () -> Unit = {},
    val onCancelImport: () -> Unit = {},
    val onDismiss: () -> Unit = {}
)
