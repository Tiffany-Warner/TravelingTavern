package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [PictureRepository] for tests. [change]: how each change ends. */
class FakePictureRepository(settings: PictureSettings? = PictureSettings()) : PictureRepository {
    override val settings = MutableStateFlow(settings)
    var change = PictureChange.Saved
    var gate: CompletableDeferred<Unit>? = null
    var models: List<PictureModel>? = emptyList()
    val saves = mutableListOf<Pair<PictureProfile, String>>()
    val loads = mutableListOf<PictureService>()

    override suspend fun save(profile: PictureProfile, key: String): PictureChange {
        saves += profile to key
        return end { now ->
            val profiles = if (now.profile(profile.id) == null) now.profiles + profile else now.profiles.map { if (it.id == profile.id) profile else it }
            now.copy(profiles = profiles, defaultId = now.defaultId ?: profile.id, keys = if (key.isEmpty()) now.keys else now.keys + profile.service)
        }
    }

    override suspend fun makeDefault(id: String) = end { it.copy(defaultId = id) }

    override suspend fun delete(id: String) = end { now ->
        now.copy(profiles = now.profiles.filterNot { it.id == id }, defaultId = now.defaultAfterDeleting(id))
    }

    override suspend fun setSelfieSetup(setup: SelfieSetup) = end { it.copy(selfieSetup = setup) }

    override suspend fun setSendsWhenAsked(characterId: String, isOn: Boolean) = end {
        it.copy(sendWhenAsked = if (isOn) it.sendWhenAsked + characterId else it.sendWhenAsked - characterId)
    }

    override suspend fun saveLooks(characterId: String, looks: String) = end {
        it.copy(looks = if (looks.isEmpty()) it.looks - characterId else it.looks + (characterId to looks))
    }

    override suspend fun loadModels(service: PictureService): Result<List<PictureModel>> {
        loads += service
        gate?.await()
        return models?.let { Result.success(it) } ?: Result.failure(IllegalStateException("no answer"))
    }

    private suspend fun end(change: (PictureSettings) -> PictureSettings): PictureChange {
        gate?.await()
        if (this.change == PictureChange.Saved) settings.update { it?.let(change) }
        return this.change
    }
}
