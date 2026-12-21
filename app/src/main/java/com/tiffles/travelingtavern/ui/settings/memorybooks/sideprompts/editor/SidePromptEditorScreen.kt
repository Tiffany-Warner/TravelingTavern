package com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts.editor

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReloadWait
import com.tiffles.travelingtavern.ui.components.BannerTone
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.components.PromptSaveBar
import com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts.components.runsLine
import com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts.previewSidePrompts
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The side prompt editor's taps, grouped so previews and tests stay readable. */
data class SidePromptEditorActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onName: (String) -> Unit = {},
    val onText: (String) -> Unit = {},
    val onFormat: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onKeepEditing: () -> Unit = {},
    val onOverwrite: () -> Unit = {},
    val onCancelOverwrite: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {}
)

@Composable
fun SidePromptEditorScreen(
    onBack: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: SidePromptEditorViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val reload by viewModel.reload.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failed = stringResource(R.string.mb_prompts_action_failed)
    val unreadable = stringResource(R.string.mb_side_unreadable)
    val gone = stringResource(R.string.mb_side_gone)
    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                SidePromptEditorEvent.Done -> onBack()
                SidePromptEditorEvent.Failed -> snackbar.showSnackbar(failed)
                SidePromptEditorEvent.Unreadable -> snackbar.showSnackbar(unreadable)
                SidePromptEditorEvent.Gone -> snackbar.showSnackbar(gone)
            }
        }
    }
    SidePromptEditorContent(
        uiState = uiState,
        reload = reload,
        actions = SidePromptEditorActions(
            onBack = viewModel::back,
            onRetry = viewModel::retry,
            onName = viewModel::updateName,
            onText = viewModel::updateText,
            onFormat = viewModel::updateFormat,
            onSave = viewModel::save,
            onDiscard = viewModel::discard,
            onKeepEditing = viewModel::keepEditing,
            onOverwrite = viewModel::overwrite,
            onCancelOverwrite = viewModel::cancelOverwrite,
            onOpenFullSillyTavern = onOpenFullSillyTavern
        ),
        snackbar = snackbar
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SidePromptEditorContent(
    uiState: SidePromptEditorUiState,
    actions: SidePromptEditorActions,
    modifier: Modifier = Modifier,
    reload: PromptReload = PromptReload.Idle,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val editing = uiState as? SidePromptEditorUiState.Editing
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.mb_side_edit_title))
                        editing?.let {
                            Text(runsLine(it.prompt), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = { editing?.let { PromptSaveBar(it.canSave, it.saved, reload, actions.onSave) } },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                SidePromptEditorUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                SidePromptEditorUiState.LoadFailed -> InlineBanner(
                    modifier = Modifier.padding(16.dp),
                    actions = { TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.mb_settings_retry)) } }
                ) { Text(stringResource(R.string.mb_side_load_failed), style = MaterialTheme.typography.bodyMedium) }
                SidePromptEditorUiState.Unreadable -> EmptyState(
                    message = stringResource(R.string.mb_side_unreadable),
                    actionLabel = stringResource(R.string.mb_settings_open_full),
                    onAction = actions.onOpenFullSillyTavern
                )
                SidePromptEditorUiState.Gone -> EmptyState(
                    message = stringResource(R.string.mb_side_gone),
                    actionLabel = stringResource(R.string.chat_back),
                    onAction = actions.onBack
                )
                is SidePromptEditorUiState.Editing -> Fields(uiState, actions)
            }
        }
    }
    editing?.let { EditorDialogs(it, actions) }
}

@Composable
private fun Fields(state: SidePromptEditorUiState.Editing, actions: SidePromptEditorActions) {
    val enabled = state.writable && !state.working
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        state.refusal?.let { RefusalBanner(it, actions.onOpenFullSillyTavern) }
        OutlinedTextField(
            value = state.name,
            onValueChange = actions.onName,
            label = { Text(stringResource(R.string.mb_prompt_name)) },
            enabled = enabled,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Note(stringResource(if (state.writable) R.string.mb_side_elsewhere else R.string.mb_side_unchecked))
        LongTextField(
            value = state.text,
            onValueChange = actions.onText,
            label = stringResource(R.string.mb_prompt_text),
            minLines = PROMPT_MIN_LINES,
            readOnly = !enabled,
            supportingText = if (state.text.isBlank()) ({ Text(stringResource(R.string.mb_prompt_text_empty)) }) else null,
            modifier = Modifier.fillMaxWidth()
        )
        LongTextField(
            value = state.format,
            onValueChange = actions.onFormat,
            label = stringResource(R.string.mb_side_response_format),
            minLines = FORMAT_MIN_LINES,
            readOnly = !enabled,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Why the last Save was refused, naming the custom macros; full SillyTavern is where the triggers and keywords change. */
@Composable
private fun RefusalBanner(refusal: SideMacroRefusal, onOpenFullSillyTavern: () -> Unit) {
    val macros = refusal.macros.joinToString(stringResource(R.string.mb_side_macro_separator))
    val text = when (refusal.kind) {
        SideMacroRefusal.Kind.Macro -> stringResource(R.string.mb_side_macro, macros)
        SideMacroRefusal.Kind.KeywordMacro -> stringResource(R.string.mb_side_keyword_macro, macros)
    }
    InlineBanner(
        tone = BannerTone.Error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        actions = { TextButton(onClick = onOpenFullSillyTavern) { Text(stringResource(R.string.mb_settings_open_full)) } }
    ) { Text(text, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun EditorDialogs(state: SidePromptEditorUiState.Editing, actions: SidePromptEditorActions) {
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

/** The Prompt field's height before it grows with its text: most of a phone screen. */
private const val PROMPT_MIN_LINES = 10

/** The Response format field's height before it grows. */
private const val FORMAT_MIN_LINES = 6

internal fun previewSideEditing(writable: Boolean = true): SidePromptEditorUiState.Editing {
    val prompt = previewSidePrompts().prompts[0]
    return SidePromptEditorUiState.Editing(prompt, prompt.name, prompt.prompt, prompt.responseFormat, writable)
}

@Preview(name = "Side prompt editor · light", showBackground = true)
@Preview(name = "Side prompt editor · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SidePromptEditorPreview() {
    TravelingTavernTheme { SidePromptEditorContent(previewSideEditing(), SidePromptEditorActions()) }
}

@Preview(name = "Side prompt editor · macro refused", showBackground = true)
@Composable
private fun SidePromptEditorMacroPreview() {
    TravelingTavernTheme {
        SidePromptEditorContent(
            previewSideEditing().copy(text = "Notes on {{topic}}", refusal = SideMacroRefusal(SideMacroRefusal.Kind.Macro, listOf("{{topic}}"))),
            SidePromptEditorActions()
        )
    }
}

@Preview(name = "Side prompt editor · saved, waiting", showBackground = true)
@Composable
private fun SidePromptEditorWaitingPreview() {
    TravelingTavernTheme {
        SidePromptEditorContent(previewSideEditing().copy(saved = true), SidePromptEditorActions(), reload = PromptReload.Waiting(PromptReloadWait.Reply))
    }
}

@Preview(name = "Side prompt editor · unreadable", showBackground = true)
@Composable
private fun SidePromptEditorUnreadablePreview() {
    TravelingTavernTheme { SidePromptEditorContent(SidePromptEditorUiState.Unreadable, SidePromptEditorActions()) }
}
