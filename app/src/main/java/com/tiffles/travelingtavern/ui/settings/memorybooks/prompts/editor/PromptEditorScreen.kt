package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.editor

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReloadWait
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.settings.memorybooks.previewSetup
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.PromptAction
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.PromptConfirmDialog
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.PromptMenu
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.UsePromptSheet
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.promptReloadLine
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.usedByLine
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.previewPrompts
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The prompt editor's taps, grouped so previews and tests stay readable. */
data class PromptEditorActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onName: (String) -> Unit = {},
    val onText: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onSaveAnyway: () -> Unit = {},
    val onCancelJson: () -> Unit = {},
    val onMakeCopy: () -> Unit = {},
    val onAction: (PromptAction) -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onCancelConfirm: () -> Unit = {},
    val onUseIn: (MemoryBooksProfile) -> Unit = {},
    val onCloseUse: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onKeepEditing: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {},
    val onOverwrite: () -> Unit = {},
    val onCancelOverwrite: () -> Unit = {}
)

@Composable
fun PromptEditorScreen(
    onBack: () -> Unit,
    onOpenCopy: (key: String) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: PromptEditorViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val reload by viewModel.reload.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failed = stringResource(R.string.mb_prompts_action_failed)
    val unreadable = stringResource(R.string.mb_prompts_unreadable)
    val gone = stringResource(R.string.mb_prompts_gone)
    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                PromptEditorEvent.Done -> onBack()
                PromptEditorEvent.Failed -> snackbar.showSnackbar(failed)
                PromptEditorEvent.Unreadable -> snackbar.showSnackbar(unreadable)
                PromptEditorEvent.Gone -> snackbar.showSnackbar(gone)
                is PromptEditorEvent.OpenCopy -> onOpenCopy(event.key)
            }
        }
    }
    PromptEditorContent(
        uiState = uiState,
        reload = reload,
        actions = PromptEditorActions(
            onBack = viewModel::back,
            onRetry = viewModel::retry,
            onName = viewModel::updateName,
            onText = viewModel::updateText,
            onSave = viewModel::save,
            onSaveAnyway = viewModel::saveNow,
            onCancelJson = viewModel::cancelJson,
            onMakeCopy = viewModel::makeCopy,
            onAction = viewModel::onAction,
            onConfirm = viewModel::confirm,
            onCancelConfirm = viewModel::cancelConfirm,
            onUseIn = viewModel::useIn,
            onCloseUse = viewModel::closeUseSheet,
            onDiscard = viewModel::discard,
            onKeepEditing = viewModel::keepEditing,
            onOpenFullSillyTavern = onOpenFullSillyTavern,
            onOverwrite = viewModel::overwrite,
            onCancelOverwrite = viewModel::cancelOverwrite
        ),
        snackbar = snackbar
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PromptEditorContent(
    uiState: PromptEditorUiState,
    actions: PromptEditorActions,
    modifier: Modifier = Modifier,
    reload: PromptReload = PromptReload.Idle,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val editing = uiState as? PromptEditorUiState.Editing
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.mb_prompt_edit_title))
                        editing?.let { state ->
                            usedByLine(state.prompt.usedBy)?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                },
                actions = { editing?.let { PromptMenu(name = null, actions = it.actions, enabled = !it.working, onAction = actions.onAction) } }
            )
        },
        bottomBar = { editing?.let { SaveBar(it, reload, actions.onSave) } },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                PromptEditorUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                PromptEditorUiState.LoadFailed -> InlineBanner(
                    modifier = Modifier.padding(16.dp),
                    actions = { TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.mb_settings_retry)) } }
                ) { Text(stringResource(R.string.mb_prompt_load_failed), style = MaterialTheme.typography.bodyMedium) }
                PromptEditorUiState.Unreadable -> EmptyState(
                    message = stringResource(R.string.mb_prompts_unreadable),
                    actionLabel = stringResource(R.string.mb_settings_open_full),
                    onAction = actions.onOpenFullSillyTavern
                )
                PromptEditorUiState.Gone -> EmptyState(
                    message = stringResource(R.string.mb_prompts_gone),
                    actionLabel = stringResource(R.string.chat_back),
                    onAction = actions.onBack
                )
                is PromptEditorUiState.Editing -> Fields(uiState, actions)
            }
        }
    }
    editing?.let { EditorDialogs(it, actions) }
}

@Composable
private fun Fields(state: PromptEditorUiState.Editing, actions: PromptEditorActions) {
    val enabled = state.writable && !state.working
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = state.name,
            onValueChange = actions.onName,
            label = { Text(stringResource(R.string.mb_prompt_name)) },
            enabled = enabled,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (state.prompt.builtin && state.writable) BuiltinNote(enabled, actions.onMakeCopy)
        if (!state.writable) Note(stringResource(R.string.mb_prompts_unchecked))
        ReplyHint()
        LongTextField(
            value = state.text,
            onValueChange = actions.onText,
            label = stringResource(R.string.mb_prompt_text),
            minLines = PROMPT_MIN_LINES,
            readOnly = !enabled,
            supportingText = if (state.text.isBlank()) ({ Text(stringResource(R.string.mb_prompt_text_empty)) }) else null,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** The hint above the prompt: a neutral card with an info icon, so the reply format stays in place. */
@Composable
private fun ReplyHint() {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.mb_prompt_reply_hint), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun BuiltinNote(enabled: Boolean, onMakeCopy: () -> Unit) {
    Column {
        Note(stringResource(R.string.mb_prompt_builtin))
        TextButton(onClick = onMakeCopy, enabled = enabled) { Text(stringResource(R.string.mb_prompt_make_copy)) }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Save, with one line under it: what saving does, or that it went through and where the reload stands. */
@Composable
private fun SaveBar(state: PromptEditorUiState.Editing, reload: PromptReload, onSave: () -> Unit) {
    val line = when {
        !state.saved -> stringResource(R.string.mb_prompt_save_note)
        else -> promptReloadLine(reload) ?: stringResource(R.string.mb_prompt_saved)
    }
    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp)) {
        Button(onClick = onSave, enabled = state.canSave, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.mb_prompt_save)) }
        Text(
            line,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
    }
}

@Composable
private fun EditorDialogs(state: PromptEditorUiState.Editing, actions: PromptEditorActions) {
    if (state.useSheet) UsePromptSheet(state.prompt, state.profiles, onPick = actions.onUseIn, onDismiss = actions.onCloseUse)
    state.confirm?.let { PromptConfirmDialog(it, state.working, actions.onConfirm, actions.onCancelConfirm) }
    if (state.confirmJson) {
        ConfirmDialog(
            title = stringResource(R.string.mb_prompt_json_title),
            message = stringResource(R.string.mb_prompt_json_message),
            confirmLabel = stringResource(R.string.mb_prompt_json_confirm),
            onConfirm = actions.onSaveAnyway,
            onDismiss = actions.onCancelJson
        )
    }
    if (state.confirmOverwrite) {
        ConfirmDialog(
            title = stringResource(R.string.mb_prompt_changed_title),
            message = stringResource(R.string.mb_prompt_changed_message),
            confirmLabel = stringResource(R.string.mb_prompt_changed_confirm),
            onConfirm = actions.onOverwrite,
            onDismiss = actions.onCancelOverwrite
        )
    }
    if (state.showDiscard) {
        DiscardChangesDialog(
            title = stringResource(R.string.discard_changes_title),
            onDiscard = actions.onDiscard,
            onKeepEditing = actions.onKeepEditing
        )
    }
}

/** The prompt field's height before it grows with its text: most of a phone screen. */
private const val PROMPT_MIN_LINES = 12

internal fun previewEditing(builtin: Boolean = false, writable: Boolean = true): PromptEditorUiState.Editing {
    val prompt = previewPrompts().prompts[if (builtin) 1 else 0]
    return PromptEditorUiState.Editing(prompt, prompt.name, prompt.text.orEmpty(), writable, previewSetup().profiles)
}

@Preview(name = "Prompt editor · light", showBackground = true)
@Preview(name = "Prompt editor · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PromptEditorPreview() {
    TravelingTavernTheme { PromptEditorContent(previewEditing(), PromptEditorActions()) }
}

@Preview(name = "Prompt editor · saved, waiting", showBackground = true)
@Composable
private fun PromptEditorWaitingPreview() {
    TravelingTavernTheme {
        PromptEditorContent(previewEditing().copy(saved = true), PromptEditorActions(), reload = PromptReload.Waiting(PromptReloadWait.Reply))
    }
}

@Preview(name = "Prompt editor · built-in", showBackground = true)
@Composable
private fun PromptEditorBuiltinPreview() {
    TravelingTavernTheme { PromptEditorContent(previewEditing(builtin = true), PromptEditorActions()) }
}

@Preview(name = "Prompt editor · JSON warning", showBackground = true)
@Composable
private fun PromptEditorJsonPreview() {
    TravelingTavernTheme { PromptEditorContent(previewEditing().copy(text = "Write a memory.", confirmJson = true), PromptEditorActions()) }
}

@Preview(name = "Prompt editor · unreadable", showBackground = true)
@Composable
private fun PromptEditorUnreadablePreview() {
    TravelingTavernTheme { PromptEditorContent(PromptEditorUiState.Unreadable, PromptEditorActions()) }
}
