package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.galleryPictures
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.media.LoadedPictures
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.pictures.GalleryPicture
import com.tiffles.travelingtavern.domain.model.pictures.GalleryResult
import com.tiffles.travelingtavern.domain.repository.GalleryRepository
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** [GalleryRepository] through the JS bridge (`gallery.js`). */
@Singleton
class GalleryRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val lease: LeaseStateStore,
    private val servers: ServerConfigRepository,
    private val loaded: LoadedPictures
) : GalleryRepository {

    override suspend fun load(characterId: String): GalleryResult {
        val answer = withTimeoutOrNull(LIST_LIMIT) {
            askWhenBack(bridge, lease, { client.requestGallery(it, characterId) }) { message, requestId ->
                message is BridgeMessage.Gallery && message.requestId == requestId
            }
        } as? BridgeMessage.Gallery ?: return GalleryResult.NoAnswer
        return when {
            answer.ok -> servers.observe().first()?.let { GalleryResult.Loaded(answer.galleryPictures(it.baseUrl)) } ?: GalleryResult.Failed
            answer.error == "noAnswer" -> GalleryResult.NoAnswer
            answer.error == "login" -> GalleryResult.LoginRefused
            else -> GalleryResult.Failed
        }
    }

    override suspend fun delete(picture: GalleryPicture): Boolean {
        // The message itself, so that it can't end the wait below, too.
        if (!bridge.isReady.value) withTimeoutOrNull(PAGE_LIMIT) { bridge.messages.first { it == BridgeMessage.Ready } } ?: return false
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(DELETE_LIMIT) {
            bridge.messages.sendAndAwait({ client.deleteFromGallery(requestId, picture.file) }) {
                it == BridgeMessage.Ready || (it is BridgeMessage.GalleryDeleted && it.requestId == requestId)
            }
        } as? BridgeMessage.GalleryDeleted
        val isGone = answer?.ok == true
        if (isGone) loaded.forget(picture.url)
        return isGone
    }

    internal companion object {
        /** SillyTavern may still be starting; then the page's own 20 s. */
        val LIST_LIMIT = 40.seconds

        /** For a SillyTavern page that is still loading. */
        val PAGE_LIMIT = 20.seconds

        /** The page's own 20 s, and the check of the lease before it. */
        val DELETE_LIMIT = 26.seconds
    }
}
