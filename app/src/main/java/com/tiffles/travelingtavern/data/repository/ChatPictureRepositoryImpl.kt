package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.pictureRefusalOf
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.di.ApplicationScope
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
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** [ChatPictureRepository] through the JS bridge (`pictures.js`). */
@Singleton
class ChatPictureRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val lease: LeaseStateStore,
    private val servers: ServerConfigRepository,
    @ApplicationScope scope: CoroutineScope
) : ChatPictureRepository {

    override val isMaking: Flow<Boolean> = bridge.pictureState.map { it.isMaking }.distinctUntilChanged()

    override val undescribed: Flow<UndescribedMoment?> = bridge.pictureState.map { it.problem?.toDomain() }

    override val toCheck: Flow<MomentToCheck?> = bridge.pictureState.map { it.check?.toDomain() }.distinctUntilChanged()

    override val opened: Flow<OpenPicture> =
        bridge.messages.filterIsInstance<BridgeMessage.PictureOpened>().mapNotNull { it.withAddresses() }

    override val cardTaps: Flow<PictureCardTap> = bridge.messages.mapNotNull { message ->
        when (message) {
            BridgeMessage.PictureStopped -> PictureCardTap.Stopped
            is BridgeMessage.PictureDescribe -> PictureCardTap.DescribeIt(message.isSent, message.isInIt)
            is BridgeMessage.PictureRefused -> PictureCardTap.Refused(pictureRefusalOf(message.error))
            is BridgeMessage.PictureChange -> PictureCardTap.ChangeIt(message.toDomain())
            is BridgeMessage.PictureSetUp -> PictureCardTap.SetUp(ChatRef(message.characterId, message.chatFile), message.isSelfie)
            else -> null
        }
    }

    init {
        // The app's own stop in the background marks a cut-off reply for Chat. While a picture is made there was none.
        scope.launch {
            lease.interrupts.drop(1).collect { if (isOnlyPicture()) lease.onReplyInterruptedShown() }
        }
        scope.launch {
            var before = bridge.pictureState.value
            var interrupts = lease.interrupts.value
            bridge.pictureState.collect { now ->
                if (now.isDescribing && !before.isDescribing) interrupts = lease.interrupts.value
                val isStoppedHere = before.isDescribing && now.problem?.error == IN_BACKGROUND
                before = now
                // The page can report the stop a moment before the app has noted it.
                if (isStoppedHere && lease.interrupts.value == interrupts) clearNextInterrupt(interrupts)
            }
        }
    }

    /** What SillyTavern does now is only for a picture: no reply is written. */
    private fun isOnlyPicture(): Boolean = bridge.pictureState.value.let { it.isDescribing || (it.isMaking && !bridge.generating.value) }

    private suspend fun clearNextInterrupt(before: Int) {
        withTimeoutOrNull(INTERRUPT_LIMIT) { lease.interrupts.first { it > before } } ?: return
        lease.onReplyInterruptedShown()
    }

    private suspend fun BridgeMessage.PictureOpened.withAddresses(): OpenPicture? =
        servers.observe().first()?.let { toDomain(it.baseUrl) }

    override suspend fun make(chat: ChatRef, wish: PictureWish): PictureStart = begin { client.makePicture(it, chat, wish) }

    override suspend fun change(picture: PictureToChange, shows: String): PictureStart = begin { client.changePicture(it, picture, shows) }

    private suspend fun begin(send: suspend (requestId: String) -> Boolean): PictureStart {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(START_LIMIT) {
            // A page that starts again has forgotten the request, so it will never answer it.
            bridge.messages.sendAndAwait({ send(requestId) }) {
                it == BridgeMessage.Ready || (it is BridgeMessage.PictureResult && it.requestId == requestId)
            }
        } as? BridgeMessage.PictureResult
        return if (answer?.ok == true) PictureStart.Begun else pictureRefusalOf(answer?.error)
    }

    override suspend fun dropCheck(id: String) {
        client.dropPictureCheck(id)
    }

    override suspend fun show(picture: OpenPicture) {
        client.showPicture(picture)
    }

    override suspend fun delete(picture: OpenPicture): PictureRemoval {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(DELETE_LIMIT) {
            bridge.messages.sendAndAwait({ client.deletePicture(requestId, picture) }) {
                it == BridgeMessage.Ready || (it is BridgeMessage.PictureDeleted && it.requestId == requestId)
            }
        } as? BridgeMessage.PictureDeleted
        return if (answer?.ok == true) PictureRemoval.Done(answer.picture?.withAddresses()) else PictureRemoval.NotDone(pictureRefusalOf(answer?.error))
    }

    override suspend fun explain(moment: UndescribedMoment, lines: List<String>) {
        client.explainPicture(moment.id, lines)
    }

    internal companion object {
        private const val IN_BACKGROUND = "background"

        /** The page only looks whether it can begin; the first time it may have to load two of SillyTavern's scripts. */
        val START_LIMIT = 30.seconds
        val INTERRUPT_LIMIT = 1.seconds

        /** The page's own 30 s for saving the chat, and what it loads first. */
        val DELETE_LIMIT = 60.seconds
    }
}
