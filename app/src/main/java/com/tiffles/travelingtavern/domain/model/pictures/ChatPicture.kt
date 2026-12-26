package com.tiffles.travelingtavern.domain.model.pictures

import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure

/** What a picture in the chat shows. The chat's AI describes the first two; the user describes the last. */
enum class PictureKind { Selfie, Scene, Other }

/**
 * A picture the user asks for, made with the picture profile [profileId]. [description] and [isCharacterInIt] only count for
 * [PictureKind.Other]; the character is in the others anyway. [toString] never shows the description.
 */
data class PictureWish(
    val kind: PictureKind,
    val profileId: String,
    val description: String = "",
    val isCharacterInIt: Boolean = true
) {
    override fun toString() = "PictureWish($kind, isCharacterInIt=$isCharacterInIt)"

    companion object {
        /** The longest description, in the units a text field counts (an emoji is two or more). */
        const val MAX_DESCRIPTION = 2000
    }
}

/** How asking for a picture went. Nothing was sent to anybody unless it is [Begun]. */
enum class PictureStart {
    /** It is being made; how that ends shows in the chat. */
    Begun,

    /** Another picture is being made. */
    AlreadyMaking,

    /** Another chat is open. */
    Stale,
    ChatLoading,
    ChatNotLoaded,

    /** A reply is being written or saved. */
    Busy,

    /** No model is connected that could describe the moment. */
    NotConnected,
    MemoryBooksWorking,
    Failed
}

/** The chat's AI didn't describe the moment for the picture whose card is [id], after [tries] tries that failed. */
data class UndescribedMoment(val id: String, val failure: DraftFailure, val tries: Int = 1)

/** What a tap on a picture's card means for the app. */
sealed interface PictureCardTap {
    /** Stop, after the picture service had been asked. */
    data object Stopped : PictureCardTap

    /** Try again, but nothing was begun. */
    data class Refused(val why: PictureStart) : PictureCardTap

    /** Describe it yourself. */
    data object DescribeIt : PictureCardTap
}
