package com.tiffles.travelingtavern.domain.model.pictures

import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.chats.ChatRef

/** What a picture in the chat shows. The chat's AI describes the first two; the user describes the last. */
enum class PictureKind { Selfie, Scene, Other }

/**
 * What a selfie shows, when the user wrote or checked it. [looks] and [position] are for this one selfie; a [position] of null
 * is the one in the user's settings. [isOwn]: the user wrote it without the chat's AI. [toString] never shows the texts.
 */
data class SelfieDetails(val outfit: String, val scene: String, val looks: String = "", val position: String? = null, val isOwn: Boolean = false) {
    override fun toString() = "SelfieDetails(isOwn=$isOwn)"

    companion object {
        const val MAX_OUTFIT = 500
        const val MAX_LOOKS = 1000
        const val MAX_POSITION = 1000
    }
}

/**
 * A picture the user asks for, made with the picture profile [profileId]. [description], [isCharacterInIt] and [isAskedFor]
 * only count for [PictureKind.Other]; the character is in the others anyway. [isAskedFor]: the user asked the character for it
 * in the chat, so the chat's AI reads what it shows. [selfie]: what a selfie shows; null: the chat's AI says it. [toString]
 * never shows the description.
 */
data class PictureWish(
    val kind: PictureKind,
    val profileId: String,
    val description: String = "",
    val isCharacterInIt: Boolean = true,
    val isAskedFor: Boolean = false,
    val selfie: SelfieDetails? = null
) {
    override fun toString() = "PictureWish($kind, isCharacterInIt=$isCharacterInIt)"

    companion object {
        /** The longest description, in the units a text field counts (an emoji is two or more). */
        const val MAX_DESCRIPTION = 2000

        /** The longest text about a picture that is there: a selfie's outfit and scene together. */
        const val MAX_SHOWN = 2600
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

    /** The message has as many pictures as it can. */
    Full,
    Failed
}

/**
 * The AI didn't describe the moment for the picture whose card is [id], after [tries] tries that failed. [failure] is null when
 * the connection profile that was to do it isn't there anymore.
 */
data class UndescribedMoment(val id: String, val failure: DraftFailure?, val tries: Int = 1)

/**
 * What the chat's AI wrote for a picture in [chat], for the user to check before it is made with profile [profileId]. For
 * another picture than a selfie, [scene] is all of it. [toString] never shows the texts.
 */
data class MomentToCheck(
    val id: String,
    val chat: ChatRef,
    val profileId: String,
    val isSelfie: Boolean,
    val outfit: String,
    val scene: String
) {
    override fun toString() = "MomentToCheck(isSelfie=$isSelfie)"
}

/** What a tap on a picture's card, or on the button under a reply, means for the app. */
sealed interface PictureCardTap {
    /** Stop, after the picture service had been asked. */
    data object Stopped : PictureCardTap

    /** Try again, but nothing was begun. */
    data class Refused(val why: PictureStart) : PictureCardTap

    /** Describe it yourself. */
    data class DescribeIt(val isAskedFor: Boolean, val isCharacterInIt: Boolean) : PictureCardTap

    /** Change it, on the card of a picture that wasn't made. */
    data class ChangeIt(val picture: PictureToChange.Failed) : PictureCardTap

    /** Make selfie or Make picture, which the user sets up themselves. */
    data class SetUp(val chat: ChatRef, val isSelfie: Boolean) : PictureCardTap
}
