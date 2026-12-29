package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.lifecycle.AppForegroundTracker
import com.tiffles.travelingtavern.data.media.LoadedPictures
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.session.ReturnCheck
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionChange
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionFile
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult
import com.tiffles.travelingtavern.domain.repository.EmotionRepository
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** [ExpressionRepository] through the JS bridge (`expressions.js`, with files handed over through `character-import.js`). */
@Singleton
class ExpressionRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val lease: LeaseStateStore,
    private val servers: ServerConfigRepository,
    private val loaded: LoadedPictures,
    private val foreground: AppForegroundTracker,
    private val returnCheck: ReturnCheck,
    private val emotions: EmotionRepository,
    @param:ApplicationScope private val scope: CoroutineScope
) : ExpressionRepository {

    /** The page takes one file at a time, and an upload goes on when its screen is left: the next would end it. */
    private val oneAtATime = Mutex()

    override suspend fun load(characterId: String, hadSome: Boolean): ExpressionsResult {
        val first = read(characterId)
        return if (hadSome && first is ExpressionsResult.Loaded && first.pictures.isEmpty()) read(characterId) else first
    }

    private suspend fun read(characterId: String): ExpressionsResult {
        val answer = withTimeoutOrNull(LIST_LIMIT) {
            askWhenBack(bridge, lease, { client.requestExpressions(it, characterId) }) { message, requestId ->
                message is BridgeMessage.Expressions && message.requestId == requestId
            }
        } as? BridgeMessage.Expressions ?: return ExpressionsResult.NoAnswer
        return when {
            answer.ok -> servers.observe().first()?.let { ExpressionsResult.Loaded(answer.toDomain(it.baseUrl), answer.asksAi) } ?: ExpressionsResult.Failed
            answer.error == "noAnswer" -> ExpressionsResult.NoAnswer
            answer.error == "login" -> ExpressionsResult.LoginRefused
            else -> ExpressionsResult.Failed
        }
    }

    override suspend fun add(characterId: String, emotion: Emotion, file: ExpressionFile, mayReplace: Boolean): ExpressionChange {
        val server = server()
        while (true) {
            foreground.isForeground.first { it }
            // Right after a return the network may not be back yet.
            returnCheck.await(RETURN_LIMIT)
            oneAtATime.withLock { addInFront(server, characterId, emotion, file, mayReplace) }?.let { return it }
        }
    }

    /**
     * Null when the app was left meanwhile and nothing was sent. The service that keeps a request alive can't start in the background:
     * Android would cut the upload, and the WebView would send it again on return.
     */
    private suspend fun addInFront(
        server: String?, characterId: String, emotion: Emotion, file: ExpressionFile, mayReplace: Boolean
    ): ExpressionChange? {
        val timesLeft = foreground.timesLeft
        // It can have been left while another picture was on its way.
        val beganInFront = foreground.isForeground.value
        val attempt = addOnce(server, characterId, emotion, file, mayReplace)
        val stayed = beganInFront && foreground.timesLeft == timesLeft
        return attempt.change.takeIf { attempt.mayBeSent || stayed }
    }

    /** [mayBeSent]: the upload began. */
    private class Attempt(val change: ExpressionChange, val mayBeSent: Boolean)

    private suspend fun addOnce(server: String?, characterId: String, emotion: Emotion, file: ExpressionFile, mayReplace: Boolean): Attempt {
        // Another device may have added one since the page was read.
        val list = load(characterId, hadSome = mayReplace)
        val before = (list as? ExpressionsResult.Loaded)?.pictures
        val old = before?.get(emotion)
        if (before == null || (old != null && !mayReplace)) {
            return Attempt(ExpressionChange(isDone = false, now = before, lostConnection = list == ExpressionsResult.NoAnswer), mayBeSent = false)
        }

        val upload = upload(server, characterId, emotion, file)
        if (server() != server) return Attempt(ExpressionChange(isDone = false, now = null), mayBeSent = upload.mayBeSent)
        if (!upload.mayBeSent) return Attempt(ExpressionChange(isDone = false, now = null, lostConnection = true), mayBeSent = false)
        val answer = upload.answer
        val after = (load(characterId, hadSome = before.isNotEmpty()) as? ExpressionsResult.Loaded)?.pictures
        val new = after?.get(emotion)
        // SillyTavern deletes the old file before it writes the new one, so after a failure another file for the emotion can show.
        // Its date is part of the address, by the second.
        val isTheNewOne = new != null && new.url != old?.url && new.paths.first().substringBeforeLast("?t=").endsWith("/${emotion.label}.${file.type}")
        val isDone = answer?.ok == true || isTheNewOne
        if (isDone && new != null) loaded.forget(new.url)
        if (isDone) emotions.prepareOnce()
        Log.i(TAG, "Adding a picture ended: ok=${answer?.ok} error=${answer?.error} isDone=$isDone")
        val lostConnection = !isDone && (answer == null || answer.error == "noAnswer")
        return Attempt(ExpressionChange(isDone, after, lostConnection), mayBeSent = true)
    }

    /** [answer] is null when none came: the picture may be there or not, unless it can't have been sent ([mayBeSent]). */
    private class Upload(val answer: BridgeMessage.ExpressionResult?, val mayBeSent: Boolean)

    /** The one place that sends a picture. */
    private suspend fun upload(server: String?, characterId: String, emotion: Emotion, file: ExpressionFile): Upload {
        val requestId = "ex${UUID.randomUUID()}"
        var answer: BridgeMessage.ExpressionResult? = null
        var mayBeSent = false
        try {
            answer = withTimeoutOrNull(ADD_LIMIT) {
                untilPageLost(bridge, lease, lost = null) {
                    if (!client.startImport(requestId, file.type) || !client.givePieces(requestId, file.content)) return@untilPageLost null
                    if (server() != server) return@untilPageLost null
                    answerTo(requestId) {
                        mayBeSent = true
                        client.addExpression(requestId, characterId, emotion.label, file.content.size) { foreground.isForeground.value }
                            .also { mayBeSent = it }
                    }
                }
            }
            return Upload(answer, mayBeSent)
        } finally {
            // Also after a Stop, which has ended this coroutine.
            if (answer == null) scope.launch(start = CoroutineStart.UNDISPATCHED) { client.cancelImport(requestId) }
        }
    }

    override suspend fun remove(characterId: String, emotion: Emotion, picture: ExpressionPicture): ExpressionChange {
        val requestId = "ex${UUID.randomUUID()}"
        val server = server()
        val answer = withTimeoutOrNull(REMOVE_LIMIT) {
            untilPageLost(bridge, lease, lost = null) {
                if (server() != server) return@untilPageLost null
                answerTo(requestId) { client.removeExpression(requestId, characterId, emotion.label, picture.paths) }
            }
        }
        if (server() != server) return ExpressionChange(isDone = false, now = null)
        val after = (load(characterId, hadSome = true) as? ExpressionsResult.Loaded)?.pictures
        // An empty list alone doesn't prove that the files are gone, one with other pictures does.
        val isGone = (answer?.ok == true || !after.isNullOrEmpty()) && after?.get(emotion)?.paths.orEmpty().none { it in picture.paths }
        if (isGone) loaded.forget(picture.url)
        Log.i(TAG, "Removing a picture ended: ok=${answer?.ok} error=${answer?.error} isGone=$isGone")
        return ExpressionChange(isGone, after)
    }

    /** Its address. A change waits for the page, and the user can connect to another server meanwhile: it isn't meant for that one. */
    private suspend fun server(): String? = servers.observe().first()?.baseUrl

    private suspend fun answerTo(requestId: String, send: suspend () -> Boolean): BridgeMessage.ExpressionResult? =
        bridge.messages.sendAndAwait(send) { it is BridgeMessage.ExpressionResult && it.requestId == requestId } as BridgeMessage.ExpressionResult?

    internal companion object {
        private const val TAG = "Expressions"

        /** SillyTavern may still be starting; then the page's own 20 s. */
        val LIST_LIMIT = 40.seconds

        /** The check after a return is bounded itself; as long as `CharacterRepositoryImpl` waits for it. */
        val RETURN_LIMIT = 45.seconds

        /** Handing over up to 10 MB, and the page's own 60 s. */
        val ADD_LIMIT = 80.seconds

        /** The page's own 20 s, and the check of the lease before it. */
        val REMOVE_LIMIT = 26.seconds
    }
}
