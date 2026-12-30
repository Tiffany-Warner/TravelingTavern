package com.tiffles.travelingtavern.data.repository

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.settings.SettingsKeys
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.expressions.ChatEmotion
import com.tiffles.travelingtavern.domain.model.expressions.EmotionPreparation
import com.tiffles.travelingtavern.domain.repository.EmotionRepository
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** [EmotionRepository] through the JS bridge (`emotions.js`). Which servers have the model is kept in the settings DataStore. */
@Singleton
class EmotionRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val lease: LeaseStateStore,
    private val servers: ServerConfigRepository,
    private val dataStore: DataStore<Preferences>,
    @param:ApplicationScope private val scope: CoroutineScope
) : EmotionRepository {

    /** Someone who wants the emotions of [characterId]. Two are never equal: for a moment two chats can be on view. */
    private class Watch(val characterId: String)

    private data class Preparation(val server: String, val now: EmotionPreparation)

    private val watches = MutableStateFlow<List<Watch>>(emptyList())
    private val _preparation = MutableStateFlow<Preparation?>(null)

    /** Decides one after another whether SillyTavern is asked. */
    private val deciding = Mutex()

    init {
        scope.launch {
            // Again after each page load: a new page has forgotten it.
            combine(bridge.isReady, watches) { isReady, all -> isReady to all.lastOrNull() }.distinctUntilChanged()
                .collectLatest { (isReady, watch) -> if (isReady) client.watchEmotion(watch?.characterId, isReady = isModelThere(server())) }
        }
        scope.launch { bridge.messages.collect { if (it is BridgeMessage.EmotionsReady) onModelThere(server()) } }
    }

    override val preparation: Flow<EmotionPreparation?> =
        combine(_preparation, servers.observe()) { preparation, config -> preparation?.takeIf { it.server == config?.baseUrl }?.now }.distinctUntilChanged()

    override fun emotionsOf(characterId: String): Flow<ChatEmotion> = flow {
        val watch = Watch(characterId)
        try {
            emitAll(
                bridge.messages.onSubscription { watches.update { it + watch } }
                    .mapNotNull { message -> (message as? BridgeMessage.Emotion)?.takeIf { it.characterId == characterId }?.toDomain() }
            )
        } finally {
            watches.update { it - watch }
        }
    }

    override fun prepareOnce() = prepare { server -> _preparation.value?.server != server && !isModelThere(server) }

    override fun prepareAgain() = prepare { server -> _preparation.value != Preparation(server, EmotionPreparation.Running) }

    /** Also when the screen that asked is left. */
    private fun prepare(isNeeded: suspend (String) -> Boolean) {
        scope.launch {
            val server = server() ?: return@launch
            deciding.withLock {
                if (!isNeeded(server)) return@launch
                _preparation.value = Preparation(server, EmotionPreparation.Running)
            }
            // Without a page there is nothing to wait for, and the next one can be another server's.
            val answer = if (bridge.isReady.value) askForModel() else null
            Log.i(TAG, "Getting emotions ready ended: ok=${answer?.ok} error=${answer?.error}")
            if (answer?.ok == true) return@launch onModelThere(server)
            val end = if (answer?.error == "failed") EmotionPreparation.Failed else EmotionPreparation.NoAnswer
            // Another server's may have begun meanwhile.
            _preparation.update { if (it?.server == server) Preparation(server, end) else it }
        }
    }

    /** Null when no answer came: the page went away or was taken over, or the time is up. */
    private suspend fun askForModel(): BridgeMessage.EmotionsPrepared? = withTimeoutOrNull(PREPARE_LIMIT) {
        untilPageLost(bridge, lease, lost = null) {
            val requestId = "em${UUID.randomUUID()}"
            bridge.messages.sendAndAwait({ client.prepareEmotions(requestId) }) {
                it is BridgeMessage.EmotionsPrepared && it.requestId == requestId
            } as BridgeMessage.EmotionsPrepared?
        }
    }

    private suspend fun onModelThere(server: String?) {
        if (server == null) return
        _preparation.update { if (it?.server == server) null else it }
        try {
            dataStore.edit { it[SettingsKeys.EMOTIONS_READY] = it[SettingsKeys.EMOTIONS_READY].orEmpty() + server }
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't save that emotions are ready", e)
        }
    }

    private suspend fun isModelThere(server: String?): Boolean = try {
        server in dataStore.data.first()[SettingsKeys.EMOTIONS_READY].orEmpty()
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't read whether emotions are ready", e)
        false
    }

    private suspend fun server(): String? = servers.observe().first()?.baseUrl

    internal companion object {
        private const val TAG = "Emotions"

        /** The page's own 10 minutes, and handing it over. */
        val PREPARE_LIMIT = 10.minutes + 30.seconds
    }
}
