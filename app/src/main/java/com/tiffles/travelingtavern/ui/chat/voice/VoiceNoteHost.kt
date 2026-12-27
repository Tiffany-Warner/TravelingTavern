package com.tiffles.travelingtavern.ui.chat.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.LifecycleStartEffect
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.showNotConnected
import com.tiffles.travelingtavern.ui.chat.voice.components.FixRecordedTextSheet
import kotlinx.coroutines.launch

/** Whether the app may use the microphone. */
internal fun Context.mayRecord(): Boolean = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/**
 * What the user's voice notes need from the Chat screen: the question for the microphone, short notices, and an end to
 * recording as soon as the bar isn't on view ([isBarShown], or the app isn't). A rotation changes nothing.
 */
@Composable
internal fun VoiceNoteEffects(
    viewModel: VoiceNoteViewModel,
    isBarShown: Boolean,
    snackbarHostState: SnackbarHostState,
    chatFile: () -> String?,
    onSent: () -> Unit,
    onOpenApiConnections: () -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) chatFile()?.let(viewModel::onMicrophoneAllowed)
        else scope.launch { snackbarHostState.askForMicrophoneInSettings(context, resources) }
    }
    val sent by rememberUpdatedState(onSent)
    val openApiConnections by rememberUpdatedState(onOpenApiConnections)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                VoiceNoteEvent.AskForMicrophone -> microphone.launch(Manifest.permission.RECORD_AUDIO)
                VoiceNoteEvent.Sent -> sent()
                // Shown beside this collector, so the next event doesn't wait for a snackbar to go.
                VoiceNoteEvent.NotRecorded -> launch { snackbarHostState.showSnackbar(resources.getString(R.string.own_voice_no_recording)) }
                VoiceNoteEvent.NotConnected -> launch {
                    if (snackbarHostState.showNotConnected(resources) == SnackbarResult.ActionPerformed) openApiConnections()
                }
            }
        }
    }
    LaunchedEffect(isBarShown) { if (!isBarShown) viewModel.onBarHidden() }
    LifecycleStartEffect(viewModel) {
        onStopOrDispose { if (activity?.isChangingConfigurations != true) viewModel.onBarHidden() }
    }
}

/** The sheet that corrects the words of a recording before it is sent to [characterName]. */
@Composable
internal fun FixRecordedTextHost(state: VoiceNoteUiState, characterName: String, viewModel: VoiceNoteViewModel) {
    val kept = state as? VoiceNoteUiState.Kept ?: return
    val text = kept.fixing ?: return
    FixRecordedTextSheet(
        text = text,
        canSave = kept.canSaveFix,
        characterName = characterName,
        onTextChange = viewModel::onFixChange,
        onSave = viewModel::saveFix,
        onDismiss = viewModel::closeFix
    )
}

/** Says that voice notes need the microphone; its button opens the app's page in the phone's settings. */
internal suspend fun SnackbarHostState.askForMicrophoneInSettings(context: Context, resources: Resources) {
    val result = showSnackbar(
        message = resources.getString(R.string.own_voice_needs_microphone),
        actionLabel = resources.getString(R.string.own_voice_open_settings),
        duration = SnackbarDuration.Long
    )
    if (result == SnackbarResult.ActionPerformed) context.openAppSettings()
}

private fun Context.openAppSettings() =
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
