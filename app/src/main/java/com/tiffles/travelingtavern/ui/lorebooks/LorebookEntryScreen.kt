package com.tiffles.travelingtavern.ui.lorebooks

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteSheet
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.EntryFields
import com.tiffles.travelingtavern.ui.components.EntryFieldsLabels
import com.tiffles.travelingtavern.ui.components.EntryForm
import com.tiffles.travelingtavern.ui.components.KeywordEvents
import com.tiffles.travelingtavern.ui.components.dialogs.ChangedElsewhereDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

@Composable
fun LorebookEntryScreen(onBack: () -> Unit, viewModel: LorebookEntryViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failedMessage = stringResource(R.string.lorebook_action_failed)
    val maybeSavedMessage = stringResource(R.string.create_maybe_saved)
    var deleteSheetOpen by rememberSaveable { mutableStateOf(false) }

    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) { viewModel.done.collect { onBack() } }
    LaunchedEffect(viewModel) {
        viewModel.actionFailed.collect { failure ->
            deleteSheetOpen = false
            snackbar.showSnackbar(if (failure == LorebookFailure.MaybeSaved) maybeSavedMessage else failedMessage)
        }
    }

    LorebookEntryContent(
        uiState = uiState,
        snackbar = snackbar,
        onBack = viewModel::back,
        onFormChange = viewModel::update,
        keywordEvents = remember(viewModel) {
            KeywordEvents(
                onType = viewModel::typeKeywords,
                onCommit = viewModel::commitKeywordLine,
                onRemove = viewModel::removeKeyword,
                onEdit = viewModel::editKeyword
            )
        },
        onSave = viewModel::save,
        onDeleteClick = { deleteSheetOpen = true },
        onRetry = viewModel::retry,
        onDiscard = viewModel::discard,
        onKeepEditing = viewModel::keepEditing
    )

    val editing = uiState as? LorebookEntryUiState.Editing
    if (deleteSheetOpen && editing != null) {
        ConfirmDeleteSheet(
            title = stringResource(R.string.entry_delete_title),
            message = stringResource(R.string.lorebook_delete_message),
            isWorking = editing.isWorking,
            onConfirm = viewModel::delete,
            onDismiss = { deleteSheetOpen = false }
        )
    }
    editing?.changed?.let { change ->
        ChangedElsewhereDialog(
            change = change,
            onConfirm = viewModel::confirmChanged,
            onDismiss = {
                deleteSheetOpen = false
                viewModel.cancelChanged()
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LorebookEntryContent(
    uiState: LorebookEntryUiState,
    onBack: () -> Unit,
    onFormChange: (EntryForm) -> Unit,
    keywordEvents: KeywordEvents,
    onSave: () -> Unit,
    onDeleteClick: () -> Unit,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val editing = uiState as? LorebookEntryUiState.Editing
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (editing?.isNew == true) R.string.entry_new_title else R.string.entry_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                },
                actions = { if (editing != null && !editing.isNew) EntryOverflowMenu(onDeleteClick) }
            )
        },
        bottomBar = {
            if (editing != null) {
                // The one primary action, at the bottom where the thumb is; rides above the keyboard.
                Button(
                    onClick = onSave,
                    enabled = !editing.isWorking,
                    modifier = Modifier.fillMaxWidth().imePadding().padding(16.dp)
                ) {
                    Text(stringResource(R.string.entry_save))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                LorebookEntryUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                LorebookEntryUiState.NotFound -> Text(
                    text = stringResource(R.string.entry_not_found),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
                LorebookEntryUiState.LoadFailed -> EmptyState(
                    message = stringResource(R.string.entry_load_failed),
                    actionLabel = stringResource(R.string.lorebook_retry),
                    onAction = onRetry
                )
                is LorebookEntryUiState.Editing -> EntryFields(uiState, onFormChange, keywordEvents)
            }
        }
    }

    if (editing?.showDiscard == true) {
        DiscardChangesDialog(
            title = stringResource(if (editing.isNew) R.string.entry_discard_new_title else R.string.discard_changes_title),
            onDiscard = onDiscard,
            onKeepEditing = onKeepEditing
        )
    }
}

@Composable
private fun EntryOverflowMenu(onDeleteClick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.lorebook_more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.entry_delete)) },
                onClick = {
                    open = false
                    onDeleteClick()
                }
            )
        }
    }
}

@Composable
private fun EntryFields(state: LorebookEntryUiState.Editing, onFormChange: (EntryForm) -> Unit, keywordEvents: KeywordEvents) {
    EntryFields(
        form = state.form,
        onFormChange = onFormChange,
        keywordEvents = keywordEvents,
        labels = EntryFieldsLabels(
            contentLabel = stringResource(R.string.entry_content),
            enabledLabel = stringResource(R.string.entry_enabled)
        ),
        addedKeywords = state.addedKeywords,
        tokenCount = state.tokenCount
    )
}

private val previewKeywordEvents = KeywordEvents(onType = { line, _ -> line }, onCommit = {}, onRemove = {}, onEdit = {})

@Preview(name = "Entry · light", showBackground = true)
@Preview(name = "Entry · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LorebookEntryContentPreview() {
    TravelingTavernTheme {
        LorebookEntryContent(
            uiState = LorebookEntryUiState.Editing(
                form = EntryForm(
                    title = "Eldoria",
                    keywords = listOf("eldoria", "wood", "forest"),
                    content = "A magical forest in the far west."
                ),
                isNew = false,
                tokenCount = 9
            ),
            onBack = {}, onFormChange = {}, keywordEvents = previewKeywordEvents, onSave = {}, onDeleteClick = {}, onRetry = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

@Preview(name = "Not found", showBackground = true)
@Composable
private fun LorebookEntryNotFoundPreview() {
    TravelingTavernTheme {
        LorebookEntryContent(
            uiState = LorebookEntryUiState.NotFound,
            onBack = {}, onFormChange = {}, keywordEvents = previewKeywordEvents, onSave = {}, onDeleteClick = {}, onRetry = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}
