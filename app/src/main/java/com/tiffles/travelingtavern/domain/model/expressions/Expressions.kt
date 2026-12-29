package com.tiffles.travelingtavern.domain.model.expressions

/**
 * SillyTavern's picture of a character for one emotion. [url]: the whole address of the one that shows, another one once the file
 * has changed. [paths]: of all files for that emotion, as SillyTavern lists them, the shown one first. [toString] shows nothing of it.
 */
data class ExpressionPicture(val url: String, val paths: List<String>) {
    override fun toString() = "ExpressionPicture"
}

/** What came of reading a character's expression pictures. */
sealed interface ExpressionsResult {
    /** [asksAi]: SillyTavern itself asks the chat's AI for the emotion of a reply. */
    data class Loaded(val pictures: Map<Emotion, ExpressionPicture>, val asksAi: Boolean = false) : ExpressionsResult

    data object NoAnswer : ExpressionsResult
    data object LoginRefused : ExpressionsResult

    /** SillyTavern answered with an error. */
    data object Failed : ExpressionsResult
}

/**
 * Whether a picture was added or removed, and what SillyTavern has [now]; null when that couldn't be read. [lostConnection]: it wasn't
 * added because SillyTavern didn't answer.
 */
data class ExpressionChange(val isDone: Boolean, val now: Map<Emotion, ExpressionPicture>?, val lostConnection: Boolean = false)

/** A picture as it is sent. [type]: the ending of its name. */
class ExpressionFile(val type: String, val content: ByteArray)

/** A picture picked on the phone, or one from a ZIP file. */
sealed interface PickedExpression {
    class Ready(val file: ExpressionFile) : PickedExpression
    data object TooLarge : PickedExpression
    data object Unreadable : PickedExpression
}

/** The pictures with the name of an emotion in the ZIP file at [uri]. [places]: which file in it each one is. */
data class ExpressionZip(val uri: String, val places: Map<Emotion, Int>) {
    override fun toString() = "ExpressionZip(${places.size})"
}

/** What a look inside a ZIP file came to. */
sealed interface ZipLook {
    data class Found(val zip: ExpressionZip) : ZipLook

    /** No picture in it has the name of an emotion. */
    data object None : ZipLook
    data object TooLarge : ZipLook
    data object Unreadable : ZipLook
}
