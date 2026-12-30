package com.tiffles.travelingtavern.ui.memorybooks.memories.editor

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.EntryFields
import com.tiffles.travelingtavern.ui.components.EntryFieldsLabels
import com.tiffles.travelingtavern.ui.components.EntryForm
import com.tiffles.travelingtavern.ui.components.KeywordEvents
import com.tiffles.travelingtavern.ui.components.dialogs.ChangedElsewhereDialog
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The memory editor's taps, grouped so previews and tests stay readable. */
data class MemoryEditorActions(
    val onBack: () -> Unit = {},
    val onFormChange: (EntryForm) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDeleteClick: () -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onCancelDelete: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onKeepEditing: () -> Unit = {},
    val onConfirmChanged: () -> Unit = {},
    val onCancelChanged: () -> Unit = {}
)

@Composable
fun MemoryEditorScreen(onBack: () -> Unit, viewModel: MemoryEditorViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failedMessage = stringResource(R.string.lorebook_action_failed)

    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) { viewModel.done.collect { onBack() } }
    LaunchedEffect(viewModel) { viewModel.actionFailed.collect { snackbar.showSnackbar(failedMessage) } }

    MemoryEditorContent(
        uiState = uiState,
        actions = MemoryEditorActions(
            onBack = viewModel::back,
            onFormChange = viewModel::update,
            onSave = viewModel::save,
            onDeleteClick = viewModel::requestDelete,
            onConfirmDelete = viewModel::delete,
            onCancelDelete = viewModel::cancelDelete,
            onRetry = viewModel::retry,
            onDiscard = viewModel::discard,
            onKeepEditing = viewModel::keepEditing,
            onConfirmChanged = viewModel::confirmChanged,
            onCancelChanged = viewModel::cancelChanged
        ),
        keywordEvents = remember(viewModel) {
            KeywordEvents(
                onType = viewModel::typeKeywords,
                onCommit = viewModel::commitKeywordLine,
                onRemove = viewModel::removeKeyword,
                onEdit = viewModel::editKeyword
            )
        },
        snackbar = snackbar
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryEditorContent(
    uiState: MemoryEditorUiState,
    actions: MemoryEditorActions,
    keywordEvents: KeywordEvents,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val editing = uiState as? MemoryEditorUiState.Editing
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { EditorTitle(editing) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                },
                actions = { if (editing != null) EditorMenu(onDeleteClick = actions.onDeleteClick) }
            )
        },
        bottomBar = {
            if (editing != null) {
                Button(
                    onClick = actions.onSave,
                    enabled = !editing.isWorking,
                    modifier = Modifier.fillMaxWidth().imePadding().padding(16.dp)
                ) { Text(stringResource(R.string.entry_save)) }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                MemoryEditorUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                MemoryEditorUiState.NotFound -> Text(
                    text = stringResource(R.string.memory_editor_not_found),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
                MemoryEditorUiState.LoadFailed -> EmptyState(
                    message = stringResource(R.string.memory_editor_load_failed),
                    actionLabel = stringResource(R.string.lorebook_retry),
                    onAction = actions.onRetry
                )
                is MemoryEditorUiState.Editing -> EntryFields(
                    form = uiState.form,
                    onFormChange = actions.onFormChange,
                    keywordEvents = keywordEvents,
                    labels = EntryFieldsLabels(
                        contentLabel = stringResource(R.string.memory_review_field_memory),
                        enabledLabel = stringResource(R.string.memory_editor_enabled),
                        titleLeading = uiState.title.number?.let { number -> { NumberLabel(number) } }
                    ),
                    addedKeywords = uiState.addedKeywords
                )
            }
        }
    }
    EditorDialogs(editing, actions)
}

@Composable
private fun EditorDialogs(editing: MemoryEditorUiState.Editing?, actions: MemoryEditorActions) {
    if (editing?.showDiscard == true) {
        DiscardChangesDialog(
            title = stringResource(R.string.discard_changes_title),
            onDiscard = actions.onDiscard,
            onKeepEditing = actions.onKeepEditing
        )
    }
    if (editing?.confirmDelete == true) {
        ConfirmDeleteDialog(
            title = stringResource(editing.kind.deleteTitleRes()),
            warning = stringResource(R.string.memory_editor_delete_warning),
            message = stringResource(editing.kind.deleteMessageRes()),
            confirmLabel = stringResource(R.string.memory_editor_delete),
            onConfirm = actions.onConfirmDelete,
            onDismiss = actions.onCancelDelete,
            isWorking = editing.isWorking
        )
    }
    editing?.changed?.let { ChangedElsewhereDialog(it, onConfirm = actions.onConfirmChanged, onDismiss = actions.onCancelChanged) }
}

@StringRes
private fun MemoryKind.deleteTitleRes(): Int = when (this) {
    MemoryKind.Memory -> R.string.memory_editor_delete_title
    MemoryKind.Summary -> R.string.memory_editor_delete_title_summary
    MemoryKind.Tracker -> R.string.memory_editor_delete_title_tracker
    MemoryKind.Clip -> R.string.memory_editor_delete_title_clip
}

/** What stays as it is after the delete, which the user may not expect. */
@StringRes
private fun MemoryKind.deleteMessageRes(): Int = when (this) {
    MemoryKind.Memory -> R.string.memory_editor_delete_message
    MemoryKind.Summary -> R.string.memory_editor_delete_message_summary
    MemoryKind.Tracker, MemoryKind.Clip -> R.string.memory_editor_delete_message_other
}

@StringRes
private fun MemoryKind.editTitleRes(): Int = when (this) {
    MemoryKind.Memory -> R.string.memory_editor_title
    MemoryKind.Summary -> R.string.memory_editor_title_summary
    MemoryKind.Tracker -> R.string.memory_editor_title_tracker
    MemoryKind.Clip -> R.string.memory_editor_title_clip
}

/** "Edit memory", or what kind it is, with its messages under it ("Messages 120–160") when Memory Books recorded them. */
@Composable
private fun EditorTitle(editing: MemoryEditorUiState.Editing?) {
    Column {
        Text(stringResource((editing?.kind ?: MemoryKind.Memory).editTitleRes()))
        val first = editing?.firstMessage
        val last = editing?.lastMessage
        if (first != null && last != null) {
            Text(
                stringResource(R.string.memory_review_scene_range, first, last),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The fixed "#12" before the title: Memory Books' number, which the title edit can't change. */
@Composable
private fun NumberLabel(number: Int) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.padding(start = 8.dp)
    ) {
        Text(
            text = stringResource(R.string.memories_number, number),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun EditorMenu(onDeleteClick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.lorebook_more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.memory_editor_delete)) },
                onClick = {
                    open = false
                    onDeleteClick()
                }
            )
        }
    }
}

private val previewKeywordEvents = KeywordEvents(onType = { line, _ -> line }, onCommit = {}, onRemove = {}, onEdit = {})

@Preview(name = "Memory editor · light", showBackground = true)
@Preview(name = "Memory editor · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryEditorContentPreview() {
    TravelingTavernTheme {
        MemoryEditorContent(
            uiState = MemoryEditorUiState.Editing(
                form = EntryForm(title = "The lighthouse keeper's warning", keywords = listOf("lighthouse", "Tomas"), content = "Mara reached the lighthouse at dusk."),
                title = MemoryTitle("[004] - ", "The lighthouse keeper's warning", "", 4),
                kind = MemoryKind.Memory,
                firstMessage = 120,
                lastMessage = 160
            ),
            actions = MemoryEditorActions(),
            keywordEvents = previewKeywordEvents
        )
    }
}

@Preview(name = "Memory editor · deleting a summary", showBackground = true)
@Composable
private fun MemoryEditorDeleteSummaryPreview() {
    TravelingTavernTheme {
        MemoryEditorContent(
            uiState = MemoryEditorUiState.Editing(
                form = EntryForm(title = "Harbor City", keywords = emptyList(), content = "Mara came looking for her brother."),
                title = MemoryTitle("[ARC 001] - ", "Harbor City", "", 1),
                kind = MemoryKind.Summary,
                firstMessage = null,
                lastMessage = null,
                confirmDelete = true
            ),
            actions = MemoryEditorActions(),
            keywordEvents = previewKeywordEvents
        )
    }
}

@Preview(name = "Memory editor · load failed", showBackground = true)
@Composable
private fun MemoryEditorFailedPreview() {
    TravelingTavernTheme {
        MemoryEditorContent(uiState = MemoryEditorUiState.LoadFailed, actions = MemoryEditorActions(), keywordEvents = previewKeywordEvents)
    }
}
