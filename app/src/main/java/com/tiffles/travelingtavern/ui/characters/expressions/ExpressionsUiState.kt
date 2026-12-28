package com.tiffles.travelingtavern.ui.characters.expressions

import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.EmotionPreparation
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionZip
import com.tiffles.travelingtavern.ui.components.PicturesProblem

/**
 * [name]: the character's, empty while it isn't known. [pictures]: null until they were read once. [reads]: how often that worked.
 * [adding]: the emotion whose picture is on its way; the others wait. [crop]: the picture to frame first. [preparation]: how far
 * SillyTavern is with telling emotions apart; null: nothing to say. [asksAi]: SillyTavern itself asks the chat's AI for emotions.
 */
data class ExpressionsUiState(
    val name: String = "",
    val pictures: Map<Emotion, ExpressionPicture>? = null,
    val reads: Int = 0,
    val problem: PicturesProblem? = null,
    val adding: Emotion? = null,
    val sheet: ExpressionSheet? = null,
    val removal: ExpressionRemoval? = null,
    val crop: String? = null,
    val preparation: EmotionPreparation? = null,
    val asksAi: Boolean = false
) {
    /** Something is sent, or about to be: a list read meanwhile would change what the user was told. */
    val isChanging: Boolean
        get() = adding != null || removal?.isWorking == true || (sheet as? ExpressionSheet.Zip)?.isRunning == true
}

/** The red dialog for [emotion]. */
data class ExpressionRemoval(val emotion: Emotion, val isWorking: Boolean = false)

/** What the one sheet of the page shows. */
sealed interface ExpressionSheet {

    /** Where to take a picture for [emotion] from. */
    data class Sources(val emotion: Emotion) : ExpressionSheet

    /** The picture for [emotion], larger. */
    data class Large(val emotion: Emotion, val isMoving: Boolean = false) : ExpressionSheet

    /** Pictures from a ZIP file. */
    sealed interface Zip : ExpressionSheet {
        val isRunning: Boolean get() = false
    }

    /** The phone looks inside the file; nothing is sent. */
    data object ZipLooking : Zip

    data class ZipFailed(val reason: ZipProblem) : Zip

    /** The pictures of [zip]: those [added] so far, and those that can't be ([unusable]). [hasRun]: adding them has ended early. */
    data class ZipOpen(
        val zip: ExpressionZip,
        val added: Set<Emotion> = emptySet(),
        val unusable: Set<Emotion> = emptySet(),
        val hasRun: Boolean = false,
        override val isRunning: Boolean = false,
        val number: Int = 0
    ) : Zip {
        val total: Int get() = zip.places.size
        val rest: Set<Emotion> get() = zip.places.keys - added - unusable
    }
}

enum class ZipProblem { NoEmotions, TooLarge, Unreadable }

/** One-time notices. */
enum class ExpressionEvent { NotAdded, NotRemoved, TooLarge }
