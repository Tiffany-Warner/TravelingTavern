package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.characters.CreatedCharacter
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.repository.UnsavedCharacterRepository

/** In-memory [UnsavedCharacterRepository] for tests; like the real one, a blank character keeps nothing. */
class FakeUnsavedCharacterRepository : UnsavedCharacterRepository {
    var kept: NewCharacter? = null
    var writes = 0
    private var saving = false

    override suspend fun read(): NewCharacter? = kept.takeUnless { saving }

    override fun keep(character: NewCharacter) {
        if (character.isBlank) return delete()
        writes++
        saving = false
        kept = character
    }

    override fun delete() {
        if (!saving) kept = null
    }

    override suspend fun whileSaving(character: NewCharacter, save: suspend () -> Result<CreatedCharacter>): Result<CreatedCharacter> {
        kept = character
        saving = true
        return save().also {
            if (saving) {
                saving = false
                if (it.isSuccess) kept = null
            }
        }
    }
}
