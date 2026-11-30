package com.tiffles.travelingtavern.ui.createcharacter

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.createcharacter.components.CharacterPictureField
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

@Composable
fun CreateCharacterScreen(
    onClose: () -> Unit,
    onCreated: (characterId: String) -> Unit,
    viewModel: CreateCharacterViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.setPicture(uri.toString())
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                CreateCharacterEvent.Close -> onClose()
                is CreateCharacterEvent.OpenChat -> onCreated(event.characterId)
            }
        }
    }
    // The system Back goes the same way as the top bar's: it asks first when something is typed.
    BackHandler(onBack = viewModel::back)

    CreateCharacterContent(
        uiState = uiState,
        onBack = viewModel::back,
        onFormChange = viewModel::update,
        onPickPicture = {
            pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onRemovePicture = viewModel::removePicture,
        onSave = viewModel::save,
        onDiscard = viewModel::discard,
        onKeepEditing = viewModel::keepEditing
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateCharacterContent(
    uiState: CreateCharacterUiState,
    onBack: () -> Unit,
    onFormChange: (CharacterForm) -> Unit,
    onPickPicture: () -> Unit,
    onRemovePicture: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.create_character_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = { SaveBar(uiState = uiState, onSave = onSave) }
    ) { innerPadding ->
        CharacterFields(
            uiState = uiState,
            onFormChange = onFormChange,
            onPickPicture = onPickPicture,
            onRemovePicture = onRemovePicture,
            modifier = Modifier.padding(innerPadding)
        )
    }

    if (uiState.showDiscard) DiscardDialog(onDiscard = onDiscard, onKeepEditing = onKeepEditing)
}

@Composable
private fun CharacterFields(
    uiState: CreateCharacterUiState,
    onFormChange: (CharacterForm) -> Unit,
    onPickPicture: () -> Unit,
    onRemovePicture: () -> Unit,
    modifier: Modifier = Modifier
) {
    val form = uiState.form
    val editable = !uiState.isSaving
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CharacterPictureField(
            pictureUri = uiState.pictureUri,
            enabled = editable,
            onPick = onPickPicture,
            onRemove = onRemovePicture,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        OutlinedTextField(
            value = form.name,
            onValueChange = { onFormChange(form.copy(name = it)) },
            label = { Text(stringResource(R.string.create_character_name)) },
            supportingText = uiState.savedAs?.let { saved -> { Text(stringResource(R.string.create_character_saved_as, saved)) } },
            readOnly = !editable,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = form.description,
            onValueChange = { onFormChange(form.copy(description = it)) },
            label = { Text(stringResource(R.string.create_character_description)) },
            readOnly = !editable,
            minLines = MULTI_LINE_MIN_LINES,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = form.firstMessage,
            onValueChange = { onFormChange(form.copy(firstMessage = it)) },
            label = { Text(stringResource(R.string.create_character_first_message)) },
            supportingText = { Text(stringResource(R.string.create_character_first_message_hint)) },
            readOnly = !editable,
            minLines = MULTI_LINE_MIN_LINES,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** The inline error (if any) and the screen's one filled button, riding above the keyboard. */
@Composable
private fun SaveBar(uiState: CreateCharacterUiState, onSave: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().imePadding().padding(16.dp)) {
        uiState.error?.let { error ->
            Text(
                text = stringResource(
                    when (error) {
                        CreateCharacterError.Failed -> R.string.create_character_failed
                        CreateCharacterError.MaybeSaved -> R.string.create_character_maybe_saved
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        Button(onClick = onSave, enabled = uiState.canSave, modifier = Modifier.fillMaxWidth()) {
            if (uiState.isSaving) {
                val saving = stringResource(R.string.create_character_saving)
                Box(Modifier.semantics { contentDescription = saving }) {
                    CircularProgressIndicator(modifier = Modifier.size(PROGRESS_SIZE), strokeWidth = 2.dp)
                }
            } else {
                Text(stringResource(R.string.create_character_save))
            }
        }
    }
}

@Composable
private fun DiscardDialog(onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(R.string.create_character_discard_title)) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.create_character_discard)) } },
        dismissButton = { TextButton(onClick = onKeepEditing) { Text(stringResource(R.string.create_character_keep_editing)) } }
    )
}

private const val MULTI_LINE_MIN_LINES = 4
private val PROGRESS_SIZE = 20.dp

@Preview(name = "Empty · light", showBackground = true)
@Preview(name = "Empty · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CreateCharacterEmptyPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(),
            onBack = {}, onFormChange = {}, onPickPicture = {}, onRemovePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

@Preview(name = "Filled, name hint, error", showBackground = true)
@Composable
private fun CreateCharacterErrorPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(
                form = CharacterForm("Dr: Who?", "A traveler in time.", "Hello! Run!"),
                error = CreateCharacterError.MaybeSaved
            ),
            onBack = {}, onFormChange = {}, onPickPicture = {}, onRemovePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

@Preview(name = "Saving", showBackground = true)
@Composable
private fun CreateCharacterSavingPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(form = CharacterForm("Ash", "A ranger."), isSaving = true),
            onBack = {}, onFormChange = {}, onPickPicture = {}, onRemovePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

@Preview(name = "Discard dialog", showBackground = true)
@Composable
private fun CreateCharacterDiscardPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(form = CharacterForm("Ash"), showDiscard = true),
            onBack = {}, onFormChange = {}, onPickPicture = {}, onRemovePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}
