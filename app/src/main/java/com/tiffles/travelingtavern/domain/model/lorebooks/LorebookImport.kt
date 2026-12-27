package com.tiffles.travelingtavern.domain.model.lorebooks

import com.tiffles.travelingtavern.domain.model.SavedNames

/** The largest lorebook file the app takes. */
const val MAX_LOREBOOK_BYTES = 10L * 1024 * 1024

/**
 * A lorebook the user picked, read and checked: its [content] as it is in the file, with [entryCount] entries.
 * [name]: its own, or the file's. [isCardFormat]: written like a character card's lorebook, which SillyTavern's import
 * can't read, so the page converts it first.
 */
class LorebookFile(val name: String, val content: ByteArray, val entryCount: Int, val isCardFormat: Boolean) {
    override fun toString() = "LorebookFile(${content.size} bytes, $entryCount entries, isCardFormat=$isCardFormat)"
}

/** What reading a picked file came to. */
sealed interface LorebookFileResult {
    data class Read(val file: LorebookFile) : LorebookFileResult
    data class Failed(val failure: LorebookImportFailure) : LorebookFileResult
}

/** What adding a lorebook came to. */
sealed interface LorebookAdd {
    /** It is there with all its entries, under the [name] SillyTavern saved. */
    data class Added(val name: String) : LorebookAdd {
        override fun toString() = "Added"
    }

    data class Failed(val failure: LorebookImportFailure) : LorebookAdd

    /** The session lease refused it, and says why itself. */
    data object Refused : LorebookAdd
}

/** Why a lorebook wasn't imported. Nothing was added, except perhaps with [MaybeAdded]. */
enum class LorebookImportFailure {
    IsCharacter,
    IsPicture,
    NotALorebook,

    /** Larger than [MAX_LOREBOOK_BYTES]. */
    TooBig,

    /** The phone couldn't open or finish reading the file. */
    Unreadable,

    /** SillyTavern didn't save it, or not all of it. */
    NotAdded,

    /** No answer, and there is no such lorebook. */
    NothingAdded,

    /** No answer, and it can't be told whether it was added. */
    MaybeAdded
}

/** The [name] to suggest for an imported lorebook. [taken]: the lorebook that has the name it would have got, if any. */
data class SuggestedLorebookName(val name: String, val taken: String?) {
    companion object {
        /**
         * For a lorebook called [name], without the ending of a lorebook file, or [fallback] when nothing usable is
         * left; with " (2)", " (3)" … when one of [existing] has it.
         */
        fun of(name: String, existing: List<String>, fallback: String): SuggestedLorebookName {
            val base = SavedNames.limit(SavedNames.clean(name.trim().replace(FILE_ENDING, "")).ifEmpty { fallback }).trim()
            val taken = existing.firstOrNull { isSameLorebookName(it, base) }
            return SuggestedLorebookName(SavedNames.free(base) { new -> existing.any { isSameLorebookName(it, new) } }, taken)
        }

        private val FILE_ENDING = Regex("\\.(json|lorebook)$", RegexOption.IGNORE_CASE)
    }
}
