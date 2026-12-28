package com.tiffles.travelingtavern.domain.model.expressions

/**
 * The emotion of the newest reply in the chat [chatFile], as SillyTavern worked it out; null: that chat has just opened and its
 * emotion isn't known yet. [toString] shows nothing of it.
 */
data class ChatEmotion(val chatFile: String, val emotion: Emotion?) {
    override fun toString() = "ChatEmotion"
}

/** How far SillyTavern is with the small model that tells emotions apart, after the app asked it to get that. */
enum class EmotionPreparation {
    /** SillyTavern downloads it, or is about to answer. */
    Running,

    /** SillyTavern answered with an error. */
    Failed,

    /** The connection ended before an answer: the model may be there or not. */
    NoAnswer
}

/** The emotion called [label], which SillyTavern gave [score] (0 to 1). One it isn't sure of, or that has no picture of its own, is neutral. */
fun emotionOf(label: String, score: Double): Emotion =
    Emotion.entries.find { it.label == label.lowercase() }?.takeIf { score >= LEAST_SCORE } ?: Emotion.Neutral

/** Below this, SillyTavern's best guess was mostly wrong in a trial. */
private const val LEAST_SCORE = 0.12
