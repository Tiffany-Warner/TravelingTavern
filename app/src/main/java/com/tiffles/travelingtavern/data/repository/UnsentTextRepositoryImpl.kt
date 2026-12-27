package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import com.tiffles.travelingtavern.domain.repository.UnsentTextRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UnsentTextRepositoryImpl @Inject constructor(
    serverConfig: ServerConfigRepository,
    @ApplicationScope scope: CoroutineScope
) : UnsentTextRepository {

    private data class Place(val server: String?, val chat: ChatRef)

    private val texts = ConcurrentHashMap<Place, String>()
    private val server: StateFlow<String?> = serverConfig.observe().map { it?.baseUrl }.stateIn(scope, SharingStarted.Eagerly, null)

    override fun textOf(chat: ChatRef): String = texts[placeOf(chat)].orEmpty()

    override fun keep(chat: ChatRef, text: String) {
        if (text.isEmpty()) texts.remove(placeOf(chat)) else texts[placeOf(chat)] = text
    }

    override fun forgetCharacter(characterId: String) {
        val now = server.value
        texts.keys.removeIf { it.server == now && it.chat.characterId == characterId }
    }

    private fun placeOf(chat: ChatRef) = Place(server.value, chat)
}
