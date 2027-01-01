package com.tiffles.travelingtavern.ui.webview

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.data.bridge.PageTheme
import com.tiffles.travelingtavern.data.webview.WebViewHost
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.ui.chat.visualnovel.ChatStages
import com.tiffles.travelingtavern.ui.chat.visualnovel.HALF_TEXT_TOP
import com.tiffles.travelingtavern.ui.chat.visualnovel.TYPING_TEXT_TOP
import com.tiffles.travelingtavern.ui.chat.visualnovel.isTallEnoughForPicture
import com.tiffles.travelingtavern.ui.chat.visualnovel.pageLook
import com.tiffles.travelingtavern.ui.chat.visualnovel.toColor
import com.tiffles.travelingtavern.ui.components.PageStateOverlay
import com.tiffles.travelingtavern.ui.navigation.ChatChromeHeight
import com.tiffles.travelingtavern.ui.theme.DarkColorScheme
import com.tiffles.travelingtavern.ui.theme.OnPictureTheme
import kotlin.math.roundToInt

/**
 * The app's one SillyTavern WebView, hosted once by the app shell behind every screen and
 * attached for as long as the Activity lives, so the JS bridge keeps running while the
 * native tabs cover it. It is never destroyed or reloaded here.
 *
 * [cleanMode]: the clean theme, off only on full SillyTavern. Only while [revealed] (Chat and
 * full SillyTavern) does it show loading/error overlays, follow the
 * keyboard, take focus and appear to accessibility services. Screens drawn over it must be
 * opaque and consume touches. Full SillyTavern shows SillyTavern's sign-in page instead of
 * covering it, so the user can sign in there. [stages]: the chat on view, for the page's look over a picture the app draws behind it.
 */
@Composable
fun SillyTavernWebView(
    revealed: Boolean,
    cleanMode: Boolean,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    modifier: Modifier = Modifier,
    stages: ChatStages = remember { ChatStages() },
    viewModel: SillyTavernWebViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val visualNovel by viewModel.visualNovel.collectAsStateWithLifecycle()
    val visualNovelLook = visualNovel?.pageLook(
        isPicking = stages.current?.isPicking == true,
        isTallEnough = isTallEnoughForPicture(),
        top = pageTextTop(stages.shellTop, if (stages.isTyping) TYPING_TEXT_TOP else HALF_TEXT_TOP),
        tint = stages.tint.toHex(),
        isTyping = stages.isTyping
    )
    LaunchedEffect(visualNovel != null, visualNovelLook) { if (visualNovel != null) viewModel.setVisualNovel(visualNovelLook) }
    val backgrounds by viewModel.backgrounds.collectAsStateWithLifecycle()
    // It goes on while another screen covers the chat, so the page doesn't change under it.
    // With the mode on it is asked for too, except where the mode steps aside: the page then changes from one to the other at once.
    val hasBackground = (visualNovel?.isOn == false || visualNovelLook != null) && backgrounds?.containsKey(stages.characterId) == true
    LaunchedEffect(visualNovel != null, hasBackground) { if (visualNovel != null) viewModel.setChatBackground(hasBackground) }
    // Without boxes the text is light in both themes, and so is all that keeps a card.
    val colorScheme = if (visualNovelLook?.immersion == true) DarkColorScheme else MaterialTheme.colorScheme
    val pageTheme = remember(colorScheme) { colorScheme.toPageTheme() }
    LaunchedEffect(pageTheme) { viewModel.setPageTheme(pageTheme) }
    val textSize by viewModel.textSize.collectAsStateWithLifecycle()
    LaunchedEffect(textSize) { textSize?.let(viewModel::setTextSize) }
    val showsEmotions by viewModel.showsEmotions.collectAsStateWithLifecycle()
    LaunchedEffect(showsEmotions) { showsEmotions?.let(viewModel::setShowEmotions) }
    LaunchedEffect(cleanMode) { viewModel.setCleanMode(cleanMode) }
    val sized = if (revealed) modifier.fillMaxSize().imePadding() else modifier.fillMaxSize()

    Box(modifier = sized) {
        AttachedWebView(viewModel = viewModel, revealed = revealed)
        // In full SillyTavern the sign-in page, or a page SillyTavern didn't start in, shows as it is.
        val pageShown = !cleanMode && uiState.pageState in PAGE_SHOWN_IN_FULL
        if (revealed && !pageShown) {
            OnPictureTheme(base = stages.current?.base) {
                PageStateOverlay(
                    pageState = uiState.pageState,
                    onRetry = viewModel::retry,
                    onOpenServerSettings = onOpenServerSettings,
                    onOpenFullSillyTavern = onOpenFullSillyTavern
                )
            }
        }
    }
}

/**
 * Back navigation inside the page. Call it from the screen that reveals the WebView: a
 * handler registered there takes precedence over the NavHost's own.
 */
@Composable
fun WebViewBackHandler(viewModel: SillyTavernWebViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(enabled = uiState.canGoBack) { viewModel.goBack() }
}

@Composable
private fun AttachedWebView(
    viewModel: SillyTavernWebViewModel,
    revealed: Boolean,
    modifier: Modifier = Modifier
) {
    val activity = LocalActivity.current ?: return
    val host = rememberWebViewHost(viewModel)

    DisposableEffect(activity, host) {
        viewModel.attach(activity, host)
        onDispose { viewModel.detach(activity, host) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.flushCookies() }

    AndroidView(
        factory = { viewModel.webView().apply { removeFromParent() } },
        // AndroidView doesn't clip; without this the WebView can paint over the status bar.
        modifier = modifier.fillMaxSize().clipToBounds(),
        update = { it.setRevealed(revealed) },
        // Leave the WebView alive and parentless so the next Activity can attach it. If a new
        // Activity already took it (it can be created before this one is destroyed), leave it there.
        onRelease = { if (it.isHostedBy(activity)) it.removeFromParent() }
    )
}

/** Wires the file picker and permission dialog to this screen's Activity. */
@Composable
private fun rememberWebViewHost(viewModel: SillyTavernWebViewModel): WebViewHost {
    val fileChooser = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result -> viewModel.onFileChooserResult(result.resultCode, result.data) }
    val permissionDialog = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> viewModel.onPermissionsResult(granted) }

    return remember(fileChooser, permissionDialog) {
        object : WebViewHost {
            override fun launchFileChooser(intent: Intent): Boolean = try {
                fileChooser.launch(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            }

            override fun requestPermissions(permissions: Array<String>) = permissionDialog.launch(permissions)
        }
    }
}

/**
 * While covered, the page stays visible to the system (so its JavaScript keeps running at
 * full speed) but can't be focused or reached by accessibility services, and gives up the
 * keyboard if it had it.
 */
private fun WebView.setRevealed(revealed: Boolean) {
    importantForAccessibility = if (revealed) {
        View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    } else {
        View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    isFocusable = revealed
    isFocusableInTouchMode = revealed
    if (!revealed && hasFocus()) {
        clearFocus()
        val keyboard = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        keyboard?.hideSoftInputFromWindow(windowToken, 0)
    }
}

/** The colors the clean chat layout uses (`--tt-*` in clean-theme.css). */
private fun ColorScheme.toPageTheme() = PageTheme(
    dark = background.luminance() < DARK_LUMINANCE,
    colors = mapOf(
        "background" to background.toHex(),
        "surface" to surfaceContainerHigh.toHex(),
        // The message field's container; the reasoning bar matches it.
        "surfaceContainerHighest" to surfaceContainerHighest.toHex(),
        "onSurface" to onSurface.toHex(),
        "onSurfaceVariant" to onSurfaceVariant.toHex(),
        "outline" to outline.toHex(),
        "primary" to primary.toHex(),
        "primaryContainer" to primaryContainer.toHex(),
        "onPrimaryContainer" to onPrimaryContainer.toHex(),
        "error" to error.toHex()
    )
)

/** Where messages that begin at [part] of the window's height do so in dp from the page's top edge. [shellTop]: see [ChatStages.shellTop]. */
@Composable
private fun pageTextTop(shellTop: Int, part: Float): Int {
    val density = LocalDensity.current
    val statusBar = (WindowInsets.systemBars.union(WindowInsets.displayCutout).getTop(density) - shellTop).coerceAtLeast(0)
    val fromTop = LocalWindowInfo.current.containerSize.height * part
    return ((fromTop - statusBar) / density.density - ChatChromeHeight.value).roundToInt().coerceAtLeast(0)
}

private fun Rgb.toHex(): String = toColor().toHex()

private fun Color.toHex(): String = "#%06X".format(toArgb() and RGB_MASK)

private const val DARK_LUMINANCE = 0.5f
private const val RGB_MASK = 0xFFFFFF

/** True while this view sits in [activity]'s own window, not in a newer Activity's. */
private fun View.isHostedBy(activity: Activity): Boolean =
    (parent as? View)?.context?.findActivity() === activity

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun View.removeFromParent() {
    (parent as? ViewGroup)?.removeView(this)
}

/** Page states full SillyTavern shows uncovered: the user may act on the page itself there. */
private val PAGE_SHOWN_IN_FULL = setOf(
    PageState.Error(PageError.SignInRequired),
    PageState.Error(PageError.NotStarted),
    PageState.Error(PageError.SetupNeeded)
)
