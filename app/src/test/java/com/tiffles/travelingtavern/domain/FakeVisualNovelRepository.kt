package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.repository.VisualNovelRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [VisualNovelRepository] for tests. */
class FakeVisualNovelRepository : VisualNovelRepository {
    override val settings = MutableStateFlow<VisualNovelSettings?>(VisualNovelSettings())

    /** Null: it can't be read. */
    var introSeen: Boolean? = false
    var failIntroSave = false

    override fun turn(on: Boolean) = settings.update { it?.copy(isOn = on) }
    override fun toggle() = settings.update { it?.copy(isOn = !it.isOn) }
    override fun chooseMessages(look: MessageLook) = settings.update { it?.copy(messages = look) }
    override fun chooseRoom(room: TextRoom) = settings.update { it?.copy(room = room) }
    override suspend fun isIntroSeen(): Boolean? = introSeen
    override suspend fun saveIntroSeen(): Boolean = !failIntroSave.also { failed -> if (!failed) introSeen = true }
}
