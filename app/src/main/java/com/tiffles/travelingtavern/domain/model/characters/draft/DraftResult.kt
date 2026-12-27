package com.tiffles.travelingtavern.domain.model.characters.draft

/** How one request for a draft ended. */
sealed interface DraftResult {
    /** Text came back. [cutOff]: it ended at its length limit. [toString] never shows the text. */
    data class Written(val text: String, val cutOff: Boolean) : DraftResult {
        override fun toString() = "Written(cutOff=$cutOff)"
    }

    data class Failed(val failure: DraftFailure) : DraftResult

    /** Nothing was sent, and the screen already says why (another device is using SillyTavern). */
    data object NotSent : DraftResult
}

/** Whether an answer ended at its length limit. */
object DraftLength {
    /** An answer this close to its limit was cut off, when the service doesn't say how it ended. */
    private const val FULL_SHARE = 0.95

    /** [saysCutOff]: what the service said about it, null when it didn't. */
    fun isCutOff(saysCutOff: Boolean?, tokens: Int?, length: Int): Boolean =
        saysCutOff ?: (tokens != null && length > 0 && tokens >= length * FULL_SHARE)
}
