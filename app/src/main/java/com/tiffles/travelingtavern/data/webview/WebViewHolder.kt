package com.tiffles.travelingtavern.data.webview

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.graphics.Color
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import com.tiffles.travelingtavern.BuildConfig
import com.tiffles.travelingtavern.data.bridge.BridgeInstaller
import com.tiffles.travelingtavern.data.lifecycle.AppRestarter
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.repository.ServerConfigRepositoryImpl
import com.tiffles.travelingtavern.data.settings.ServerCredentials
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.LocalNetworkAccess
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Owns the app's single WebView. It is created once, on first use, and lives for the whole
 * process: screens attach and detach it, so switching screens or rotating never reloads
 * SillyTavern. Everything here must be called on the main thread.
 */
@Singleton
class WebViewHolder @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repository: ServerConfigRepositoryImpl,
    private val bridge: BridgeInstaller,
    private val lease: LeaseStateStore,
    private val restarter: AppRestarter,
    private val localNetwork: LocalNetworkAccess,
    @ApplicationScope private val scope: CoroutineScope
) : PageReloader {
    // The WebView holds this wrapper, not an Activity, so no Activity can leak through it.
    private val contextWrapper = MutableContextWrapper(appContext)
    private val tracker = PageStateTracker()
    private val watchdog = Watchdog(scope, Watchdog.LOAD_TIMEOUT)
    private val readyWatchdog = Watchdog(scope, Watchdog.START_TIMEOUT)
    private val historyReset = HistoryReset()

    private val _canGoBack = MutableStateFlow(false)

    private var serverBaseUrl: String? = null
    private var credentials: ServerCredentials? = null
    private var loadedBaseUrl: String? = null

    /**
     * Counts the loads the app starts (start, Retry, a settings change), not the page's own reloads
     * or takeovers: lets a one-time recovery tell "already tried for this load" apart.
     */
    var appLoadCount = 0
        private set
    private var pendingLoad: View.OnLayoutChangeListener? = null

    /** Continue without protection: loads skip the lease for the rest of this process. */
    private var withoutLease = false

    /**
     * A reload the app didn't start through [load] was asked for (the app's [reload], the page's own
     * lease reloads) and its page hasn't started yet. Until it starts the page state stays what it
     * was, so [startWatchdog] needs this to know the reload is still pending.
     */
    private var reloadPending = false

    private val chromeClient = TavernWebChromeClient(
        serverBaseUrl = { serverBaseUrl },
        isTakeoverReload = { lease.isTakeoverReload }
    )
    private val webViewClient = TavernWebViewClient(
        tracker = tracker,
        serverBaseUrl = { serverBaseUrl },
        credentials = { credentials },
        onPageStarting = {
            reloadPending = false
            bridge.onPageStarted()
            readyWatchdog.cancel()
            startWatchdog()
        },
        onServerAnswered = {
            watchdog.cancel()
            watchForEnd()
        },
        onPageLoaded = { view, url ->
            bridge.injectScripts(view)
            serverBaseUrl?.let { if (isSameServer(url = url, baseUrl = it)) watchForStart() }
            // The finished page's own URL: view.url may already name a load that hasn't committed.
            if (historyReset.shouldClearOnFinish(url) || isFirstPageAfterSignIn(url, previousUrl(view), serverBaseUrl)) {
                view.clearHistory()
            }
            updateCanGoBack(view)
            logHistory(view)
        },
        onHistoryChanged = ::updateCanGoBack,
        onRendererGone = ::onRendererGone
    )

    val pageState: StateFlow<PageState> = tracker.state

    val canGoBack: StateFlow<Boolean> = _canGoBack.asStateFlow()

    private val _filesNotSaved = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits when the page starts a download (an export): the WebView saves no files by itself, and says nothing. */
    val filesNotSaved: SharedFlow<Unit> = _filesNotSaved.asSharedFlow()

    val webView: WebView by lazy(LazyThreadSafetyMode.NONE) {
        createWebView().also {
            observeServerConfig(it)
            observeSillyTavernStart()
            observePageState()
            observeUnreachable()
            observeReloadPending()
        }
    }

    /** Lends the WebView the Activity it is shown in (needed for dialogs, pickers, theming). */
    fun attach(activity: Activity, host: WebViewHost) {
        contextWrapper.baseContext = activity
        chromeClient.host = host
    }

    /** Guarded so a late detach from a destroyed Activity can't undo the new one's attach. */
    fun detach(activity: Activity, host: WebViewHost) {
        if (contextWrapper.baseContext === activity) contextWrapper.baseContext = appContext
        if (chromeClient.host === host) chromeClient.host = null
    }

    fun retry() {
        serverBaseUrl?.let { load(webView, it) }
    }

    /** Reloads the page, e.g. to finish a takeover (`reloadPending`). */
    fun reload() {
        webView.reload()
        onReloadRequested()
    }

    /**
     * The page is reloading without [load] (the app's [reload], or the page's own lease reload): the
     * same 15 s limit as a load, so a server that never answers ends on the page error instead of
     * the scrim staying up. Each request starts the full limit again; [restart] false (the page's
     * `reloadPending` report, which follows a request) only arms it when nothing is waiting yet.
     */
    fun onReloadRequested(restart: Boolean = true) {
        if (reloadPending && !restart) return
        reloadPending = true
        startWatchdog()
    }

    /**
     * After an extension install or update: drops the HTTP cache so the page loads the new
     * extension files, then reloads. Only the cache: never cookies (the SillyTavern session) or web
     * storage (`sessionStorage` holds the lease's tab id, `localStorage` SillyTavern's own data).
     */
    override fun clearCacheAndReload() {
        webView.clearCacheOnlyAndReload()
        onReloadRequested()
    }

    /**
     * No document-start support and the user chose to continue anyway: loads SillyTavern
     * without the lease. Process only, so the next launch asks again.
     */
    fun continueWithoutLease() {
        Log.w(TAG, "Continuing without the session lease for this launch")
        withoutLease = true
        lease.onContinueWithoutProtection()
        retry()
    }

    /** Back within the saved server only; never to a page of another server. */
    fun goBack() {
        if (canGoBackWithin(previousUrl(webView), serverBaseUrl)) {
            webView.goBack()
        } else {
            // canGoBack was stale (e.g. the server changed with no navigation since): turn the back
            // handler off so the next Back leaves the screen instead of being swallowed.
            updateCanGoBack(webView)
        }
    }

    private fun updateCanGoBack(view: WebView) {
        _canGoBack.value = canGoBackWithin(previousUrl(view), serverBaseUrl)
    }

    /** The URL of the history entry before the current one, or null when there is none. */
    private fun previousUrl(view: WebView): String? {
        val list = view.copyBackForwardList()
        val previous = list.currentIndex - 1
        return if (previous >= 0) list.getItemAtIndex(previous)?.url else null
    }

    /** Call when the app goes to the background so the session survives a process kill. */
    fun flushCookies() {
        CookieManager.getInstance().flush()
    }

    fun onFileChooserResult(resultCode: Int, data: Intent?) =
        chromeClient.onFileChooserResult(resultCode, data)

    fun onPermissionsResult(granted: Map<String, Boolean>) =
        chromeClient.onPermissionsResult(granted)

    // SillyTavern is a JavaScript app; the WebView only ever shows the user's own server.
    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        CookieManager.getInstance().setAcceptCookie(true)
        return WebView(contextWrapper).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            // A blank WebView paints white — over the status bar too, in dark theme. Let the
            // app background show until SillyTavern paints its own.
            setBackgroundColor(Color.TRANSPARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = this@WebViewHolder.webViewClient
            webChromeClient = chromeClient
            setDownloadListener { _, _, _, _, _ -> _filesNotSaved.tryEmit(Unit) }
        }
    }

    /**
     * Loads the saved server when the WebView is created and again only if its URL changes.
     * A changed login while the page is in an error state (other than SillyTavern's sign-in page or its
     * welcome popup) also retries, so fixing it on Connect recovers without a manual Retry. So does saving the *same* settings
     * again (which changes nothing in the store): with the page in an error state, Save on
     * Connect means "try this server now".
     */
    private fun observeServerConfig(view: WebView) {
        scope.launch {
            repository.observe().collect { config ->
                serverBaseUrl = config?.baseUrl
                updateCanGoBack(view)
                val login = repository.credentials()
                val error = (pageState.value as? PageState.Error)?.error
                val loadAgain = loadsAgainOnSettingsWrite(
                    addressChanged = config?.baseUrl != loadedBaseUrl,
                    loginChanged = login != credentials,
                    error = error
                )
                credentials = login
                val baseUrl = config?.baseUrl ?: return@collect
                if (loadAgain) load(view, baseUrl)
            }
        }
        scope.launch {
            repository.saves.collect {
                // Read the store, not serverBaseUrl: this can arrive before the observer above
                // has seen a changed address. load() records it, so the observer won't load twice.
                val baseUrl = repository.baseUrl() ?: return@collect
                if (pageState.value is PageState.Error) load(view, baseUrl)
            }
        }
    }

    private fun load(view: WebView, baseUrl: String) {
        loadedBaseUrl = baseUrl
        appLoadCount++
        readyWatchdog.cancel()
        // A reload's limit must not end this load before it is even sent (it may wait for a size).
        watchdog.cancel()
        reloadPending = false
        tracker.onLoadRequested()
        if (!bridge.isSupported) {
            tracker.onLoadFailed(PageError.WebViewOutdated)
            return
        }
        if (!withoutLease && !bridge.isDocumentStartSupported) {
            Log.w(TAG, "WebView lacks document-start scripts; SillyTavern not loaded")
            onNoDocumentStart()
            return
        }
        view.doOnNonZeroSize {
            // The listener and the lease only take effect on the next navigation, so register them first.
            bridge.registerListener(view, origin = baseUrl)
            if (!withoutLease && !bridge.addLeaseScript(view, origin = baseUrl)) {
                onNoDocumentStart()
                return@doOnNonZeroSize
            }
            historyReset.onLoad(baseUrl)
            view.loadUrl(baseUrl)
            startWatchdog()
        }
    }

    /**
     * The lease can't run before SillyTavern's first request, so the page isn't loaded. The
     * scrim offers updating the WebView or continuing without protection.
     */
    private fun onNoDocumentStart() {
        lease.onDocumentStartUnsupported()
    }

    /**
     * SillyTavern starting late (after [readyWatchdog] ran out) clears its "didn't start" error. Its
     * welcome popup stops this load's timer and says where to answer it; starting clears that too.
     */
    private fun observeSillyTavernStart() {
        scope.launch {
            bridge.isReady.collect { ready -> if (ready) tracker.onSillyTavernStarted() }
        }
        scope.launch {
            bridge.setupNeeded.collect { needed ->
                if (!needed) return@collect
                readyWatchdog.cancel()
                tracker.onSetupNeeded()
            }
        }
    }

    /** Lets the bridge drop the signed-in account's lists when the page reaches the sign-in page. */
    private fun observePageState() {
        scope.launch { pageState.collect(bridge::onPageState) }
    }

    /** A server that didn't answer may only be missing Android's local network permission, e.g. after the update to Android 17. */
    private fun observeUnreachable() {
        scope.launch {
            pageState.collectLatest { state ->
                val baseUrl = loadedBaseUrl
                if (state != PageState.Error(PageError.Unreachable) || baseUrl == null) return@collectLatest
                if (localNetwork.isMissingFor(baseUrl)) tracker.onLocalNetworkBlocked()
            }
        }
    }

    /**
     * The page asked for a reload that hasn't happened 2.5 s later (`reloadPending`): Use here, Take
     * over anyway and a return reload only after their claim, so this is where those reloads get the
     * time limit.
     */
    private fun observeReloadPending() {
        scope.launch {
            lease.status.collect { status ->
                if ((status as? LeaseStatus.Parked)?.reason == ParkReason.ReloadPending) onReloadRequested(restart = false)
            }
        }
    }

    /**
     * A page that began to load but whose connection went dead says so instead of loading forever. Nothing is
     * cut off: it may still come. Its end replaces this timer with [watchForStart].
     */
    private fun watchForEnd() {
        if (pageState.value != PageState.Loading) return
        readyWatchdog.start {
            Log.w(TAG, "The page began to load and hasn't finished")
            tracker.onSlow()
        }
    }

    /** A page that loaded but never started SillyTavern says so instead of loading forever. */
    private fun watchForStart() {
        readyWatchdog.start {
            val setupNeeded = bridge.setupNeeded.value
            // The popup is still open but the page state lost it (a second finish of the same page): show it again.
            if (setupNeeded) tracker.onSetupNeeded()
            if (isNotStarted(pageState.value, bridgeReady = bridge.isReady.value, setupNeeded = setupNeeded, lease = lease.status.value)) {
                Log.w(TAG, "SillyTavern didn't start in the loaded page")
                tracker.onNotStarted()
            }
        }
    }

    /**
     * Gives up on a load the server never answers, instead of waiting ~2 min (or, on a server that
     * accepts the connection and never answers, for good) for the WebView. Only the page state
     * changes: a page error already hides the lease scrim, and the next page start resets the lease.
     */
    private fun startWatchdog() {
        watchdog.start {
            val giveUp = shouldGiveUp(pageState.value, reloadPending = reloadPending, progress = webView.progress)
            reloadPending = false
            if (!giveUp) return@start
            Log.w(TAG, "Page load gave up: no answer from the server")
            webView.stopLoading()
            tracker.onLoadFailed(PageError.Unreachable)
        }
    }

    /**
     * The page's renderer is gone, so this WebView can't be used again, and it lives for the whole
     * process: drop it and start the app over (fresh activity and WebView). The lease still names
     * the dead page, so the new one parks with Use here, as after any process kill.
     */
    private fun onRendererGone(view: WebView, didCrash: Boolean, priorityAtExit: Int) {
        val why = if (didCrash) "crashed" else "was killed by the system (priority at exit $priorityAtExit)"
        Log.e(TAG, "WebView renderer $why: restarting the app")
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
        flushCookies()
        restarter.restart()
    }

    /** Debug builds only: the WebView's back history (size, current index, origins). */
    private fun logHistory(view: WebView) {
        if (!BuildConfig.DEBUG) return
        val list = view.copyBackForwardList()
        val origins = (0 until list.size).map { i -> list.getItemAtIndex(i)?.url?.let(::originOf) }
        Log.d(TAG, "History: size=${list.size} current=${list.currentIndex} origins=$origins")
    }

    private fun originOf(url: String): String =
        url.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}:${it.port}" } ?: "(not http)"

    private companion object {
        const val TAG = "WebViewHolder"
    }

    /**
     * Runs [action] once the view has a real size. A page that starts loading in a
     * zero-sized WebView keeps every CSS viewport unit (vh, dvh, svh) at 0 even after the
     * view grows, which collapses SillyTavern's `height: 100dvh` layout.
     */
    private fun View.doOnNonZeroSize(action: () -> Unit) {
        pendingLoad?.let(::removeOnLayoutChangeListener)
        pendingLoad = null
        if (width > 0 && height > 0) {
            action()
            return
        }
        val listener = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View, left: Int, top: Int, right: Int, bottom: Int,
                oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
            ) {
                if (right - left <= 0 || bottom - top <= 0) return
                v.removeOnLayoutChangeListener(this)
                pendingLoad = null
                action()
            }
        }
        pendingLoad = listener
        addOnLayoutChangeListener(listener)
    }
}
