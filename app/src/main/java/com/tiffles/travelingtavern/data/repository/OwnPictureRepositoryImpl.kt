package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeReply
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.failure
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.di.CacheFolder
import com.tiffles.travelingtavern.domain.model.pictures.OwnPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureFailure
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureResult
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureWish
import com.tiffles.travelingtavern.domain.repository.OwnPictureRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/** [OwnPictureRepository] through the JS bridge (`picture-own.js`). The picture comes in pieces; one the user takes is a file in the app's cache. */
@Singleton
class OwnPictureRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    @CacheFolder private val cache: File,
    @ApplicationScope private val scope: CoroutineScope
) : OwnPictureRepository {

    override suspend fun make(id: String, wish: OwnPictureWish): OwnPictureResult {
        try {
            return ask(id, wish)
        } finally {
            // Taken, cancelled or late: the page mustn't go on with it, or keep it.
            scope.launch { client.stopOwnPicture(id) }
        }
    }

    private suspend fun ask(id: String, wish: OwnPictureWish): OwnPictureResult {
        var isSent = false
        val reply = withTimeoutOrNull(LIMIT) {
            // A page that starts again has forgotten the request, so it will never answer it.
            BridgeReply.Answered(
                bridge.messages.sendAndAwait({ client.makeOwnPicture(id, wish).also { isSent = it } }) {
                    it == BridgeMessage.Ready || (it is BridgeMessage.OwnPicture && it.requestId == id)
                }
            )
        } ?: return OwnPictureResult.NotMade(OwnPictureFailure.Unknown(isLate = true))
        val answer = reply.message as? BridgeMessage.OwnPicture
        return when {
            !isSent -> OwnPictureResult.NotMade(OwnPictureFailure.NotBegun)
            answer == null -> OwnPictureResult.NotMade(OwnPictureFailure.Unknown(isLate = false))
            !answer.ok -> OwnPictureResult.NotMade(answer.failure())
            else -> take(id, answer.pieces)?.let { OwnPictureResult.Made(it) } ?: OwnPictureResult.NotMade(OwnPictureFailure.Unknown(isLate = false))
        }
    }

    /** The picture from its [pieces]; null when one is missing. */
    private suspend fun take(id: String, pieces: Int): OwnPicture? {
        val bytes = ByteArrayOutputStream()
        repeat(pieces) { index ->
            val piece = piece(id, index) ?: return null
            withContext(Dispatchers.Default) { bytes.write(Base64.getDecoder().decode(piece)) }
        }
        return OwnPicture(bytes.toByteArray()).takeIf { it.bytes.isNotEmpty() }
    }

    /** Asked for again when it doesn't arrive: the picture has been paid for, and this only reads what the page has. */
    private suspend fun piece(id: String, index: Int): String? {
        repeat(PIECE_TRIES) { client.ownPicturePiece(id, index)?.let { return it } }
        return null
    }

    override suspend fun stop(id: String): Boolean = client.stopOwnPicture(id) != false

    override suspend fun asFile(picture: OwnPicture): String? = withContext(Dispatchers.IO) {
        try {
            val folder = File(cache, FOLDER).apply { mkdirs() }
            // Older ones belong to forms that were saved or left long ago.
            val oldest = System.currentTimeMillis() - KEPT.inWholeMilliseconds
            folder.listFiles()?.filter { it.lastModified() < oldest }?.forEach { it.delete() }
            val file = File(folder, "${UUID.randomUUID()}.jpg")
            file.writeBytes(picture.bytes)
            FILE_SCHEME + file.path
        } catch (e: IOException) {
            Log.w(TAG, "Own picture not written: ${e.javaClass.simpleName}")
            null
        }
    }

    internal companion object {
        private const val TAG = "OwnPicture"
        const val FOLDER = "own-pictures"
        private const val PIECE_TRIES = 3
        private const val FILE_SCHEME = "file://"
        private val KEPT = 1.days

        /** The page's own 15 minutes for full SillyTavern's setup, and a little for what comes before and after. */
        val LIMIT = 17.minutes
    }
}
