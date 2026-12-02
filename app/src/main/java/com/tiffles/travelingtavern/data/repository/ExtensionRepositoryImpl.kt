package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.settings.ExtensionPromptFlag
import com.tiffles.travelingtavern.data.webview.PageReloader
import com.tiffles.travelingtavern.domain.model.session.ExtensionOutcome
import com.tiffles.travelingtavern.domain.model.session.ProjectLinks
import com.tiffles.travelingtavern.domain.repository.ExtensionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ExtensionRepository] through the page (A8, slice 9 Notes; uninstall 1.8b S9): a `bridge.js` command posts to
 * SillyTavern's own extension endpoints with SillyTavern's request headers, gated by the Kotlin
 * pre-check (user-started) and the page's lease. After an install, or an update that pulled
 * something, the WebView's HTTP cache is cleared and the page reloaded ([PageReloader]), so the
 * new extension files load and `leaseInfo` reports the new version. After an uninstall the same
 * reload makes `leaseInfo` report no extension; the one-time prompt is marked shown first, so it
 * never comes back after a deliberate uninstall.
 */
@Singleton
class ExtensionRepositoryImpl internal constructor(
    private val client: BridgeClient,
    private val bridge: BridgeRepository,
    private val page: PageReloader,
    private val promptFlag: ExtensionPromptFlag,
    private val answerTimeoutMs: Long,
    private val uninstallTimeoutMs: Long
) : ExtensionRepository {

    @Inject
    constructor(client: BridgeClient, bridge: BridgeRepository, page: PageReloader, promptFlag: ExtensionPromptFlag) :
        this(client, bridge, page, promptFlag, ANSWER_TIMEOUT_MS, UNINSTALL_TIMEOUT_MS)

    override suspend fun install(): ExtensionOutcome {
        val (sent, answer) = request { id -> client.installExtension(id, installBody()) }
        val outcome = when {
            !sent -> ExtensionOutcome.Refused
            answer?.ok == true -> ExtensionOutcome.Installed
            answer?.status == HTTP_CONFLICT -> ExtensionOutcome.AlreadyInstalled
            else -> ExtensionOutcome.InstallFailed
        }
        return finish("Install", outcome, answer)
    }

    override suspend fun update(): ExtensionOutcome {
        val (sent, answer) = request { id -> client.updateExtension(id, updateBody()) }
        val outcome = when {
            !sent -> ExtensionOutcome.Refused
            answer?.ok != true -> ExtensionOutcome.UpdateFailed
            answer.upToDate == true -> ExtensionOutcome.UpToDate
            else -> ExtensionOutcome.Updated
        }
        return finish("Update", outcome, answer)
    }

    override suspend fun uninstall(): ExtensionOutcome {
        val (sent, answer) = request(uninstallTimeoutMs) { id -> client.uninstallExtension(id, uninstallBody()) }
        val outcome = when {
            !sent -> ExtensionOutcome.Refused
            answer?.ok == true -> ExtensionOutcome.Uninstalled
            answer?.status == HTTP_NOT_FOUND -> ExtensionOutcome.UninstallNotFound
            else -> ExtensionOutcome.UninstallFailed
        }
        if (outcome == ExtensionOutcome.Uninstalled) promptFlag.markShown()
        return finish("Uninstall", outcome, answer)
    }

    /** Sends a command tagged with a new request id and waits for its `extensionResult` (null: no answer in time). */
    private suspend fun request(
        timeoutMs: Long = answerTimeoutMs,
        send: suspend (String) -> Boolean
    ): Pair<Boolean, BridgeMessage.ExtensionResult?> {
        val requestId = UUID.randomUUID().toString()
        var sent = false
        val answer = withTimeoutOrNull(timeoutMs) {
            bridge.messages.sendAndAwait({ send(requestId).also { sent = it } }) {
                it is BridgeMessage.ExtensionResult && it.requestId == requestId
            }
        } as? BridgeMessage.ExtensionResult
        return sent to answer
    }

    private suspend fun finish(
        action: String,
        outcome: ExtensionOutcome,
        answer: BridgeMessage.ExtensionResult?
    ): ExtensionOutcome {
        Log.i(TAG, "$action: $outcome (status ${answer?.status ?: "none"})")
        if (outcome in RELOADING_OUTCOMES) {
            withContext(Dispatchers.Main) { page.clearCacheAndReload() }
        }
        return outcome
    }

    internal companion object {
        /** Per user (no `global`, which needs admin) and **no `branch`**: SillyTavern clones the default branch (A8). */
        fun installBody(): JsonObject = buildJsonObject { put("url", JsonPrimitive(ProjectLinks.EXTENSION_REPO_URL)) }

        /** Per user; SillyTavern pulls the branch it has checked out. */
        fun updateBody(): JsonObject = buildJsonObject { put("extensionName", JsonPrimitive(ProjectLinks.EXTENSION_FOLDER)) }

        /** Per user (no `global`, which needs admin): deletes only this user's copy (1.8b S9). */
        fun uninstallBody(): JsonObject = buildJsonObject { put("extensionName", JsonPrimitive(ProjectLinks.EXTENSION_FOLDER)) }

        private val RELOADING_OUTCOMES =
            setOf(ExtensionOutcome.Installed, ExtensionOutcome.Updated, ExtensionOutcome.Uninstalled)

        /** An uninstall is a local folder removal: 30 s is plenty (1.8b S9). */
        private const val UNINSTALL_TIMEOUT_MS = 30_000L
        private const val HTTP_NOT_FOUND = 404
        private const val TAG = "ExtensionRepository"
        private const val HTTP_CONFLICT = 409

        /** SillyTavern answers after its `git clone` or `pull` from GitHub, which can take a while. */
        private const val ANSWER_TIMEOUT_MS = 90_000L
    }
}
