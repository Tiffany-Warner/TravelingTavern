package com.tiffles.travelingtavern.domain.model.characters

/** The new character [id] (its avatar file name). [isPictureSaved] is false when it is there without the picture picked for it. */
data class CreatedCharacter(val id: String, val isPictureSaved: Boolean = true)
