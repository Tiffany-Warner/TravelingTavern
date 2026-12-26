package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReloadWait
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reloads the SillyTavern page after a write of one of Memory Books' prompt files (summary or side
 * prompts), so Memory Books reads the new file, but only when nothing would be lost: no reply running or waiting for its save, no memory being made,
 * no Review memory open, no chat save, no message open in SillyTavern's editor. The app's own
 * state covers the first three; the page answers for the rest (`awaitReloadable`). Each wait ends
 * on an event, never a timer of its own.
 *
 * The reload is the page's normal reload as the lease holder. A page that is parked, loading or
 * unreachable isn't reloaded: its next load reads the new text. Saves close together make one
 * reload; a save during a reload makes another. Nothing here blocks the user, and a reload that
 * doesn't finish falls back to the page's own load limit and Retry.
 */
@Singleton
class PromptReloader @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val memoryBooks: MemoryBooksRepository,
    private val page: PageRepository,
    private val lease: LeaseStateStore,
    @ApplicationScope scope: CoroutineScope
) {
    private val _state = MutableStateFlow<PromptReload>(PromptReload.Idle)
    val state: StateFlow<PromptReload> = _state.asStateFlow()

    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val nextRequestId = AtomicLong()

    init {
        scope.launch {
            for (request in requests) {
                // Saves close together make one reload.
                while (withTimeoutOrNull(SETTLE) { requests.receive() } != null) Unit
                reloadWhenSafe()
            }
        }
    }

    /** A prompt was (or may have been) written: reload the page once nothing would be lost. */
    fun request() {
        // A reload already running started before this write; the request makes another one after it.
        // A wait already shown stays: its reason holds this write too.
        val now = _state.value
        if (now != PromptReload.Reloading && now !is PromptReload.Waiting) show(PromptReload.Pending)
        requests.trySend(Unit)
    }

    private suspend fun reloadWhenSafe() {
        while (true) {
            val blocker = appBlockers().onEach { it?.let(::show) }
                .first { it == null || it == PromptReload.NextLoad }
            if (blocker == PromptReload.NextLoad) return waitForNextLoad()
            when (pageCheck()) {
                PageCheck.Reloadable -> Unit
                PageCheck.Blocked -> continue
                PageCheck.FreshPage -> return show(PromptReload.Idle)
                PageCheck.NotSent -> return waitForNextLoad()
            }
            if (appBlockers().first() != null) continue
            // A save that came in before the reload starts is covered by it.
            requests.tryReceive()
            show(PromptReload.Reloading)
            // A slow load past the page-ready bound still reads the new text once it is ready.
            if (page.reloadPage()) show(PromptReload.Idle) else waitForNextLoad()
            return
        }
    }

    /**
     * What keeps the reload waiting that the app itself sees, or null: the page not usable
     * ([PromptReload.NextLoad]: not ready or parked), a reply, a memory job, an open review.
     */
    private fun appBlockers(): Flow<PromptReload?> =
        combine(bridge.isReady, lease.status, bridge.generating, memoryBooks.jobs, memoryBooks.preview) { ready, status, generating, jobs, preview ->
            when {
                !ready || status is LeaseStatus.Parked -> PromptReload.NextLoad
                generating -> PromptReload.Waiting(PromptReloadWait.Reply)
                jobs.any { it.state == MemoryJobState.Making || it.state == MemoryJobState.Waiting } -> PromptReload.Waiting(PromptReloadWait.Memory)
                preview != null -> PromptReload.Waiting(PromptReloadWait.Review)
                else -> null
            }
        }

    private enum class PageCheck { Reloadable, Blocked, FreshPage, NotSent }

    /**
     * Asks the page to answer once a reload would lose nothing, showing its reason meanwhile. Ends
     * early when the app sees a blocker again, or a fresh page reports ready (it reads the new text).
     */
    private suspend fun pageCheck(): PageCheck = coroutineScope {
        val id = "rl${nextRequestId.incrementAndGet()}"
        val result = CompletableDeferred<PageCheck>()
        // Listening before the command goes out, so a quick answer can't slip past.
        val listen = launch(start = CoroutineStart.UNDISPATCHED) {
            bridge.messages.collect { message ->
                when {
                    message is BridgeMessage.Reloadable && message.requestId == id -> result.complete(PageCheck.Reloadable)
                    message is BridgeMessage.ReloadWaiting && message.requestId == id && message.reason == REASON_FAILED ->
                        result.complete(PageCheck.NotSent)
                    message is BridgeMessage.ReloadWaiting && message.requestId == id ->
                        waitReason(message.reason)?.let { show(PromptReload.Waiting(it)) }
                    message is BridgeMessage.Ready -> result.complete(PageCheck.FreshPage)
                }
            }
        }
        val watch = launch {
            appBlockers().first { it != null }
            result.complete(PageCheck.Blocked)
        }
        if (!client.awaitReloadable(id)) result.complete(PageCheck.NotSent)
        result.await().also {
            listen.cancel()
            watch.cancel()
            Log.d(TAG, "Page check: $it")
        }
    }

    /**
     * The page isn't usable now: shows the next-load line while it is still loading, and clears it
     * once the page is ready and holds the lease (it has loaded afresh), ends parked or shows an
     * error page. Use here and Retry reload the page, so Memory Books reads the new text then.
     * States, not events, so a change that came meanwhile isn't missed; no timer of its own.
     */
    private suspend fun waitForNextLoad() {
        show(PromptReload.NextLoad)
        combine(appBlockers(), lease.status, page.pageState) { blocker, status, pageState ->
            blocker != PromptReload.NextLoad || status is LeaseStatus.Parked || pageState is PageState.Error
        }.first { it }
        show(PromptReload.Idle)
    }

    private fun show(reload: PromptReload) {
        if (_state.value != reload) Log.d(TAG, "Prompt reload: $reload")
        _state.value = reload
    }

    private fun waitReason(reason: String): PromptReloadWait? = when (reason) {
        "reply" -> PromptReloadWait.Reply
        "edit" -> PromptReloadWait.Edit
        "memory" -> PromptReloadWait.Memory
        "picture" -> PromptReloadWait.Picture
        else -> null
    }

    internal companion object {
        private const val TAG = "PromptReloader"

        /** The page's own check failed: no reload, the next load reads the new text. */
        private const val REASON_FAILED = "failed"

        /** How long a save waits for another before the reload: a few quick saves make one reload. */
        val SETTLE = 2.seconds
    }
}
