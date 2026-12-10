package com.tiffles.travelingtavern.ui.characters.create

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.PhotoCropDialog
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.PictureOptions
import com.tiffles.travelingtavern.ui.components.PictureSheet
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.components.rememberImagePickers
import com.tiffles.travelingtavern.ui.characters.create.components.CHARACTER_PICTURE_RATIO
import com.tiffles.travelingtavern.ui.characters.create.components.CharacterPictureField
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

@Composable
fun CreateCharacterScreen(
    onClose: () -> Unit,
    onCreated: (characterId: String) -> Unit,
    onOpenLorebooks: (characterId: String) -> Unit = {},
    viewModel: CreateCharacterViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var pictureSheetOpen by rememberSaveable { mutableStateOf(false) }
    // A picked picture goes through the 2:3 crop step first; Cancel keeps the current picture.
    var cropUri by rememberSaveable { mutableStateOf<String?>(null) }
    val pickers = rememberImagePickers(onPicked = { cropUri = it })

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
        onChangePicture = { pictureSheetOpen = true },
        onSave = viewModel::save,
        onDiscard = viewModel::discard,
        onKeepEditing = viewModel::keepEditing,
        onRetryLoad = viewModel::retryLoad,
        onOpenLorebooks = { uiState.editingId?.let(onOpenLorebooks) }
    )

    if (pictureSheetOpen) {
        // The picture is only saved with Save, so the sheet closes as soon as a source is chosen.
        PictureSheet(isWorking = false, onDismiss = { pictureSheetOpen = false }) {
            PictureOptions(
                isWorking = false,
                onChoosePhoto = {
                    pictureSheetOpen = false
                    pickers.choosePhoto()
                },
                onBrowseFiles = {
                    pictureSheetOpen = false
                    pickers.browseFiles()
                },
                // Create only, after a pick: a character in Edit always keeps a picture.
                onUseDefault = if (!uiState.isEditing && uiState.pictureUri != null) {
                    {
                        pictureSheetOpen = false
                        viewModel.clearPicture()
                    }
                } else null
            )
        }
    }
    val pickedUri = cropUri
    if (pickedUri != null) {
        PhotoCropDialog(
            imageUri = pickedUri,
            frameAspect = CHARACTER_PICTURE_RATIO,
            onUse = { crop ->
                cropUri = null
                viewModel.setPicture(pickedUri, crop)
            },
            onCancel = { cropUri = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateCharacterContent(
    uiState: CreateCharacterUiState,
    onBack: () -> Unit,
    onFormChange: (CharacterForm) -> Unit,
    onChangePicture: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryLoad: () -> Unit = {},
    onOpenLorebooks: () -> Unit = {}
) {
    val title = if (uiState.isEditing) R.string.edit_character_title else R.string.create_character_title
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = { if (uiState.load == CardLoad.Loaded) SaveBar(uiState = uiState, onSave = onSave) }
    ) { innerPadding ->
        val bodyModifier = Modifier.padding(innerPadding)
        when (uiState.load) {
            CardLoad.Loading -> CardLoading(bodyModifier)
            CardLoad.Failed -> CardLoadFailed(onRetry = onRetryLoad, modifier = bodyModifier)
            CardLoad.Loaded -> CharacterFields(
                uiState = uiState,
                onFormChange = onFormChange,
                onChangePicture = onChangePicture,
                onOpenLorebooks = onOpenLorebooks,
                modifier = bodyModifier
            )
        }
    }

    if (uiState.showDiscard) {
        val title = if (uiState.isEditing) R.string.discard_changes_title else R.string.create_character_discard_title
        DiscardChangesDialog(
            title = stringResource(title),
            onDiscard = onDiscard,
            onKeepEditing = onKeepEditing
        )
    }
}

/** Edit mode, while the card is read: no fields yet, so nothing typed can be overwritten. */
@Composable
private fun CardLoading(modifier: Modifier = Modifier) {
    val loading = stringResource(R.string.edit_character_loading)
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = loading })
    }
}

/** Edit mode, the card couldn't be read (or not within 10 s): Retry; Back still works. */
@Composable
private fun CardLoadFailed(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text(
            text = stringResource(R.string.edit_character_load_failed),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Button(onClick = onRetry) { Text(stringResource(R.string.edit_character_retry)) }
    }
}

@Composable
private fun CharacterFields(
    uiState: CreateCharacterUiState,
    onFormChange: (CharacterForm) -> Unit,
    onChangePicture: () -> Unit,
    onOpenLorebooks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val form = uiState.form
    val editable = !uiState.isSaving
    val firstMessageHint =
        if (uiState.isEditing) R.string.edit_character_first_message_hint else R.string.create_character_first_message_hint
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CharacterPictureField(
            pictureUri = uiState.pictureUri,
            pictureCrop = uiState.pictureCrop,
            currentPictureUrl = uiState.currentPictureUrl,
            enabled = editable,
            onChangePicture = onChangePicture,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        OutlinedTextField(
            value = form.name,
            onValueChange = { onFormChange(form.copy(name = it)) },
            label = { Text(stringResource(R.string.create_character_name)) },
            supportingText = nameSupportingText(uiState),
            // Renaming isn't offered in edit mode: shown disabled, so it can't be focused or selected.
            enabled = !uiState.isEditing,
            readOnly = !editable,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth()
        )
        LongTextField(
            value = form.description,
            onValueChange = { onFormChange(form.copy(description = it)) },
            label = stringResource(R.string.create_character_description),
            readOnly = !editable,
            minLines = MULTI_LINE_MIN_LINES,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        LongTextField(
            value = form.firstMessage,
            onValueChange = { onFormChange(form.copy(firstMessage = it)) },
            label = stringResource(R.string.create_character_first_message),
            supportingText = { Text(stringResource(firstMessageHint)) },
            readOnly = !editable,
            minLines = MULTI_LINE_MIN_LINES,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        // Edit only: a new character has no lorebooks to show until it exists.
        if (uiState.isEditing) LorebooksRow(enabled = editable, onClick = onOpenLorebooks)
    }
}

/**
 * Opens the character's Lorebooks screen. Its links save at once there, apart from this form's
 * Save, so the row says so; what is typed here stays in the form meanwhile.
 */
@Composable
private fun LorebooksRow(enabled: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.character_lorebooks_row)) },
        supportingContent = { Text(stringResource(R.string.character_lorebooks_row_hint)) },
        leadingContent = { Icon(painterResource(R.drawable.ic_book_outline), contentDescription = null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    )
}

/** The inline error (if any) and the screen's one filled button, riding above the keyboard. */
@Composable
private fun SaveBar(uiState: CreateCharacterUiState, onSave: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().imePadding().padding(16.dp)) {
        uiState.error?.let { error ->
            Text(
                text = stringResource(
                    when (error) {
                        CreateCharacterError.Failed ->
                            if (uiState.isEditing) R.string.edit_character_failed else R.string.create_character_failed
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

/** Edit mode says the name can't change; Create shows the file name SillyTavern will use, if it differs. */
private fun nameSupportingText(uiState: CreateCharacterUiState): (@Composable () -> Unit)? = when {
    uiState.isEditing -> { { Text(stringResource(R.string.edit_character_name_locked)) } }
    else -> uiState.savedAs?.let { saved -> { Text(stringResource(R.string.create_character_saved_as, saved)) } }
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
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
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
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

@Preview(name = "Saving", showBackground = true)
@Composable
private fun CreateCharacterSavingPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(form = CharacterForm("Ash", "A ranger."), isSaving = true),
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

@Preview(name = "Discard dialog", showBackground = true)
@Composable
private fun CreateCharacterDiscardPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(form = CharacterForm("Ash"), showDiscard = true),
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

private val editedForm = CharacterForm("Seraphina", "A guardian of the forest glade.", "Welcome back, traveler.")

@Preview(name = "Edit · light", showBackground = true)
@Preview(name = "Edit · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EditCharacterPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(
                form = editedForm.copy(firstMessage = "Welcome back, traveler. Sit by the fire."),
                editingId = "Seraphina.png",
                original = editedForm
            ),
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

@Preview(name = "Edit · loading · light", showBackground = true)
@Preview(name = "Edit · loading · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EditCharacterLoadingPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(editingId = "Seraphina.png", load = CardLoad.Loading),
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

@Preview(name = "Edit · load failed · light", showBackground = true)
@Preview(name = "Edit · load failed · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EditCharacterLoadFailedPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(editingId = "Seraphina.png", load = CardLoad.Failed),
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

@Preview(name = "Edit · save failed · light", showBackground = true)
@Preview(name = "Edit · save failed · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EditCharacterSaveFailedPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(
                form = editedForm.copy(description = ""),
                editingId = "Seraphina.png",
                original = editedForm,
                error = CreateCharacterError.Failed
            ),
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}
