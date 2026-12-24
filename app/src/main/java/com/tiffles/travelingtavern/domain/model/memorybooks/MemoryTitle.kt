package com.tiffles.travelingtavern.domain.model.memorybooks

/**
 * A Memory Books entry's title split into Memory Books' own [prefix] ("004 - ", "[ARC 001] - ") and
 * [suffix] (" (STMB SidePrompt)", " [STMB Clip]") around the [text] the user may edit. Memory Books
 * numbers the next memory from the titles, so a save keeps the prefix exactly as it was.
 * [number]: the number in the prefix, or null.
 */
data class MemoryTitle(val prefix: String, val text: String, val suffix: String, val number: Int?) {

    /** The title as saved: Memory Books' parts around [text]. */
    fun withText(text: String): String = prefix + text + suffix

    companion object {
        /** "004 - Title", "[004] - Title", "#4: Title", "(4) Title": a number first, maybe bracketed, then a separator. */
        private val NUMBERED = Regex("""^([\[({]?#?(\d+)[\])}]?\s*(?:[-–—:.|]\s*)?)(.+)$""", RegexOption.DOT_MATCHES_ALL)

        /** "[ARC 001] - Title": a summary's tier and number in brackets. */
        private val SUMMARY = Regex("""^(\[[^\]\d]*(\d+)\]\s*(?:[-–—:.|]\s*)?)(.+)$""", RegexOption.DOT_MATCHES_ALL)

        const val TRACKER_SUFFIX = " (STMB SidePrompt)"
        const val CLIP_SUFFIX = " [STMB Clip]"

        /** Splits [title] the way Memory Books writes titles for [kind]. A title that doesn't match keeps all of it as [text]. */
        fun parse(title: String, kind: MemoryKind): MemoryTitle = when (kind) {
            MemoryKind.Memory -> numbered(title, NUMBERED)
            MemoryKind.Summary -> numbered(title, SUMMARY)
            MemoryKind.Tracker -> suffixed(title, TRACKER_SUFFIX)
            MemoryKind.Clip -> suffixed(title, CLIP_SUFFIX)
        }

        private fun numbered(title: String, pattern: Regex): MemoryTitle {
            val match = pattern.matchEntire(title) ?: return MemoryTitle("", title, "", null)
            val (prefix, number, text) = match.destructured
            return MemoryTitle(prefix = prefix, text = text, suffix = "", number = number.toIntOrNull())
        }

        private fun suffixed(title: String, suffix: String): MemoryTitle =
            if (title.endsWith(suffix)) MemoryTitle("", title.removeSuffix(suffix), suffix, null)
            else MemoryTitle("", title, "", null)
    }
}
