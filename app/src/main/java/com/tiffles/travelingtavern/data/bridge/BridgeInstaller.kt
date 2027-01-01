package com.tiffles.travelingtavern.data.bridge

import android.content.Context
import android.util.Log
import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.tiffles.travelingtavern.data.lifecycle.AppForegroundTracker
import com.tiffles.travelingtavern.domain.model.PageState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Connects the WebView to [BridgeRepository]: registers the `TravelingTavern` message
 * listener and the bundled session lease (at document start) for the saved server's origin
 * only, and injects the bridge scripts and the clean theme after each page load. Main thread only.
 */
@Singleton
class BridgeInstaller @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repository: BridgeRepository,
    private val pageMode: PageModeStore,
    private val pageTheme: PageThemeStore,
    private val foreground: AppForegroundTracker
) {
    private var registeredOrigin: String? = null
    private var leaseOrigin: String? = null
    private var leaseScript: ScriptHandler? = null

    /**
     * Bridge scripts, then the clean-theme stylesheet (inert until `tt-clean` is set on the body). The
     * bridge's parts (all of [SCRIPT_ASSETS] but the last) come before bridge.js, which starts them and adds their actions.
     */
    private val scripts: String by lazy(LazyThreadSafetyMode.NONE) {
        val bridge = SCRIPT_ASSETS.joinToString("\n") { readAsset(it) }
        bridge + "\n" + BridgeScript.installStyle(CLEAN_THEME_STYLE_ID, readAsset(CLEAN_THEME_ASSET))
    }

    val isSupported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)

    /** Without document-start scripts the lease can't run before SillyTavern's first request. */
    val isDocumentStartSupported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    /**
     * Allows messages from [origin] (e.g. `http://192.0.2.1:8000`) and nowhere else. Takes
     * effect on the next page load, so call it before loading the server.
     */
    fun registerListener(view: WebView, origin: String) {
        // Checked inline, not through isSupported, so lint's RequiresFeature sees it.
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        if (origin == registeredOrigin) return
        if (registeredOrigin != null) WebViewCompat.removeWebMessageListener(view, LISTENER_NAME)
        try {
            WebViewCompat.addWebMessageListener(view, LISTENER_NAME, setOf(origin)) { _, message, sourceOrigin, isMainFrame, _ ->
                // Frames inside the page (e.g. extension iframes) never speak for SillyTavern.
                val data = message.data
                if (isMainFrame && data != null) repository.onRawMessage(data, server = sourceOrigin.toString())
            }
            registeredOrigin = origin
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Server origin was rejected as a listener rule", e)
            registeredOrigin = null
        }
    }

    /**
     * Injects the bundled `session-lease.js` (APK assets, never the HTTP cache) at document
     * start of every page from [origin], replacing the rule for an earlier origin. Like the
     * listener, it applies from the next navigation, so call it before loading the server.
     * The script itself skips frames and SillyTavern's login page. In the same script and before it
     * runs `compress-saves.js`, so the lease sends its chat saves through that.
     *
     * @return false when the lease couldn't be added: the page must not load as if it were protected.
     */
    fun addLeaseScript(view: WebView, origin: String): Boolean {
        // Checked inline, not through isDocumentStartSupported, so lint's RequiresFeature sees it.
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
        if (origin == leaseOrigin) return true
        leaseScript?.remove()
        leaseScript = null
        leaseOrigin = null
        return try {
            leaseScript = WebViewCompat.addDocumentStartJavaScript(view, documentStartScript(), setOf(origin))
            leaseOrigin = origin
            true
        } catch (e: RuntimeException) {
            // Any failure (a rejected origin rule, a WebView that refuses it) leaves the page without the lease.
            Log.w(TAG, "Couldn't add the session lease at document start", e)
            false
        }
    }

    /** The lease, after the script that compresses chat saves. Without that one saves go out as they are. */
    private fun documentStartScript(): String {
        val compressSaves = try {
            readAsset(COMPRESS_SAVES_ASSET)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't read $COMPRESS_SAVES_ASSET", e)
            ""
        }
        return compressSaves + "\n" + readAsset(LEASE_ASSET)
    }

    /**
     * Runs st-selectors.js, the bridge's parts and bridge.js, installs the clean theme, and re-applies what the
     * page loses on a reload: clean mode, the app's foreground state, its theme colors, the text size, whether
     * emotions show, visual novel mode and the chat background.
     * Safe to run twice: the scripts guard themselves and the style tag is replaced.
     */
    fun injectScripts(view: WebView) {
        if (!isSupported) return
        val state = listOfNotNull(
            BridgeScript.call("setClean", JsonPrimitive(pageMode.cleanMode)),
            BridgeScript.call("setAppState", JsonPrimitive(foreground.isForeground.value)),
            pageTheme.theme?.let(BridgeScript::setTheme),
            pageTheme.textScale?.let(BridgeScript::setTextScale),
            pageTheme.showsEmotions?.let(BridgeScript::setShowEmotions),
            pageTheme.visualNovel?.let(BridgeScript::setVisualNovel),
            pageTheme.hasChatBackground.takeIf { it }?.let(BridgeScript::setChatBackground)
        )
        view.evaluateJavascript((listOf(scripts) + state).joinToString("\n"), null)
    }

    fun onPageStarted() = repository.onPageStarted()

    /** The page's load state, for the lists the bridge keeps across loads. */
    fun onPageState(state: PageState) = repository.onPageState(state)

    /** SillyTavern started in the current page (the bridge reported `ready`). */
    val isReady: StateFlow<Boolean> get() = repository.isReady

    /** SillyTavern's welcome popup holds the current page's start (`setupNeeded`, until `ready`). */
    val setupNeeded: StateFlow<Boolean> get() = repository.setupNeeded

    private fun readAsset(path: String): String =
        appContext.assets.open(path).bufferedReader().use { it.readText() }

    private companion object {
        const val TAG = "BridgeInstaller"
        const val LISTENER_NAME = "TravelingTavern"
        val SCRIPT_ASSETS = listOf("web/st-selectors.js", "web/memory-books.js", "web/memory-questions.js", "web/character-draft.js", "web/character-import.js", "web/continue-chat.js", "web/delete-chat-lorebook.js", "web/app-prompts.js", "web/scene.js", "web/voice-services.js", "web/voice-own.js", "web/voice-fix.js", "web/voice-to-text.js", "web/voice-words.js", "web/voice.js", "web/picture-request.js", "web/picture-routes.js", "web/picture-services.js", "web/picture-ask.js", "web/picture-maker.js", "web/picture-own.js", "web/picture-view.js", "web/picture-offer.js", "web/pictures.js", "web/gallery.js", "web/expressions.js", "web/emotions.js", "web/real-time.js", "web/presets.js", "web/lorebook-import.js", "web/visual-novel.js", "web/chat-place.js", "web/left-open.js", "web/bridge.js")
        const val CLEAN_THEME_ASSET = "web/clean-theme.css"
        const val CLEAN_THEME_STYLE_ID = "tt-clean-theme"
        const val COMPRESS_SAVES_ASSET = "web/compress-saves.js"
        const val LEASE_ASSET = "web/session-lease.js"
    }
}
