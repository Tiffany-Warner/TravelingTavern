package com.tiffles.travelingtavern.ui.chat.visualnovel

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.NeutralTint
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.ui.theme.BackgroundDark
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * What lies behind [characterId]'s chat in visual novel mode. [pictureUrl]: the picture, for an emotion or the portrait; null while the
 * chat still opens. [portraitUrl]: the portrait, for a picture that can't be loaded. [tint]: the character's color, which Immersion has
 * in place of the dark background; it is the portrait's, whatever picture shows.
 */
data class VisualNovelScene(
    val characterId: String,
    val pictureUrl: String?,
    val portraitUrl: String?,
    val tint: Rgb,
    val messages: MessageLook,
    val room: TextRoom
) {
    /** The dark color over the picture, and what the picture fades into. */
    val base: Color get() = if (messages == MessageLook.Immersion) tint.toColor() else BackgroundDark
}

/** The user's own picture behind a chat, while the mode is off. [pictureUri]: null while the chat still opens. [brightness]: see `ChatBackground`. */
data class ChatBackgroundScene(val pictureUri: String?, val brightness: Float = 1f)

/**
 * What the chat with [characterId] on view asks of the app shell. [scene]: null while it looks as without the mode. [background]: the user's
 * own picture, never together with [scene]. [isPicking]: messages are being chosen.
 */
data class ChatStage(
    val scene: VisualNovelScene? = null,
    val tint: Rgb? = null,
    val isPicking: Boolean = false,
    val characterId: String? = null,
    val background: ChatBackgroundScene? = null
) {
    /** The dark color of what lies behind the chat; null without a picture. */
    val base: Color? get() = scene?.base ?: BackgroundDark.takeIf { background != null }
}

/** The chats on view: one, or two for the moment in which one takes the other's place. The newest counts. */
@Stable
class ChatStages {
    private val stages = mutableStateListOf<Pair<String, ChatStage>>()

    val current: ChatStage? get() = stages.lastOrNull()?.second

    /** The color of the last character seen, for the page while another screen covers it. */
    var tint by mutableStateOf(NeutralTint)
        private set

    /** The last character seen, for the page while another screen covers it. */
    var characterId by mutableStateOf<String?>(null)
        private set

    /** How far below the window's top edge the shell begins, in pixels: more than 0 while a banner stands over it. */
    var shellTop by mutableIntStateOf(0)

    /** The keyboard is open for the chat's own fields. */
    var isTyping by mutableStateOf(false)
        private set

    /**
     * Typing begins only while the app's own window has the focus, so a sheet's or a dialog's keyboard doesn't count, and ends with the
     * keyboard, so looking at the notifications doesn't change the chat.
     */
    fun onKeyboard(isOpen: Boolean, hasFocus: Boolean) {
        if (!isOpen || current == null) isTyping = false else if (hasFocus) isTyping = true
    }

    /** The chat with [id], a navigation entry's, shows [stage]; null once it is gone. */
    fun set(id: String, stage: ChatStage?) {
        val at = stages.indexOfFirst { it.first == id }
        when {
            stage == null -> if (at >= 0) stages.removeAt(at)
            at < 0 -> stages += id to stage
            stages[at].second != stage -> stages[at] = id to stage
        }
        current?.let {
            tint = it.tint ?: NeutralTint
            characterId = it.characterId
        }
    }
}

/**
 * Tells [stages] of the keyboard, as soon as it begins to open or to close. One that was open before the chat or its window had the focus
 * is the one of a sheet or another screen, which mostly goes with it, so it counts only when it stays.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatTypingEffect(stages: ChatStages) {
    val isOpen = WindowInsets.imeAnimationTarget.getBottom(LocalDensity.current) > 0
    val hasFocus = LocalWindowInfo.current.isWindowFocused
    val hasChat = stages.current != null
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(stages, isOpen, hasFocus, hasChat) {
        val isLeftOver = isOpen && wasOpen && !stages.isTyping
        wasOpen = isOpen
        if (isLeftOver) delay(LEFT_OVER_KEYBOARD)
        stages.onKeyboard(isOpen, hasFocus)
    }
}

/** Whether the window has room for a picture and text; a phone turned sideways doesn't. */
@Composable
fun isTallEnoughForPicture(): Boolean {
    val height = LocalWindowInfo.current.containerSize.height
    return with(LocalDensity.current) { height.toDp() } >= MIN_WINDOW_HEIGHT
}

private val MIN_WINDOW_HEIGHT = 480.dp

/** Longer than a screen or a sheet takes to fade out. */
private val LEFT_OVER_KEYBOARD = 1.seconds

fun Rgb.toColor(): Color = Color(red, green, blue)
