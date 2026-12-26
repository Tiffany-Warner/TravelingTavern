package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.PictureCardTap
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.UndescribedMoment
import com.tiffles.travelingtavern.domain.repository.ChatPictureRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [ChatPictureRepository] for tests. [start]: how each [make] ends, once [gate] is open. */
class FakeChatPictureRepository : ChatPictureRepository {
    override val isMaking = MutableStateFlow(false)
    override val undescribed = MutableStateFlow<UndescribedMoment?>(null)
    override val cardTaps = MutableSharedFlow<PictureCardTap>(extraBufferCapacity = 8)
    var start = PictureStart.Begun
    var gate: CompletableDeferred<Unit>? = null
    val made = mutableListOf<Pair<ChatRef, PictureWish>>()
    val explained = mutableListOf<Pair<String, List<String>>>()

    override suspend fun make(chat: ChatRef, wish: PictureWish): PictureStart {
        made += chat to wish
        gate?.await()
        return start
    }

    override suspend fun explain(moment: UndescribedMoment, lines: List<String>) {
        explained += moment.id to lines
    }
}
