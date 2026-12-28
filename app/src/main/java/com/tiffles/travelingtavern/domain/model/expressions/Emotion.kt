package com.tiffles.travelingtavern.domain.model.expressions

/** The emotions SillyTavern tells apart, in its order, with neutral last. Their pictures are files with these names. */
enum class Emotion {
    Admiration, Amusement, Anger, Annoyance, Approval, Caring, Confusion, Curiosity, Desire, Disappointment, Disapproval, Disgust,
    Embarrassment, Excitement, Fear, Gratitude, Grief, Joy, Love, Nervousness, Optimism, Pride, Realization, Relief, Remorse, Sadness,
    Surprise, Neutral;

    /** As SillyTavern calls it. */
    val label: String = name.lowercase()
}

/**
 * These files by the emotion they are named after, as SillyTavern tells it: the name up to the first `-` or `.`, in any case. The
 * one that counts comes first: the plain name (`joy.png`), then that in another case, then the rest by name (`joy-1.png`). Files
 * with other names are left out. [name]: a file's, without folders.
 */
internal fun <T> List<T>.byEmotion(name: (T) -> String): Map<Emotion, List<T>> =
    groupBy { file -> EMOTIONS[name(file).substringBefore('-').substringBefore('.').lowercase()] }
        .mapNotNull { (emotion, files) -> emotion?.let { it to files.sortedWith(compareBy({ plainness(name(it), emotion) }, name)) } }
        .toMap()

private val EMOTIONS = Emotion.entries.associateBy { it.label }

private fun plainness(file: String, emotion: Emotion): Int {
    val plain = file.substringBeforeLast('.')
    return when {
        plain == emotion.label -> 0
        plain.equals(emotion.label, ignoreCase = true) -> 1
        else -> 2
    }
}
