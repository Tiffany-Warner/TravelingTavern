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
            answer(characterId)
        } ?: return GalleryResult.NoAnswer
        return when {
            answer.ok -> servers.observe().first()?.let { GalleryResult.Loaded(answer.galleryPictures(it.baseUrl)) } ?: GalleryResult.Failed
            answer.error == "noAnswer" -> GalleryResult.NoAnswer
            answer.error == "login" -> GalleryResult.LoginRefused
            else -> GalleryResult.Failed
        }
    }

    /** Null when the page isn't the active one. */
    private suspend fun answer(characterId: String): BridgeMessage.Gallery? {
        while (true) {
            bridge.isReady.first { it }
            val reports = lease.reports.value
            when (val answer = ask(characterId)) {
                is BridgeMessage.Gallery -> return answer
                // Refused right after a return to the app, while the page still makes sure that it is the active one: again once it says so.
                null -> withTimeoutOrNull(REPORT_LIMIT) { lease.reports.first { it != reports } } ?: return null
                else -> Unit
            }
        }
    }

    /** Null when the command wasn't sent. A page that starts again has forgotten the request, so it will never answer it. */
    private suspend fun ask(characterId: String): BridgeMessage? {
        val requestId = UUID.randomUUID().toString()
        return bridge.messages.sendAndAwait({ client.requestGallery(requestId, characterId) }) {
            it == BridgeMessage.Ready || (it is BridgeMessage.Gallery && it.requestId == requestId)
        }
    }

    override suspend fun delete(picture: GalleryPicture): Boolean {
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
        val REPORT_LIMIT = 5.seconds

        /** The page's own 20 s, and the check of the lease before it. */
        val DELETE_LIMIT = 26.seconds
    }
}
