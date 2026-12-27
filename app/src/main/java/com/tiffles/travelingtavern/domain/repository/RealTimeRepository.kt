package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.domain.model.characters.RealTimeChange

/** Real time, saved in each character's card by SillyTavern. Nothing here asks the model for anything. */
interface RealTimeRepository {

    /** [characterId]'s setting and what their card says about them, read fresh from the server. */
    suspend fun read(characterId: String): Result<RealTime>

    /** [characterId]'s setting as the open page has it, which is what their replies go by. Without their text. */
    suspend fun current(characterId: String): Result<RealTime>

    /** Turns it [on] or off for [characterId]; everything else in the card stays. */
    suspend fun setOn(characterId: String, on: Boolean): RealTimeChange

    /** Whether [characterId] is told how long the user was away. */
    suspend fun setNoticesAway(characterId: String, on: Boolean): RealTimeChange

    /** Where [characterId] lives: [city]'s time, or the user's own when null. */
    suspend fun setHome(characterId: String, city: City?): RealTimeChange
}
