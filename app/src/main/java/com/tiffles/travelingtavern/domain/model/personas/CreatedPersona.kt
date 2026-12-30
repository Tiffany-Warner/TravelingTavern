package com.tiffles.travelingtavern.domain.model.personas

/** The new persona [avatarId]. [isPictureSaved] is false when it is there without the picture picked for it. */
data class CreatedPersona(val avatarId: String, val isPictureSaved: Boolean = true)
