package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.repository.UnsavedCharacterRepository

/** In-memory [UnsavedCharacterRepository] for tests; like the real one, a blank character keeps nothing. */
class FakeUnsavedCharacterRepository : UnsavedCharacterRepository {
    var kept: NewCharacter? = null
    var writes = 0

    override suspend fun read(): NewCharacter? = kept

    override fun keep(character: NewCharacter) {
        writes++
        kept = character.takeUnless { it.isBlank }
    }

    override fun delete() {
        kept = null
    }
}
