package com.tiffles.travelingtavern.domain.usecase.expressions

import com.tiffles.travelingtavern.domain.model.expressions.ChatEmotion
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult
import com.tiffles.travelingtavern.domain.repository.EmotionRepository
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.LoadedAhead
import com.tiffles.travelingtavern.domain.repository.PictureAheadRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * The expression picture that shows. [url]: null when the character's portrait does. [isKnown]: false for the moment in which the
 * character's pictures are still being read, so that the portrait doesn't show first and is replaced right away.
 */
data class ShownExpression(val isKnown: Boolean = false, val url: String? = null) {
    override fun toString() = "ShownExpression(isKnown=$isKnown, hasPicture=${url != null})"
}

/**
 * Which of a character's expression pictures shows behind the chat: the one for the emotion of the newest reply, else the neutral
 * one, else none. While an emotion isn't known, or doesn't come, the picture stays.
 */
class ShowExpressionUseCase @Inject constructor(
    private val expressions: ExpressionRepository,
    private val emotions: EmotionRepository,
    private val ahead: PictureAheadRepository
) {
    /** [pictures]: null until they could be read. [chat]: the open chat with the last emotion known in it. */
    private data class Known(val pictures: Map<Emotion, ExpressionPicture>? = null, val chat: ChatEmotion? = null, val hasWaited: Boolean = false) {
        val shown: ShownExpression
            get() = ShownExpression(
                isKnown = pictures != null || hasWaited,
                url = (pictures?.get(chat?.emotion ?: Emotion.Neutral) ?: pictures?.get(Emotion.Neutral))?.url
            )
    }

    /** [isOn]: visual novel mode. [isShown]: the chat is on view; each time it comes back, the pictures are read again. */
    operator fun invoke(characterId: String, isOn: Flow<Boolean>, isShown: Flow<Boolean>): Flow<ShownExpression> = channelFlow {
        val known = MutableStateFlow(Known())
        val visits = isShown.distinctUntilChanged().filter { it }.scan(0) { count, _ -> count + 1 }.map { it.coerceAtLeast(1) }
        launch {
            combine(isOn, visits, ::Pair).distinctUntilChanged().collectLatest { (on, _) ->
                if (!on) return@collectLatest
                val wasShown = isShown.first()
                read(characterId, known)
                // Begun while the chat still opened, it can have failed because the page wasn't there yet.
                if (!wasShown && known.value.pictures == null) {
                    isShown.first { it }
                    read(characterId, known)
                }
            }
        }
        launch {
            // Counts only while the mode is on, as reading does.
            isOn.distinctUntilChanged().collectLatest { on ->
                if (on) delay(LONGEST_WAIT)
                known.update { it.copy(hasWaited = on) }
            }
        }
        val isWanted = combine(isOn, isShown, Boolean::and)
        launch {
            combine(isWanted, known.map { !it.pictures.isNullOrEmpty() }, Boolean::and).distinctUntilChanged().collectLatest { follows ->
                if (follows) emotions.emotionsOf(characterId).collect { now -> known.update { it.with(now) } }
            }
        }
        launch {
            val loaded = mutableSetOf<String>()
            combine(isWanted, known.map { it.pictures }) { wanted, pictures -> pictures.takeIf { wanted } }.distinctUntilChanged().collectLatest { pictures ->
                pictures?.values?.map { it.url }.orEmpty().filter { it != known.value.shown.url && it !in loaded }.forEach { url ->
                    when (ahead.loadAhead(url)) {
                        LoadedAhead.Done -> loaded += url
                        LoadedAhead.Failed -> Unit
                        LoadedAhead.NotOnWifi -> return@collectLatest
                    }
                }
            }
        }
        known.map { it.shown }.distinctUntilChanged().collect(::send)
    }

    /** What was read before stays when it can't be read now. */
    private suspend fun read(characterId: String, known: MutableStateFlow<Known>) {
        val result = expressions.load(characterId, hadSome = !known.value.pictures.isNullOrEmpty())
        known.update { if (result is ExpressionsResult.Loaded) it.copy(pictures = result.pictures) else it.copy(hasWaited = true) }
    }

    /** Without an emotion only another chat changes something. */
    private fun Known.with(now: ChatEmotion): Known =
        if (now.emotion == null && now.chatFile == chat?.chatFile) this else copy(chat = now)

    private companion object {
        /** A slow server doesn't hold up the portrait for longer. */
        val LONGEST_WAIT = 1.seconds
    }
}
