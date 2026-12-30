package com.tiffles.travelingtavern.ui.chat.visualnovel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import com.tiffles.travelingtavern.ui.navigation.ChatChromeHeight
import com.tiffles.travelingtavern.ui.theme.BackgroundDark

/**
 * The user's own picture behind a chat, over the whole screen and cut evenly where its shape is another one, with one dark layer on it that
 * makes all text readable. The app shell draws it under the see-through page. [pictureUri]: null while the chat still opens; the plain
 * color shows then, and when the picture can't be read. Neither the keyboard nor the message box, [inputBarHeight] tall, moves it; only
 * the dark layer follows them. [shellTop]: how far below the window's top edge the shell begins, in pixels. TalkBack skips it.
 */
@Composable
fun ChatBackgroundPicture(pictureUri: String?, inputBarHeight: Dp, shellTop: Int, modifier: Modifier = Modifier) {
    LightBarIcons(isBehindStatusBar = shellTop == 0)
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val keyboard = bars.union(WindowInsets.ime)
    Box(modifier.fillMaxSize().background(BackgroundDark).clipToBounds()) {
        if (pictureUri != null) AsyncImage(pictureUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            // The insets are read while drawing, so a moving keyboard only draws this again.
            val stops = backgroundShade(
                height = size.height,
                barBottom = (bars.getTop(this) - shellTop).coerceAtLeast(0) + ChatChromeHeight.toPx(),
                inputTop = size.height - keyboard.getBottom(this) - inputBarHeight.toPx(),
                dp = density
            ).map { it.y / size.height to BackgroundDark.copy(alpha = it.alpha) }
            drawRect(Brush.verticalGradient(*stops.toTypedArray()))
        }
    }
}
