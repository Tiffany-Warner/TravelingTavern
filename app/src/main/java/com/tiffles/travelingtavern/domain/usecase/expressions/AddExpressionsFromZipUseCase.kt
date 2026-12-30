package com.tiffles.travelingtavern.domain.usecase.expressions

import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionZip
import com.tiffles.travelingtavern.domain.model.expressions.PickedExpression
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.PickedExpressionRepository
import javax.inject.Inject

/**
 * How adding pictures from a ZIP file ended. [added]: those SillyTavern has now. [unusable]: a picture that can't be added, however
 * often it is tried. [isReadable]: false when the file can't be opened any more. [lostConnection]: it ended because SillyTavern didn't
 * answer.
 */
data class ZipRun(
    val added: Set<Emotion>,
    val unusable: Emotion? = null,
    val isReadable: Boolean = true,
    val lostConnection: Boolean = false
)

/** Adds the pictures of a ZIP file one after another. The first that fails ends it; what was added stays. */
class AddExpressionsFromZipUseCase @Inject constructor(
    private val expressions: ExpressionRepository,
    private val picked: PickedExpressionRepository
) {
    /**
     * [wanted]: the emotions to add. [mayReplace]: those the user knows to be replaced. [onAdding] is called before each, and
     * [onChange] with what SillyTavern has after each.
     */
    suspend operator fun invoke(
        characterId: String,
        zip: ExpressionZip,
        wanted: Set<Emotion>,
        mayReplace: Set<Emotion>,
        onAdding: () -> Unit,
        onChange: (Emotion?, Map<Emotion, ExpressionPicture>?) -> Unit
    ): ZipRun {
        val added = mutableSetOf<Emotion>()
        var unusable: Emotion? = null
        var lostConnection = false
        val isReadable = picked.eachIn(zip, wanted) { emotion, picture ->
            onAdding()
            if (picture !is PickedExpression.Ready) {
                unusable = emotion
                return@eachIn false
            }
            val change = expressions.add(characterId, emotion, picture.file, mayReplace = emotion in mayReplace)
            if (change.isDone) added += emotion
            lostConnection = change.lostConnection
            onChange(emotion.takeIf { change.isDone }, change.now)
            change.isDone
        }
        return ZipRun(added, unusable, isReadable, lostConnection)
    }
}
