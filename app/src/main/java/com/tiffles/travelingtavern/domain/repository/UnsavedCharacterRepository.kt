package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.characters.CreatedCharacter
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter

/**
 * The new character the user was still writing, kept on the phone so that a phone call or Android
 * closing the app doesn't lose it. One at most. It is the app's own data, not a stored card: once the
 * character exists in SillyTavern it is deleted here.
 *
 * [keep] and [delete] return at once and happen in the order they were called, also after the
 * calling screen is gone.
 */
interface UnsavedCharacterRepository {

    /**
     * The kept character, or null when there is none or it is being saved right now ([whileSaving]).
     * One that can't be read is deleted.
     */
    suspend fun read(): NewCharacter?

    /** Keeps [character] with a copy of its picture, in place of the one before; a blank one keeps nothing. */
    fun keep(character: NewCharacter)

    /** Deletes the kept character, unless it is one that is being saved: [whileSaving] decides about that one. */
    fun delete()

    /**
     * Runs [save], which creates [character] in SillyTavern. The character stays kept meanwhile, but
     * [read] doesn't offer it. Afterwards it is deleted when it was created, or offered again when that
     * failed. When only its picture wasn't saved, that file stays until the next [read] or [keep], to be sent
     * again. A newer character kept in the meantime takes its place and is left alone.
     */
    suspend fun whileSaving(character: NewCharacter, save: suspend () -> Result<CreatedCharacter>): Result<CreatedCharacter>
}
