package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.MomentToCheck
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.PictureCardTap
import com.tiffles.travelingtavern.domain.model.pictures.PictureRemoval
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.UndescribedMoment
import com.tiffles.travelingtavern.domain.repository.ChatPictureRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [ChatPictureRepository] for tests. [start]: how each [make] and [change] ends, once [gate] is open. */
class FakeChatPictureRepository : ChatPictureRepository {
    override val isMaking = MutableStateFlow(false)
    override val undescribed = MutableStateFlow<UndescribedMoment?>(null)
    override val cardTaps = MutableSharedFlow<PictureCardTap>(extraBufferCapacity = 8)
    override val toCheck = MutableStateFlow<MomentToCheck?>(null)
    override val opened = MutableSharedFlow<OpenPicture>(extraBufferCapacity = 8)
    var start = PictureStart.Begun
    var gate: CompletableDeferred<Unit>? = null
    val made = mutableListOf<Pair<ChatRef, PictureWish>>()
    val dropped = mutableListOf<String>()
    val changed = mutableListOf<Pair<PictureToChange, String>>()
    val shown = mutableListOf<OpenPicture>()
    val deleted = mutableListOf<OpenPicture>()
    var removal: PictureRemoval = PictureRemoval.Done(null)
    val explained = mutableListOf<Pair<String, List<String>>>()

    override suspend fun make(chat: ChatRef, wish: PictureWish): PictureStart {
        made += chat to wish
        gate?.await()
        return start
    }

    override suspend fun dropCheck(id: String) {
        dropped += id
    }

    override suspend fun change(picture: PictureToChange, shows: String): PictureStart {
        changed += picture to shows
        gate?.await()
        return start
    }

    override suspend fun show(picture: OpenPicture) {
        shown += picture
    }

    override suspend fun delete(picture: OpenPicture): PictureRemoval {
        deleted += picture
        gate?.await()
        return removal
    }

    override suspend fun explain(moment: UndescribedMoment, lines: List<String>) {
        explained += moment.id to lines
    }
}
