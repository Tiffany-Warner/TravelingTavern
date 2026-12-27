package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** [PictureRepository] through the JS bridge (`picture-services.js`). */
@Singleton
class PictureRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient
) : PictureRepository {

    override val settings: StateFlow<PictureSettings?> = bridge.pictureSettings

    override suspend fun save(profile: PictureProfile, key: String): PictureChange =
        change { client.savePictureProfile(it, profile, key) }

    override suspend fun makeDefault(id: String): PictureChange = change { client.setDefaultPictureProfile(it, id) }

    override suspend fun delete(id: String): PictureChange {
        val now = settings.value ?: return PictureChange.Failed
        return change { client.deletePictureProfile(it, id, defaultId = now.defaultAfterDeleting(id)) }
    }

    override suspend fun setSelfieSetup(setup: SelfieSetup): PictureChange = change { client.setSelfieSetup(it, setup) }

    override suspend fun setSendsWhenAsked(characterId: String, isOn: Boolean): PictureChange =
        change { client.setSendsPicturesWhenAsked(it, characterId, isOn) }

    override suspend fun saveLooks(characterId: String, looks: String): PictureChange =
        change { client.savePictureLooks(it, characterId, looks) }

    override suspend fun loadModels(service: PictureService): Result<List<PictureModel>> {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(LIST_LIMIT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestPictureModels(requestId, service) }) {
                it is BridgeMessage.PictureModels && it.requestId == requestId
            }
        } as? BridgeMessage.PictureModels
        return if (answer?.ok == true) Result.success(answer.toDomain()) else Result.failure(IOException("No models"))
    }

    private suspend fun change(send: suspend (requestId: String) -> Boolean): PictureChange {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(SAVE_LIMIT) {
            // A page that starts again has forgotten the request, so it will never answer it.
            bridge.messages.sendAndAwait({ send(requestId) }) {
                it == BridgeMessage.Ready || (it is BridgeMessage.PictureSettingsResult && it.requestId == requestId)
            }
        } as? BridgeMessage.PictureSettingsResult
        return when {
            answer?.ok == true -> PictureChange.Saved
            answer?.error == "newer" -> PictureChange.Newer
            else -> PictureChange.Failed
        }
    }

    internal companion object {
        /** The page first writes the key, then saves the settings, 30 s each at most, perhaps after another save of 30 s. */
        val SAVE_LIMIT = 95.seconds

        /** SillyTavern may still be starting; then the page's own 20 s. */
        val LIST_LIMIT = 40.seconds
    }
}
