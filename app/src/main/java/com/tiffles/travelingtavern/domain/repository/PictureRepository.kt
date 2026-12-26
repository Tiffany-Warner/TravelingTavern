package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import kotlinx.coroutines.flow.StateFlow

/** The picture profiles, saved in SillyTavern. */
interface PictureRepository {
    /** Null until SillyTavern first reports them. */
    val settings: StateFlow<PictureSettings?>

    /**
     * Adds [profile], or replaces the one with its id. [key]: a new key for its service, which SillyTavern keeps, also for the
     * chats; empty: the one it has. A key stays saved when saving the profile fails.
     */
    suspend fun save(profile: PictureProfile, key: String = ""): PictureChange

    suspend fun makeDefault(id: String): PictureChange

    suspend fun delete(id: String): PictureChange

    /** The models of [service] that make pictures, by name. */
    suspend fun loadModels(service: PictureService): Result<List<PictureModel>>
}
