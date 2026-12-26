package com.tiffles.travelingtavern.ui.chat.voice

import android.Manifest
import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteChange
import com.tiffles.travelingtavern.ui.chat.showNotConnected
import com.tiffles.travelingtavern.ui.chat.voice.components.FixTextSheet
import com.tiffles.travelingtavern.ui.chat.voice.components.RecordAgainDialog
import kotlinx.coroutines.launch

/**
 * What opens for the two buttons under the user's own voice notes: the sheet of Fix the text and the question of Record
 * again, which goes on to a new recording with [recorder].
 */
@Composable
internal fun FixVoiceNoteHost(
    viewModel: FixVoiceNoteViewModel,
    recorder: VoiceNoteViewModel,
    snackbarHostState: SnackbarHostState,
    chatFile: () -> String?,
    onReplyAsked: () -> Unit,
    onOpenApiConnections: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.taps.collect { viewModel.onTap(it, isBarInUse = recorder.uiState.value != VoiceNoteUiState.Idle) }
    }
    FixVoiceNoteEffects(viewModel, recorder, snackbarHostState, chatFile, onReplyAsked, onOpenApiConnections)
    when (val shown = state) {
        FixVoiceNoteUiState.Closed -> Unit
        is FixVoiceNoteUiState.FixingText ->
            FixTextSheet(shown, onTextChange = viewModel::onTextChange, onSave = viewModel::save, onDismiss = viewModel::close)
        is FixVoiceNoteUiState.RecordingAgain ->
            RecordAgainDialog(shown, onConfirm = { viewModel.deleteAndRecord(context.mayRecord()) }, onDismiss = viewModel::close)
    }
}

@Composable
private fun FixVoiceNoteEffects(
    viewModel: FixVoiceNoteViewModel,
    recorder: VoiceNoteViewModel,
    snackbarHostState: SnackbarHostState,
    chatFile: () -> String?,
    onReplyAsked: () -> Unit,
    onOpenApiConnections: () -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), viewModel::onMicrophoneAnswer)
    val replyAsked by rememberUpdatedState(onReplyAsked)
    val openApiConnections by rememberUpdatedState(onOpenApiConnections)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                FixVoiceNoteEvent.ReplyAsked -> replyAsked()
                FixVoiceNoteEvent.AskForMicrophone -> microphone.launch(Manifest.permission.RECORD_AUDIO)
                is FixVoiceNoteEvent.Record ->
                    if (mayRecordNow(lifecycle.currentState, chatFile(), event.chatFile)) recorder.start(event.chatFile, mayRecord = true)
                // Shown beside this collector, so the next event doesn't wait for a snackbar to go.
                FixVoiceNoteEvent.BarInUse -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.voice_again_bar_in_use)) }
                FixVoiceNoteEvent.MicrophoneRefused -> launch { snackbarHostState.askForMicrophoneInSettings(context, resources) }
                is FixVoiceNoteEvent.NotDone -> launch { snackbarHostState.showNotDone(resources, event.change, openApiConnections) }
            }
        }
    }
}

/** Never the microphone in the background, or in another chat ([openChatFile]) than the one it was tapped in. */
internal fun mayRecordNow(state: Lifecycle.State, openChatFile: String?, chatFile: String): Boolean =
    state.isAtLeast(Lifecycle.State.STARTED) && openChatFile == chatFile

private suspend fun SnackbarHostState.showNotDone(resources: Resources, change: OwnVoiceNoteChange, onOpenApiConnections: () -> Unit) {
    val message = when (change) {
        OwnVoiceNoteChange.Done -> return
        OwnVoiceNoteChange.NotConnected -> {
            if (showNotConnected(resources) == SnackbarResult.ActionPerformed) onOpenApiConnections()
            return
        }
        OwnVoiceNoteChange.NoReply -> R.string.voice_fix_no_reply
        OwnVoiceNoteChange.Busy -> R.string.chat_reply_busy
        OwnVoiceNoteChange.Loading -> R.string.chat_loading
        OwnVoiceNoteChange.Stale -> R.string.chat_message_changed
        OwnVoiceNoteChange.Failed -> R.string.chat_action_failed
    }
    showSnackbar(resources.getString(message))
}
