package com.tiffles.travelingtavern.domain.model.lorebooks

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.personas.Persona
import java.text.Normalizer
import java.util.Locale

/**
 * A SillyTavern lorebook (World Info). [name] is its ID. [entryCount] is null if it couldn't
 * be read. [characterIds] are the characters it's tied to (Primary or Additional Lorebook);
 * [primaryCharacterIds] those of them whose Primary Lorebook it is (saved in the card).
 * [personaNames] the personas it's attached to (an empty name = the current persona).
 * Links from single chats are not included (they live inside each chat file). [picture] is
 * its cover, saved in the lorebook file; null for none (or one the app can't read).
 */
data class Lorebook(
    val name: String,
    val entryCount: Int?,
    val isGlobal: Boolean,
    val characterIds: List<String>,
    val personaNames: List<String>,
    val picture: LorebookPicture? = null,
    val primaryCharacterIds: List<String> = emptyList()
) {
    /** Not global and not attached to any character or persona. A chat may still use it. */
    val isUnused: Boolean get() = !isGlobal && characterIds.isEmpty() && personaNames.isEmpty()
}

/**
 * One lorebook entry, limited to what the app shows and edits. [uid] is null for an entry
 * that hasn't been saved yet. [keywords] trigger it; [title] is SillyTavern's "comment".
 */
data class LorebookEntry(
    val uid: Int?,
    val title: String,
    val keywords: List<String>,
    val content: String,
    val enabled: Boolean
)

/** What a lorebook card says about where it's used. */
sealed interface LorebookStatus {
    /** On for every chat. Wins over character links. */
    data object Global : LorebookStatus

    /** Attached to characters: [first] by name, plus [others] more. */
    data class Characters(val first: CharacterSummary, val others: Int) : LorebookStatus

    data object Persona : LorebookStatus
    data object NotActive : LorebookStatus
}

/** A lorebook's cover picture. */
sealed interface LorebookPicture {
    /**
     * A character's own picture, by [characterId] (the avatar file name). Nothing is uploaded, so
     * the cover follows the character's picture. [crop] is the part the user framed (fractions of
     * the picture); null means the automatic crop from the top.
     */
    data class Character(val characterId: String, val crop: PhotoCrop? = null) : LorebookPicture

    /** A photo uploaded from the phone: [path] in SillyTavern's user images, shown from [url]. */
    data class Photo(val path: String, val url: String) : LorebookPicture
}

/**
 * A character a lorebook is tied to. [isPrimary]: it's the character's Primary Lorebook, saved in
 * the card; otherwise one of its Additional Lorebooks, saved in SillyTavern's settings.
 */
data class LorebookTie(val character: CharacterSummary, val isPrimary: Boolean)

/** A lorebook with its attached characters resolved, ready for the list. */
data class LorebookCard(
    val lorebook: Lorebook,
    /** Attached characters that exist in the library, sorted by name. */
    val characters: List<CharacterSummary>,
    /** The cover picture's address; null shows the book tile (no picture, or its character is gone). */
    val coverUrl: String? = null,
    /** The cover is a character portrait: cropped from the top, so the face stays in (unless [coverCrop] is set). */
    val coverIsPortrait: Boolean = false,
    /** The part of a character's picture the user framed for the cover; null for the automatic crop. */
    val coverCrop: PhotoCrop? = null
) {
    /** [characters] with whether each ties it as its Primary or an Additional Lorebook, in the same order. */
    val ties: List<LorebookTie>
        get() = characters.map { LorebookTie(it, isPrimary = it.id in lorebook.primaryCharacterIds) }

    val status: LorebookStatus
        get() = when {
            lorebook.isGlobal -> LorebookStatus.Global
            characters.isNotEmpty() -> LorebookStatus.Characters(characters.first(), characters.size - 1)
            lorebook.personaNames.isNotEmpty() -> LorebookStatus.Persona
            else -> LorebookStatus.NotActive
        }
}

/** The single-select filter chips on the Lorebooks tab. */
sealed interface LorebookFilter {
    data object All : LorebookFilter
    data object Global : LorebookFilter
    data class Character(val characterId: String) : LorebookFilter
    data object Unused : LorebookFilter
}

/**
 * True if two lorebook names would clash: SillyTavern compares them ignoring case and
 * accents (`checkOverwriteExistingData`), and file names on Windows ignore case too.
 */
fun isSameLorebookName(a: String, b: String): Boolean = a.foldForCompare() == b.foldForCompare()

private val COMBINING_MARKS = Regex("\\p{Mn}+")

private fun String.foldForCompare(): String =
    Normalizer.normalize(trim(), Normalizer.Form.NFD).replace(COMBINING_MARKS, "").lowercase(Locale.ROOT)
