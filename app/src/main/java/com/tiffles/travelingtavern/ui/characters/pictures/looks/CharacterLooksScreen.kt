package com.tiffles.travelingtavern.ui.characters.pictures.looks

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import com.tiffles.travelingtavern.ui.characters.create.draft.components.BlockerLine
import com.tiffles.travelingtavern.ui.characters.create.draft.components.DraftFailureLine
import com.tiffles.travelingtavern.ui.characters.create.draft.components.WritingContent
import com.tiffles.travelingtavern.ui.chat.pictures.momentTextRes
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.TextWithInfo
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.settings.voice.components.Hint
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerError
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Looks screen's taps, grouped so previews and tests stay readable. */
data class CharacterLooksActions(
    val onBack: () -> Unit = {},
    val onText: (String) -> Unit = {},
    val onWrite: () -> Unit = {},
    val onReplace: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onCloseDialog: () -> Unit = {},
    val onOpenApiConnections: () -> Unit = {},
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

/** Picture settings of a character → Looks in pictures. Closes once it is saved. */
@Composable
fun CharacterLooksScreen(
    onBack: () -> Unit,
    onOpenApiConnections: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: CharacterLooksViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnBack by rememberUpdatedState(onBack)
    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) { viewModel.closed.collect { currentOnBack() } }
    CharacterLooksContent(
        uiState = uiState,
        actions = CharacterLooksActions(
            onBack = viewModel::back,
            onText = viewModel::setText,
            onWrite = viewModel::writeForMe,
            onReplace = viewModel::replace,
            onStop = viewModel::stop,
            onSave = viewModel::save,
            onDiscard = viewModel::discard,
            onCloseDialog = viewModel::closeDialog,
            onOpenApiConnections = onOpenApiConnections,
            serverError = VoiceServerErrorActions(viewModel::retryPage, onOpenServerSettings, onOpenFullSillyTavern)
        )
    )
}

@Composable
fun CharacterLooksContent(uiState: CharacterLooksUiState, actions: CharacterLooksActions, modifier: Modifier = Modifier) {
    val isShown = !uiState.isLoading && uiState.error == null
    VoicePage(
        title = stringResource(R.string.looks_title),
        onBack = actions.onBack,
        modifier = if (uiState.writing != null) modifier.keepScreenOn() else modifier,
        bottomBar = { if (isShown) SaveBar(uiState, actions.onSave) }
    ) {
        when {
            uiState.error != null -> VoiceServerError(uiState.error, actions.serverError)
            uiState.isLoading -> VoiceLoading()
            else -> Fields(uiState, actions)
        }
    }
    LooksDialogs(uiState.dialog, actions)
}

@Composable
private fun SaveBar(state: CharacterLooksUiState, onSave: () -> Unit) = FormBottomBar {
    state.problem?.let {
        ErrorLine(
            stringResource(if (it == PictureChange.Newer) R.string.app_prompt_newer else R.string.voice_save_failed),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
    Button(onClick = onSave, enabled = state.canSave, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        if (state.isSaving) CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.voice_save))
    }
}

@Composable
private fun Fields(state: CharacterLooksUiState, actions: CharacterLooksActions) {
    var showsInfo by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Hint(stringResource(R.string.looks_only_pictures, state.name))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextWithInfo(
                text = stringResource(R.string.your_selfie_looks),
                infoLabel = stringResource(R.string.looks_info_label),
                onInfo = { showsInfo = true },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Hint(stringResource(R.string.looks_detail))
            LongTextField(
                value = state.text,
                onValueChange = actions.onText,
                label = stringResource(R.string.your_selfie_looks),
                showLabel = false,
                minLines = LOOKS_LINES,
                maxLength = PictureSettings.MAX_LOOKS,
                readOnly = !state.canEdit,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.writing != null) WritingContent(state.writing.takingLong, actions.onStop) else WriteForMe(state, actions)
        }
    }
    if (showsInfo) {
        InfoSheet(
            title = stringResource(R.string.your_selfie_looks),
            paragraphs = listOf(R.string.looks_info_what, R.string.looks_info_clothes).map { AnnotatedString(stringResource(it)) },
            onDismiss = { showsInfo = false }
        )
    }
}

@Composable
private fun WriteForMe(state: CharacterLooksUiState, actions: CharacterLooksActions) {
    state.failure?.let { DraftFailureLine(it, actions.onOpenApiConnections, text = stringResource(it.looksTextRes())) }
    OutlinedButton(
        onClick = actions.onWrite,
        enabled = state.canWrite,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        Text(stringResource(R.string.looks_write))
    }
    // The failure already says the same about the connection.
    val saidAbove = state.blocker == DraftBlocker.NotConnected && state.failure?.cause == DraftFailureCause.NotConnected
    if (state.blocker != null && !saidAbove) {
        BlockerLine(state.blocker, actions.onOpenApiConnections)
    } else {
        Text(
            stringResource(R.string.looks_write_cost),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Draft with AI's words for a failure, except where those are about the parts of a character or about the chat. */
@StringRes
private fun DraftFailure.looksTextRes(): Int = when {
    cause == DraftFailureCause.Unknown && serviceWords != null -> R.string.draft_failed
    cause == DraftFailureCause.Refused -> R.string.looks_failed_refused
    else -> cause.momentTextRes()
}

@Composable
private fun LooksDialogs(dialog: LooksDialog?, actions: CharacterLooksActions) = when (dialog) {
    LooksDialog.Discard -> DiscardChangesDialog(
        title = stringResource(R.string.discard_changes_title),
        onDiscard = actions.onDiscard,
        onKeepEditing = actions.onCloseDialog
    )
    LooksDialog.Replace -> ConfirmDialog(
        title = stringResource(R.string.looks_replace_title),
        message = stringResource(R.string.looks_replace_message),
        confirmLabel = stringResource(R.string.looks_replace),
        onConfirm = actions.onReplace,
        onDismiss = actions.onCloseDialog
    )
    null -> Unit
}

private const val LOOKS_LINES = 3

private val previewState = CharacterLooksUiState(
    name = "Ivy",
    isLoading = false,
    text = "Curly dark red hair in a messy bun, green eyes, freckles, round tortoiseshell glasses. Soft build.",
    hasDescription = true
)

@Composable
private fun LooksPreview(state: CharacterLooksUiState) = TravelingTavernTheme { CharacterLooksContent(state, CharacterLooksActions()) }

@Preview(name = "Looks · light", showBackground = true)
@Preview(name = "Looks · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterLooksPreview() = LooksPreview(previewState)

@Preview(name = "Writing", showBackground = true)
@Composable
private fun CharacterLooksWritingPreview() = LooksPreview(previewState.copy(text = "", writing = LooksWriting()))

@Preview(name = "Failed, large font", showBackground = true, fontScale = 2f)
@Composable
private fun CharacterLooksFailedPreview() =
    LooksPreview(previewState.copy(failure = DraftFailure(DraftFailureCause.Refused, "maximum context length is 8192 tokens")))
