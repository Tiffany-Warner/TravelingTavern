package com.tiffles.travelingtavern.ui.chat.visualnovel

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import com.tiffles.travelingtavern.ui.navigation.ChatChromeHeight
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * The character's picture behind a chat, over the whole screen, with one dark layer on it that makes all text readable. The app shell
 * draws it under the see-through page. The dark layer follows the keyboard and the message box, whose height is [inputBarHeight].
 * [shellTop]: how far below the window's top edge the shell begins, in pixels. [isAtRest]: Full screen leaves the face free now.
 * [isTyping]: the picture is smaller, over a blurred one, and leaves the room to the messages. Until the picture is there, and when it
 * can't be loaded, the scene's plain color shows. TalkBack skips it.
 */
@Composable
fun VisualNovelPicture(
    scene: VisualNovelScene,
    inputBarHeight: Dp,
    shellTop: Int,
    modifier: Modifier = Modifier,
    isAtRest: Boolean = true,
    isTyping: Boolean = false
) {
    LightBarIcons(isBehindStatusBar = shellTop == 0)
    val window = LocalWindowInfo.current.containerSize
    val pictureHeight = window.width * PICTURE_HEIGHT
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val keyboard = bars.union(WindowInsets.ime)
    // The insets are read while drawing, so a moving keyboard only draws this again.
    fun Density.pictureTop() = (bars.getTop(this) - shellTop).coerceAtLeast(0).toFloat()
    fun Density.places(height: Float) = PicturePlaces(
        height = height,
        pictureBottom = pictureHeight,
        halfTop = window.height * HALF_TEXT_TOP,
        typingTop = window.height * TYPING_TEXT_TOP,
        barBottom = pictureTop() + ChatChromeHeight.toPx(),
        inputTop = height - keyboard.getBottom(this) - inputBarHeight.toPx(),
        dp = density
    )
    // Both at once when the phone's animations are off.
    val rest = animateFloatAsState(if (isAtRest) 1f else 0f, tween(REST_FADE.inWholeMilliseconds.toInt(), easing = LinearEasing), label = "rest")
    val typing = animateFloatAsState(if (isTyping) 1f else 0f, tween(FADE.inWholeMilliseconds.toInt()), label = "typing")
    Box(modifier.fillMaxSize().background(scene.base).clipToBounds()) {
        val url = scene.pictureUrl ?: return@Box
        key(scene.characterId) {
            CharacterPicture(
                url = url,
                portraitUrl = scene.portraitUrl,
                width = window.width,
                base = scene.base,
                typing = { typing.value },
                modifier = Modifier.smallerWhileTyping({ typing.value }, { pictureTop() }) {
                    typingScale(pictureTop(), pictureHeight, typingTextTop(places(window.height - shellTop.toFloat())))
                }
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val stops = pictureShade(scene.messages, scene.room, places(size.height), rest.value, typing.value)
                .map { it.y / size.height to scene.base.copy(alpha = it.alpha) }
            drawRect(Brush.verticalGradient(*stops.toTypedArray()))
        }
    }
}

/** The picture goes to [scale] in the middle and down to [top], as far as [typing] is, from 0 to 1. Nothing is laid out or drawn again. */
private fun Modifier.smallerWhileTyping(typing: () -> Float, top: Density.() -> Float, scale: Density.() -> Float) = graphicsLayer {
    val part = typing()
    if (part <= 0f) return@graphicsLayer
    val size = 1f - (1f - scale()) * part
    scaleX = size
    scaleY = size
    translationY = top() * part
    transformOrigin = TransformOrigin(0.5f, 0f)
}

/**
 * The picture at [url], as wide as the window; another shape than 2:3 is cut, its top kept. Shows once it is loaded; a new address
 * takes the old picture's place only then, and one that can't be loaded leaves it, or shows [portraitUrl] when nothing shows yet.
 * Asked for again when the app comes back. As far as [typing] is, the faded copy takes its place, and the blurred one shows behind it,
 * darkened with [base]. [modifier]: for the picture alone.
 */
@Composable
private fun CharacterPicture(url: String, portraitUrl: String?, width: Int, base: Color, typing: () -> Float, modifier: Modifier) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf<LoadedPicture?>(null) }
    var under by remember { mutableStateOf<LoadedPicture?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var hasFailed by remember { mutableStateOf(false) }
    val alpha = remember { Animatable(0f) }
    val portrait by rememberUpdatedState(portraitUrl)
    LaunchedEffect(url, width, attempt) {
        // At once when the phone's animations are off.
        suspend fun fadeIn() {
            alpha.animateTo(1f, tween(FADE.inWholeMilliseconds.toInt()))
            under = null
        }
        // A new address can come while the last picture still fades in: that goes on while the new one loads.
        val lastFade = if (shown != null && alpha.value < 1f) launch { fadeIn() } else null
        val asked = loadPicture(context, url, width)
        hasFailed = asked == null
        // The portrait's address can come later than an answer that there is no picture.
        val instead = if (asked == null && shown == null) snapshotFlow { portrait }.filterNotNull().first().takeIf { it != url } else null
        val picture = (asked ?: instead?.let { loadPicture(context, it, width) })?.let { withCopies(it, width) }
        lastFade?.join()
        if (picture == null) return@LaunchedEffect
        under = shown
        alpha.snapTo(0f)
        shown = picture
        fadeIn()
    }
    LifecycleResumeEffect(Unit) {
        if (hasFailed) attempt++
        onPauseOrDispose {}
    }
    under?.let { BlurredPicture(it.blurred, base) { typing() } }
    shown?.let { BlurredPicture(it.blurred, base) { typing() * alpha.value } }
    // Behind a see-through picture the old one goes as the new one comes; behind any other it stays, or the background would show.
    val isSeeThrough = shown?.picture?.hasAlpha == true
    val height = with(LocalDensity.current) { (width * PICTURE_HEIGHT).toDp() }
    Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(height).then(modifier)) {
        // The faded old one goes in the second half, when the new one covers most of it: its edges would show until the end.
        under?.let { TypingPicture(it, typing) { if (isSeeThrough) 1f - alpha.value else 1f - typing() * (2 * alpha.value - 1).coerceAtLeast(0f) } }
        shown?.let { TypingPicture(it, typing) { alpha.value } }
    }
}

@Composable
private fun BlurredPicture(picture: ImageBitmap, base: Color, alpha: () -> Float) = Image(
    bitmap = picture,
    contentDescription = null,
    contentScale = ContentScale.Crop,
    modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() }.drawWithContent {
        drawContent()
        drawRect(base.copy(alpha = BLURRED_DIM))
    }
)

/** The picture over its faded copy, which alone is left once [typing] is 1. */
@Composable
private fun TypingPicture(loaded: LoadedPicture, typing: () -> Float, alpha: () -> Float) {
    FittedPicture(loaded.faded, Modifier.graphicsLayer { this.alpha = if (typing() > 0f) alpha() else 0f })
    FittedPicture(loaded.picture, Modifier.graphicsLayer { this.alpha = alpha() * (1f - typing()) })
}

@Composable
private fun FittedPicture(picture: ImageBitmap, modifier: Modifier = Modifier) = Image(
    bitmap = picture,
    contentDescription = null,
    contentScale = ContentScale.Crop,
    alignment = Alignment.TopCenter,
    modifier = modifier.fillMaxSize()
)

/** The picture at [url] for a place [width] pixels wide, from what the phone keeps when it has it; null when it can't be loaded. */
suspend fun loadPicture(context: Context, url: String, width: Int): ImageBitmap? {
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(width, (width * PICTURE_HEIGHT).toInt())
        .scale(Scale.FILL)
        // Never larger than the file: a small one is only drawn larger.
        .precision(Precision.INEXACT)
        // Its pixels are read for its copies; one that is made for drawing would draw slowly from then on.
        .allowHardware(false)
        .build()
    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
    return result?.image?.toBitmap()?.asImageBitmap()
}

/**
 * Light status and navigation bar icons while the picture is there, also in the light theme. With a banner behind the status bar
 * ([isBehindStatusBar] false) its icons stay as they are.
 */
@Composable
private fun LightBarIcons(isBehindStatusBar: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val isDark = isSystemInDarkTheme()
    DisposableEffect(window, isDark, isBehindStatusBar) {
        val icons = WindowCompat.getInsetsController(window, window.decorView)
        if (isBehindStatusBar) icons.isAppearanceLightStatusBars = false
        icons.isAppearanceLightNavigationBars = false
        onDispose {
            icons.isAppearanceLightStatusBars = !isDark
            icons.isAppearanceLightNavigationBars = !isDark
        }
    }
}

/** A picture is 2:3, as SillyTavern's portraits are. */
const val PICTURE_HEIGHT = 1.5f

/** Full screen's dimming, as long as the fade of its messages in `clean-theme.css`. */
private val REST_FADE = 200.milliseconds

/** How dark the blurred picture is, before the layer that all looks have. */
private const val BLURRED_DIM = 0.45f

/** One picture into the next, and the picture's way to its smaller size. */
private val FADE = 250.milliseconds
