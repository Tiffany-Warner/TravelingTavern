package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.domain.model.characters.RealTimeChange
import com.tiffles.travelingtavern.domain.repository.RealTimeRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** [RealTimeRepository] backed by the JS bridge (`real-time.js`). */
@Singleton
class RealTimeRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient
) : RealTimeRepository {

    override suspend fun read(characterId: String): Result<RealTime> = request(characterId, fresh = true)

    override suspend fun current(characterId: String): Result<RealTime> = request(characterId, fresh = false)

    private suspend fun request(characterId: String, fresh: Boolean): Result<RealTime> {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(READ_LIMIT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestRealTime(requestId, characterId, fresh) }) {
                it is BridgeMessage.RealTime && it.requestId == requestId && it.characterId == characterId
            }
        } as? BridgeMessage.RealTime
        return answer?.takeIf { it.ok }?.let { Result.success(it.toDomain()) }
            ?: Result.failure(IllegalStateException("Real time not read"))
    }

    override suspend fun setOn(characterId: String, on: Boolean): RealTimeChange =
        change(characterId, mapOf("on" to JsonPrimitive(on)))

    override suspend fun setNoticesAway(characterId: String, on: Boolean): RealTimeChange =
        change(characterId, mapOf("away" to JsonPrimitive(on)))

    override suspend fun setHome(characterId: String, city: City?): RealTimeChange =
        change(characterId, mapOf("zone" to JsonPrimitive(city?.zone), "city" to JsonPrimitive(city?.name)))

    private suspend fun change(characterId: String, values: Map<String, JsonPrimitive>): RealTimeChange {
        val requestId = UUID.randomUUID().toString()
        val change = JsonObject(values)
        val answer = withTimeoutOrNull(SAVE_LIMIT) {
            // A page that starts again has forgotten the request, so it will never answer it.
            bridge.messages.sendAndAwait({ client.setRealTime(requestId, characterId, change) }) {
                it == BridgeMessage.Ready ||
                    (it is BridgeMessage.RealTimeResult && it.requestId == requestId && it.characterId == characterId)
            }
        } as? BridgeMessage.RealTimeResult
        return when {
            answer?.ok == true -> RealTimeChange.Saved
            answer?.error == "busy" -> RealTimeChange.Busy
            answer?.error == "newer" -> RealTimeChange.Newer
            else -> RealTimeChange.Failed
        }
    }

    private fun BridgeMessage.RealTime.toDomain() =
        RealTime(isOn = on && !isNewer, noticesAway = away, zone = zone, city = city, about = about, isNewer = isNewer)

    internal companion object {
        val READ_LIMIT = 10.seconds

        /** Just longer than the page's own limit, after which it no longer writes the change. */
        val SAVE_LIMIT = 15.seconds
    }
}
