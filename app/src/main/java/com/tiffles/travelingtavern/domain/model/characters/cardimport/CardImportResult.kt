package com.tiffles.travelingtavern.domain.model.characters.cardimport

/** What importing a character card came to. */
sealed interface CardImportResult {

    /** SillyTavern added [characterId] (its avatar file name). */
    data class Imported(val characterId: String) : CardImportResult

    /**
     * Nothing was sent yet: the card brings expression pictures for a character called [name], and SillyTavern has some under
     * that name already, which they would replace. Null when the app couldn't look into the file, so that this may be so.
     */
    data class ReplacesExpressions(val name: String?) : CardImportResult

    data class Failed(val failure: CardImportFailure) : CardImportResult
}

/** Why a card wasn't imported. Nothing was added, except perhaps with [MaybeAdded]. */
enum class CardImportFailure {
    /** The file's extension isn't one SillyTavern reads. */
    WrongType,

    /** Larger than [CardFileRules.MAX_BYTES]. */
    TooBig,

    /** The phone couldn't open or finish reading the file. */
    Unreadable,

    /** A reply is being written; SillyTavern doesn't import meanwhile. */
    ReplyRunning,

    /** SillyTavern found no character in the file. */
    NoCharacter,

    /** No answer, or it was never sent, and there is no new character. */
    NothingAdded,

    /** No answer, and it can't be told whether the character was added, or which one it is. */
    MaybeAdded
}
