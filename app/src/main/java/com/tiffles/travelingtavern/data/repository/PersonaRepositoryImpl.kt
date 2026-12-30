package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeReply
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.bridge.PersonaInput
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.media.PictureEncoder
import com.tiffles.travelingtavern.data.media.PictureShape
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.personas.CreatedPersona
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.domain.model.personas.PersonaChanges
import com.tiffles.travelingtavern.domain.repository.LastingSaves
import com.tiffles.travelingtavern.domain.repository.PersonaException
import com.tiffles.travelingtavern.domain.repository.PersonaFailure
import com.tiffles.travelingtavern.domain.repository.PersonaRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [PersonaRepository] backed by the JS bridge. Each action is tagged with a request ID and
 * waits for the page's answer carrying the same ID (including any wait for the page to
 * load), up to a timeout.
 */
@Singleton
class PersonaRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val holder: WebViewHolder,
    private val pictures: PictureEncoder,
    private val saves: LastingSaves
) : PersonaRepository {

    private val nextRequestId = AtomicLong()

    override val personas: Flow<List<Persona>?> = bridge.personas

    override val pageState: Flow<PageState> = holder.pageState

    override suspend fun refresh() {
        withTimeoutOrNull(REFRESH_TIMEOUT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestPersonas(refreshPictures = true) }) { it is BridgeMessage.Personas || it is BridgeMessage.Error }
        }
    }

    override fun retry() = holder.retry()

    override suspend fun select(avatarId: String, lockToChat: Boolean): Result<Unit> =
        ask { client.selectPersona(it, avatarId, lockToChat) }.toResult()

    override suspend fun details(avatarId: String): Result<Persona> {
        val answer = ask { client.requestPersona(it, avatarId) }
        val persona = (answer as? BridgeMessage.PersonaResult)?.takeIf { it.ok }?.persona
        return if (persona != null) Result.success(persona.toDomain()) else failure(answer)
    }

    override suspend fun create(changes: PersonaChanges): Result<CreatedPersona> = saves.run({ it.isPictureSaved }) {
        val input = changes.toInput().getOrElse { return@run Result.failure(it) }
        val reply = request(WRITE_TIMEOUT) { client.createPersona(it, input) }
        // No answer in time: SillyTavern may still have created it, so a retry could make a second.
        if (reply == BridgeReply.TimedOut) return@run Result.failure(PersonaException(PersonaFailure.MaybeSaved))
        val answer = (reply as BridgeReply.Answered).message
        val created = (answer as? BridgeMessage.PersonaResult)?.takeIf { it.ok }
        val avatarId = created?.avatarId ?: return@run failure(answer)
        Result.success(CreatedPersona(avatarId, created.pictureSaved))
    }

    override suspend fun save(avatarId: String, changes: PersonaChanges): Result<Unit> = saves.run {
        val input = changes.toInput().getOrElse { return@run Result.failure(it) }
        ask(WRITE_TIMEOUT) { client.savePersona(it, avatarId, input) }.toResult()
    }

    override suspend fun delete(avatarId: String): Result<Unit> =
        ask { client.deletePersona(it, avatarId) }.toResult()

    override suspend fun setDefault(avatarId: String, isDefault: Boolean): Result<Unit> =
        ask { client.setDefaultPersona(it, avatarId, isDefault) }.toResult()

    /** The bridge's fields; a picked picture is read and encoded here. */
    private suspend fun PersonaChanges.toInput(): Result<PersonaInput> {
        val picture = pictureUri?.let { uri ->
            pictures.encode(uri, PictureShape.Original) ?: return Result.failure(PersonaException(PersonaFailure.PictureUnreadable))
        }
        return Result.success(PersonaInput(name = name, title = title, description = description, picture = picture))
    }

    /** Sends a tagged request (once the page is ready) and returns its answer, or null if refused or on timeout. */
    private suspend fun ask(
        timeout: Duration = ACTION_TIMEOUT,
        send: suspend (requestId: String) -> Boolean
    ): BridgeMessage? = (request(timeout, send) as? BridgeReply.Answered)?.message

    /**
     * Sends a tagged request (once the page is ready) and tells a refusal apart from no answer in time. A page
     * that never got ready counts as a refusal: nothing was sent.
     */
    private suspend fun request(
        timeout: Duration = ACTION_TIMEOUT,
        send: suspend (requestId: String) -> Boolean
    ): BridgeReply {
        val requestId = "pe${nextRequestId.incrementAndGet()}"
        var sent = false
        val reply = withTimeoutOrNull(timeout) {
            bridge.isReady.first { it }
            BridgeReply.Answered(bridge.messages.sendAndAwait({ send(requestId).also { sent = it } }) { it.requestId() == requestId })
        }
        if (reply == null) Log.w(TAG, "No answer to a persona request within $timeout")
        return reply ?: if (sent) BridgeReply.TimedOut else BridgeReply.Answered(null)
    }

    private fun BridgeMessage.requestId(): String? = when (this) {
        is BridgeMessage.PersonaResult -> requestId
        else -> null
    }

    private fun BridgeMessage?.toResult(): Result<Unit> =
        if (this is BridgeMessage.PersonaResult && ok) Result.success(Unit) else failure(this)

    private fun <T> failure(answer: BridgeMessage?): Result<T> {
        val reason = when ((answer as? BridgeMessage.PersonaResult)?.error) {
            ERROR_NOT_FOUND -> PersonaFailure.NotFound
            else -> PersonaFailure.Failed
        }
        return Result.failure(PersonaException(reason))
    }

    internal companion object {
        private const val TAG = "PersonaRepository"
        private const val ERROR_NOT_FOUND = "notFound"

        val ACTION_TIMEOUT = 20.seconds

        /** Create and save may upload a picture, and then wait until SillyTavern's settings are saved. */
        val WRITE_TIMEOUT = 60.seconds
        val REFRESH_TIMEOUT = 15.seconds
    }
}
