package com.tiffles.travelingtavern.ui.chat.prompts.editor

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.ui.chat.prompts.AppPromptsLoadFailed
import com.tiffles.travelingtavern.ui.chat.prompts.editor.components.AppPromptInfoSheet
import com.tiffles.travelingtavern.ui.chat.prompts.nameRes
import com.tiffles.travelingtavern.ui.chat.prompts.previewAppPrompts
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.components.InfoIcon
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The editor's taps, grouped so previews and tests stay readable. */
data class AppPromptEditorActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onText: (String) -> Unit = {},
    val onHowOften: (HowOften) -> Unit = {},
    val onSave: () -> Unit = {},
    val onAskReset: () -> Unit = {},
    val onReset: () -> Unit = {},
    val onCancelReset: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onKeepEditing: () -> Unit = {}
)

/** The editor of one prompt, titled with its name. */
@Composable
fun AppPromptEditorScreen(onBack: () -> Unit, viewModel: AppPromptEditorViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) { viewModel.done.collect { onBack() } }
    AppPromptEditorContent(
        uiState = uiState,
        actions = AppPromptEditorActions(
            onBack = viewModel::back,
            onRetry = viewModel::load,
            onText = viewModel::updateText,
            onHowOften = viewModel::updateHowOften,
            onSave = viewModel::save,
            onAskReset = viewModel::askReset,
            onReset = viewModel::reset,
            onCancelReset = viewModel::cancelReset,
            onDiscard = viewModel::discard,
            onKeepEditing = viewModel::keepEditing
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPromptEditorContent(uiState: AppPromptEditorUiState, actions: AppPromptEditorActions, modifier: Modifier = Modifier) {
    val editing = uiState.content as? AppPromptEditorContentState.Editing
    val name = stringResource(uiState.kind.nameRes())
    // A prompt a newer version of the app saved can only be read: no Save, no Reset.
    val writable = editing?.takeUnless { it.isNewer }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(name) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                },
                actions = { writable?.let { ResetMenu(enabled = it.canReset, onReset = actions.onAskReset) } }
            )
        },
        bottomBar = { writable?.let { SaveBar(it, actions.onSave) } }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (val content = uiState.content) {
                AppPromptEditorContentState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                AppPromptEditorContentState.LoadFailed -> AppPromptsLoadFailed(actions.onRetry)
                is AppPromptEditorContentState.Editing -> Editor(uiState.kind, content, actions)
            }
        }
    }
    if (editing?.confirmReset == true) {
        ConfirmDialog(
            title = stringResource(R.string.mb_prompts_reset_title, name),
            message = stringResource(R.string.app_prompt_reset_message),
            confirmLabel = stringResource(R.string.mb_prompts_reset_confirm),
            onConfirm = actions.onReset,
            onDismiss = actions.onCancelReset
        )
    }
    if (uiState.showDiscard) {
        DiscardChangesDialog(
            title = stringResource(R.string.discard_changes_title),
            onDiscard = actions.onDiscard,
            onKeepEditing = actions.onKeepEditing
        )
    }
}

@Composable
private fun ResetMenu(enabled: Boolean, onReset: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.mb_prompt_more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.mb_prompts_reset)) },
                enabled = enabled,
                colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error),
                onClick = {
                    isOpen = false
                    onReset()
                }
            )
        }
    }
}

@Composable
private fun SaveBar(state: AppPromptEditorContentState.Editing, onSave: () -> Unit) = FormBottomBar {
    Button(onClick = onSave, enabled = state.canSave, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(if (state.isWorking) R.string.chat_lorebook_saving else R.string.mb_prompt_save))
    }
}

@Composable
private fun Editor(kind: AppPromptKind, state: AppPromptEditorContentState.Editing, actions: AppPromptEditorActions) {
    var showInfo by rememberSaveable { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize()) {
        // Above what scrolls, so it is seen wherever the cursor is.
        if (state.saveFailed) {
            ErrorLine(
                stringResource(R.string.app_prompt_save_failed),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.isNewer) Note(stringResource(R.string.app_prompt_newer))
            val example = kind.exampleRes()
            example?.let { ExampleCard(stringResource(it)) }
            val label = stringResource(if (example == null) R.string.scene_prompt_label else R.string.time_prompt_label)
            if (kind.hasPlaceholders) {
                Note(stringResource(R.string.picture_prompt_sent))
            } else {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(label, Modifier.weight(1f))
                    InfoIcon(label = stringResource(R.string.app_prompt_info_title), onClick = { showInfo = true })
                }
            }
            LongTextField(
                value = state.text,
                onValueChange = actions.onText,
                label = label,
                showLabel = false,
                minLines = if (example == null) PROMPT_MIN_LINES else PROMPT_MIN_LINES_UNDER_EXAMPLE,
                maxLength = PROMPT_MAX_LENGTH,
                readOnly = !state.canEdit,
                modifier = Modifier.fillMaxWidth(),
                focusedActions = if (kind.hasPlaceholders) {
                    { insert -> PlaceholderChips(state.canEdit, insert, onInfo = { showInfo = true }) }
                } else {
                    null
                },
                keepsActions = true
            )
            Note(stringResource(R.string.app_prompt_names))
            if (kind == AppPromptKind.MindRead) Note(stringResource(R.string.scene_prompt_bubble))
            state.howOften?.let { HowOftenChips(selected = it, enabled = state.canEdit, onSelect = actions.onHowOften) }
        }
    }
    if (showInfo) AppPromptInfoSheet(kind, onDismiss = { showInfo = false })
}

/** The app fills in what the character looks like and what the picture shows, where the prompt says so. */
private val AppPromptKind.hasPlaceholders: Boolean
    get() = this == AppPromptKind.Selfie || this == AppPromptKind.ScenePicture

/** Puts a placeholder in the prompt, at the cursor. */
@Composable
private fun PlaceholderChips(enabled: Boolean, insert: (String) -> Unit, onInfo: () -> Unit) {
    FlowRow(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        AssistChip(onClick = { insert("{{looks}}") }, enabled = enabled, label = { Text(stringResource(R.string.picture_prompt_add_looks)) })
        AssistChip(onClick = { insert("{{moment}}") }, enabled = enabled, label = { Text(stringResource(R.string.picture_prompt_add_moment)) })
        InfoIcon(label = stringResource(R.string.app_prompt_info_title), onClick = onInfo, modifier = Modifier.padding(start = 8.dp))
    }
}

/** An example of what the app writes right before the prompt; null when it writes nothing there. */
@StringRes
private fun AppPromptKind.exampleRes(): Int? = when (this) {
    AppPromptKind.KnowsTheTime -> R.string.time_prompt_example
    AppPromptKind.NoticesAway -> R.string.time_prompt_example_away
    AppPromptKind.MindRead, AppPromptKind.StirThingsUp, AppPromptKind.TheirSide, AppPromptKind.WriteForMe,
    AppPromptKind.VoiceNote, AppPromptKind.Tone, AppPromptKind.Selfie, AppPromptKind.ScenePicture, AppPromptKind.Moment -> null
}

@Composable
private fun ExampleCard(example: String) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Note(stringResource(R.string.time_prompt_example_label))
            Text(example, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun HowOftenChips(selected: HowOften, enabled: Boolean, onSelect: (HowOften) -> Unit) {
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Label(stringResource(R.string.scene_prompt_how_often))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HowOften.entries.forEach { howOften ->
                FilterChip(
                    selected = howOften == selected,
                    onClick = { onSelect(howOften) },
                    enabled = enabled,
                    label = { Text(stringResource(howOften.labelRes())) }
                )
            }
        }
    }
}

private fun HowOften.labelRes(): Int = when (this) {
    HowOften.EveryReply -> R.string.scene_prompt_every_reply
    HowOften.EveryOther -> R.string.scene_prompt_every_other
    HowOften.EveryThird -> R.string.scene_prompt_every_third
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.semantics { heading() }
    )
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The field's height before it grows with its text: most of a phone screen. */
private const val PROMPT_MIN_LINES = 12

/** The same with an example card above it. */
private const val PROMPT_MIN_LINES_UNDER_EXAMPLE = 9

/** The longest prompt, in the units the text field counts (an emoji is two or more). */
internal const val PROMPT_MAX_LENGTH = 4000

private fun previewEditor(kind: AppPromptKind): AppPromptEditorContentState.Editing =
    AppPromptEditorContentState.Editing(previewAppPrompts(kind.set).first { it.kind == kind })

@Preview(name = "Mind read · light", showBackground = true)
@Preview(name = "Mind read · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MindReadEditorPreview() {
    val kind = AppPromptKind.MindRead
    TravelingTavernTheme { AppPromptEditorContent(AppPromptEditorUiState(kind, previewEditor(kind)), AppPromptEditorActions()) }
}

@Preview(name = "Knows the real time · light", showBackground = true)
@Preview(name = "Knows the real time · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TimeEditorPreview() {
    val kind = AppPromptKind.KnowsTheTime
    TravelingTavernTheme { AppPromptEditorContent(AppPromptEditorUiState(kind, previewEditor(kind)), AppPromptEditorActions()) }
}

@Preview(name = "Selfie prompt · light", showBackground = true)
@Preview(name = "Selfie prompt · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SelfieEditorPreview() {
    val kind = AppPromptKind.Selfie
    TravelingTavernTheme { AppPromptEditorContent(AppPromptEditorUiState(kind, previewEditor(kind)), AppPromptEditorActions()) }
}

@Preview(name = "Not saved", showBackground = true)
@Composable
private fun SaveFailedPreview() {
    val kind = AppPromptKind.StirThingsUp
    val content = previewEditor(kind).copy(text = "The lights go out.", saveFailed = true)
    TravelingTavernTheme { AppPromptEditorContent(AppPromptEditorUiState(kind, content), AppPromptEditorActions()) }
}

@Preview(name = "Set up in a newer version", showBackground = true)
@Composable
private fun NewerPreview() {
    val kind = AppPromptKind.TheirSide
    TravelingTavernTheme {
        AppPromptEditorContent(AppPromptEditorUiState(kind, previewEditor(kind).copy(isNewer = true)), AppPromptEditorActions())
    }
}

@Preview(name = "Reset?", showBackground = true)
@Composable
private fun ResetPreview() {
    val kind = AppPromptKind.StirThingsUp
    TravelingTavernTheme {
        AppPromptEditorContent(AppPromptEditorUiState(kind, previewEditor(kind).copy(confirmReset = true)), AppPromptEditorActions())
    }
}
