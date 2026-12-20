package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.bridge.mappers.toPage
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.domain.model.memorybooks.CreatedProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileRef
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [MemoryBooksSettingsRepository] backed by the JS bridge (`memory-books.js`): every read and change
 * answers with Memory Books' settings and profiles read again from the page.
 */
@Singleton
class MemoryBooksSettingsRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient
) : MemoryBooksSettingsRepository {

    private val nextRequestId = AtomicLong()
    private val _latest = MutableStateFlow<MemoryBooksSetup?>(null)
    override val latest: StateFlow<MemoryBooksSetup?> = _latest.asStateFlow()

    override suspend fun setup(): Result<MemoryBooksSetup> =
        exchange("Memory Books settings read") { client.requestMemoryBooksSettings(it) }.map { it.toDomain() }

    override suspend fun set(change: MemoryBooksSettingChange): Result<MemoryBooksSetup> {
        val (name, value) = change.toPage()
        return exchange("Memory Books setting") { client.setMemoryBooksSetting(it, name, value) }.map { it.toDomain() }
    }

    override suspend fun saveProfile(profile: ProfileRef, fields: ProfileFields, makeDefault: Boolean): Result<MemoryBooksSetup> =
        exchange("Memory Books profile save") {
            client.saveMemoryBooksProfile(it, profile.index, profile.key, fields.toPage(), makeDefault)
        }.map { it.toDomain() }

    override suspend fun createProfile(source: ProfileRef, fields: ProfileFields, makeDefault: Boolean): Result<CreatedProfile> =
        exchange("Memory Books new profile") {
            client.createMemoryBooksProfile(it, source.index, source.key, fields.toPage(), makeDefault)
        }.mapCatching { answer ->
            val index = answer.created ?: throw MemoryBooksException(MemoryBooksFailure.Failed)
            CreatedProfile(answer.toDomain(), index)
        }

    override suspend fun makeDefault(profile: ProfileRef): Result<MemoryBooksSetup> =
        exchange("Memory Books default profile") { client.setDefaultMemoryBooksProfile(it, profile.index, profile.key) }.map { it.toDomain() }

    override suspend fun deleteProfile(profile: ProfileRef): Result<MemoryBooksSetup> =
        exchange("Memory Books profile delete") { client.deleteMemoryBooksProfile(it, profile.index, profile.key) }.map { it.toDomain() }

    override suspend fun prompts(): Result<List<MemoryPrompt>> {
        val requestId = "mbp${nextRequestId.incrementAndGet()}"
        val reply = awaitReply({ client.requestMemoryPrompts(requestId) }) {
            it is BridgeMessage.MemoryPrompts && it.requestId == requestId
        } as? BridgeMessage.MemoryPrompts
        return if (reply?.ok == true) {
            Result.success(reply.prompts.map { it.toDomain() })
        } else {
            Log.w(TAG, "Memory prompts read ${if (reply == null) "got no answer" else "failed"}")
            Result.failure(MemoryBooksException(MemoryBooksFailure.Failed))
        }
    }

    /** Sends one settings command and waits for its `memoryBooksSettings` answer. */
    private suspend fun exchange(
        what: String,
        send: suspend (requestId: String) -> Boolean
    ): Result<BridgeMessage.MemoryBooksSettings> {
        val requestId = "mbs${nextRequestId.incrementAndGet()}"
        val reply = awaitReply({ send(requestId) }) {
            it is BridgeMessage.MemoryBooksSettings && it.requestId == requestId
        } as? BridgeMessage.MemoryBooksSettings
        return when {
            reply?.ok == true -> Result.success(reply).also { _latest.value = reply.toDomain() }
            reply?.error == ERROR_GONE -> Result.failure(MemoryBooksException(MemoryBooksFailure.Gone))
            else -> {
                Log.w(TAG, "$what failed: ${reply?.error ?: "no answer"}")
                Result.failure(MemoryBooksException(MemoryBooksFailure.Failed))
            }
        }
    }

    /** Sends a command once the page is ready and waits for its answer; null when none came in time. */
    private suspend fun awaitReply(send: suspend () -> Boolean, matches: (BridgeMessage) -> Boolean): BridgeMessage? =
        withTimeoutOrNull(ACTION_TIMEOUT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait(send, matches)
        }

    private companion object {
        const val TAG = "MemoryBooksSettings"
        const val ERROR_GONE = "gone"
        val ACTION_TIMEOUT = 10.seconds
    }
}
