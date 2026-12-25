package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeReply
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.presets.TextRules
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.presets.PresetNameError
import com.tiffles.travelingtavern.domain.model.presets.PresetRename
import com.tiffles.travelingtavern.domain.model.presets.PresetSwitch
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.presets.SavedRules
import com.tiffles.travelingtavern.domain.model.presets.UnsavedChanges
import com.tiffles.travelingtavern.domain.repository.PresetRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** [PresetRepository] backed by the JS bridge (`presets.js`). */
@Singleton
class PresetRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val holder: WebViewHolder
) : PresetRepository {

    override val presets: Flow<Presets?> = bridge.presets

    override val pageState: Flow<PageState> = holder.pageState

    override fun retry() = holder.retry()

    override suspend fun refresh(): Boolean {
        // A page that takes long to load has its own limits.
        bridge.isReady.first { it }
        return withTimeoutOrNull(READ_LIMIT) {
            bridge.messages.sendAndAwait({ client.requestPresets() }) { it is BridgeMessage.Presets }
        } != null
    }

    override suspend fun use(name: String, changes: UnsavedChanges?): PresetSwitch {
        val limit = if (changes == UnsavedChanges.SaveCopy) SWITCH_LIMIT + COPY_LIMIT else SWITCH_LIMIT
        val reply = request(limit) { client.selectPreset(it, name, changes?.wireName()) }
        val answer = when (reply) {
            BridgeReply.TimedOut -> return PresetSwitch.Failed
            is BridgeReply.Answered -> reply.message ?: return PresetSwitch.Refused
        } as? BridgeMessage.PresetResult
        return when {
            answer?.ok == true -> PresetSwitch.Done
            answer?.error == "unsaved" -> PresetSwitch.HasUnsavedChanges
            answer?.error == "copyFailed" -> PresetSwitch.CopyFailed
            else -> PresetSwitch.Failed
        }
    }

    override suspend fun rename(name: String, newName: String): PresetRename {
        val reply = request(RENAME_LIMIT) { client.renamePreset(it, name, newName) }
        val answer = when (reply) {
            BridgeReply.TimedOut -> null
            is BridgeReply.Answered -> reply.message ?: return PresetRename.Refused
        } as? BridgeMessage.PresetResult
        return when {
            answer == null -> renameOutcome(name, newName)
            answer.ok -> PresetRename.Done
            else -> when (answer.error) {
                "empty" -> PresetRename.NameRefused(PresetNameError.Empty)
                "taken" -> PresetRename.NameRefused(PresetNameError.Taken)
                "same" -> PresetRename.NameRefused(PresetNameError.OnlyCaseOrAccents)
                "both" -> PresetRename.BothThere
                "unsure" -> renameOutcome(name, newName)
                else -> PresetRename.Failed
            }
        }
    }

    /** How a rename without a clear answer ended, from the names SillyTavern has now. Never tries it again. */
    private suspend fun renameOutcome(name: String, newName: String): PresetRename {
        val reply = request(READ_LIMIT) { client.requestRenameOutcome(it, name, newName) }
        val names = ((reply as? BridgeReply.Answered)?.message as? BridgeMessage.PresetNames)?.takeIf { it.ok }
        return when {
            names == null -> PresetRename.Unknown
            names.hasOld && names.hasNew -> PresetRename.BothThere
            names.hasOld -> PresetRename.Failed
            names.hasNew -> PresetRename.Done
            else -> PresetRename.Unknown
        }
    }

    override suspend fun rules(name: String): SavedRules {
        val reply = request(READ_LIMIT) { client.requestPresetRules(it, name) }
        val answer = ((reply as? BridgeReply.Answered)?.message as? BridgeMessage.PresetRules)?.takeIf { it.ok } ?: return SavedRules.Failed
        return SavedRules.Read(withContext(Dispatchers.Default) { TextRules.of(answer.rules) })
    }

    override suspend fun setRules(name: String, on: Boolean): Boolean {
        val reply = request(READ_LIMIT) { client.setPresetRules(it, name, on) }
        return ((reply as? BridgeReply.Answered)?.message as? BridgeMessage.PresetResult)?.ok == true
    }

    /**
     * Sends a tagged request once the page is ready; a refusal answers null. A page that starts again has
     * forgotten the request, so its `ready` ends the wait too.
     */
    private suspend fun request(limit: Duration, send: suspend (requestId: String) -> Boolean): BridgeReply {
        val requestId = UUID.randomUUID().toString()
        val reply = withTimeoutOrNull(limit) {
            bridge.isReady.first { it }
            BridgeReply.Answered(
                bridge.messages.sendAndAwait({ send(requestId) }) { it == BridgeMessage.Ready || it.requestId() == requestId }
            )
        } ?: BridgeReply.TimedOut
        if (reply == BridgeReply.TimedOut) Log.w(TAG, "No answer to a presets request within $limit")
        return reply
    }

    private fun BridgeMessage.requestId(): String? = when (this) {
        is BridgeMessage.PresetResult -> requestId
        is BridgeMessage.PresetNames -> requestId
        is BridgeMessage.PresetRules -> requestId
        else -> null
    }

    private fun UnsavedChanges.wireName(): String = when (this) {
        UnsavedChanges.SaveCopy -> "keep"
        UnsavedChanges.Drop -> "drop"
    }

    internal companion object {
        private const val TAG = "PresetRepository"
        val READ_LIMIT = 15.seconds
        val SWITCH_LIMIT = 20.seconds

        /** On top of [SWITCH_LIMIT], for saving the copy before the switch. */
        val COPY_LIMIT = 20.seconds

        /** Longer than the page's own 28 s, after which it stops by itself. */
        val RENAME_LIMIT = 30.seconds
    }
}
