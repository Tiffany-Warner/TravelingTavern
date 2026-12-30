package com.tiffles.travelingtavern.ui.characters.create

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.ui.characters.components.DeleteCharacterDialog
import com.tiffles.travelingtavern.ui.characters.create.components.CHARACTER_PICTURE_RATIO
import com.tiffles.travelingtavern.ui.characters.create.components.CardLorebookSheet
import com.tiffles.travelingtavern.ui.characters.create.components.CharacterForm
import com.tiffles.travelingtavern.ui.characters.create.components.CharacterInfo
import com.tiffles.travelingtavern.ui.characters.create.components.CharacterInfoSheet
import com.tiffles.travelingtavern.ui.characters.create.components.CharacterMenu
import com.tiffles.travelingtavern.ui.characters.create.components.CharacterMenuActions
import com.tiffles.travelingtavern.ui.characters.create.components.DoneBar
import com.tiffles.travelingtavern.ui.characters.create.components.KeptCharacterDialog
import com.tiffles.travelingtavern.ui.characters.create.components.SaveBar
import com.tiffles.travelingtavern.ui.characters.create.components.TextListPage
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftEvents
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftStep
import com.tiffles.travelingtavern.ui.characters.create.draft.components.DraftQuestionDialog
import com.tiffles.travelingtavern.ui.characters.create.draft.components.DraftResultPage
import com.tiffles.travelingtavern.ui.characters.create.draft.components.DraftSheet
import com.tiffles.travelingtavern.ui.characters.create.picture.GeneratePicturePage
import com.tiffles.travelingtavern.ui.characters.create.picture.GeneratePictureViewModel
import com.tiffles.travelingtavern.ui.characters.list.text
import com.tiffles.travelingtavern.ui.components.PhotoCropDialog
import com.tiffles.travelingtavern.ui.components.PictureOptions
import com.tiffles.travelingtavern.ui.components.PictureSheet
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.components.rememberImagePickers
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

@Composable
fun CreateCharacterScreen(
    onClose: () -> Unit,
    onCreated: (characterId: String) -> Unit,
    onOpenLorebooks: (characterId: String) -> Unit = {},
    onOpenApiConnections: () -> Unit = {},
    onOpenPictures: (characterId: String) -> Unit = {},
    onOpenGallery: (characterId: String) -> Unit = {},
    onOpenExpressions: (characterId: String) -> Unit = {},
    onOpenVoice: (characterId: String) -> Unit = {},
    viewModel: CreateCharacterViewModel = hiltViewModel(),
    menuViewModel: CharacterMenuViewModel = hiltViewModel(),
    generateViewModel: GeneratePictureViewModel = hiltViewModel(),
    onOpenRealTime: (() -> Unit)? = null,
    onDeleted: () -> Unit = onClose
) {
    val currentOpenApiConnections by rememberUpdatedState(onOpenApiConnections)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val menuItems by menuViewModel.items.collectAsStateWithLifecycle()
    val generate by generateViewModel.uiState.collectAsStateWithLifecycle()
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
    val snackbarHostState = remember { SnackbarHostState() }
    DeleteCharacterHost(menuViewModel, menuItems.canDelete, snackbarHostState, onDeleted)
    // The system Back goes the same way as the top bar's: it asks first when something is typed.
    BackHandler(onBack = viewModel::back)
    // Android may close the app from here on without another word.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.keepUnsaved() }

    // The form's place on the page and what is unfolded there stay while a picture is generated in its place.
    val pages = rememberSaveableStateHolder()
    if (generate.isOpen) {
        GeneratePicturePage(generateViewModel, uiState.form, onUse = { cropUri = it }, onOpenApiConnections = onOpenApiConnections)
    } else {
        pages.SaveableStateProvider(FORM_PAGE) {
            CreateCharacterContent(
                uiState = uiState,
                onBack = viewModel::back,
                onFormChange = viewModel::update,
                onChangePicture = { pictureSheetOpen = true },
                onSave = viewModel::save,
                onStartChat = viewModel::startChat,
                onDiscard = viewModel::discard,
                onKeepEditing = viewModel::keepEditing,
                onRetryLoad = viewModel::retryLoad,
                onOpenList = viewModel::openList,
                menuItems = menuItems,
                menuActions = CharacterMenuActions(
                    onLorebooks = { uiState.editingId?.let(onOpenLorebooks) },
                    onGallery = { uiState.editingId?.let(onOpenGallery) },
                    onExpressions = { uiState.editingId?.let(onOpenExpressions) },
                    onPictures = { uiState.editingId?.let(onOpenPictures) },
                    onRealTime = onOpenRealTime,
                    onVoice = { uiState.editingId?.let(onOpenVoice) },
                    onDelete = { uiState.editingId?.let { menuViewModel.onDelete(it, uiState.savedName) } }
                ),
                snackbarHostState = snackbarHostState,
                draftEvents = remember(viewModel) { DraftEvents.of(viewModel) { currentOpenApiConnections() } }
            )
        }
    }
    uiState.cardLorebook?.let { offer ->
        CardLorebookSheet(
            offer = offer,
            characterName = uiState.form.name,
            onAdd = viewModel::addCardLorebook,
            onNotNow = viewModel::skipCardLorebook
        )
    }
    uiState.kept?.let { kept ->
        KeptCharacterDialog(
            name = kept.card.name,
            onContinue = viewModel::continueKept,
            onStartOver = {
                generateViewModel.close()
                viewModel.startOver()
            },
            onLeave = viewModel::leaveKept
        )
    }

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
                onGenerate = if (menuItems.hasPictures) {
                    {
                        pictureSheetOpen = false
                        generateViewModel.open()
                    }
                } else null,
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
                generateViewModel.close()
            },
            onCancel = { cropUri = null }
        )
    }
}

/**
 * Delete character from the menu: its confirmation, then [onDeleted], or a snackbar that says what went wrong. What was
 * typed in the form goes with the character, without another question.
 */
@Composable
private fun DeleteCharacterHost(
    viewModel: CharacterMenuViewModel,
    canDelete: Boolean,
    snackbarHostState: SnackbarHostState,
    onDeleted: () -> Unit
) {
    val resources = LocalResources.current
    val currentOnDeleted by rememberUpdatedState(onDeleted)
    val toDelete by viewModel.toDelete.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.events.collect { event ->
            when (event) {
                CharacterMenuEvent.Deleted -> currentOnDeleted()
                is CharacterMenuEvent.DeleteFailed -> snackbarHostState.showSnackbar(event.reason.text(resources))
            }
        }
    }
    toDelete?.let { DeleteCharacterDialog(it.name, it.isDeleting, canDelete, viewModel::onConfirmDelete, viewModel::onDismissDelete) }
}

/** What the character is called until the form is saved. */
private val CreateCharacterUiState.savedName: String get() = original?.name ?: form.name

@Composable
fun CreateCharacterContent(
    uiState: CreateCharacterUiState,
    onBack: () -> Unit,
    onFormChange: (CharacterCard) -> Unit,
    onChangePicture: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
    modifier: Modifier = Modifier,
    onStartChat: () -> Unit = {},
    onRetryLoad: () -> Unit = {},
    onOpenList: (CharacterTextList) -> Unit = {},
    draftEvents: DraftEvents = DraftEvents(),
    menuItems: CharacterMenuItems = CharacterMenuItems(),
    menuActions: CharacterMenuActions = CharacterMenuActions(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    // Keeps the form's scroll position and open More options while a list or a draft is shown.
    val pages = rememberSaveableStateHolder()
    val draft = uiState.draft
    // A locked phone would end the draft, so the screen stays on for it.
    val rootModifier = if (draft.step is DraftStep.Writing) modifier.keepScreenOn() else modifier
    val result = draft.result
    if (result != null) {
        DraftResultPage(result = result, card = uiState.form, counts = draft.counts, events = draftEvents, modifier = rootModifier)
    } else {
        FormPage(
            uiState = uiState,
            pages = pages,
            onBack = onBack,
            onFormChange = onFormChange,
            onChangePicture = onChangePicture,
            onSave = onSave,
            onStartChat = onStartChat,
            onRetryLoad = onRetryLoad,
            onOpenList = onOpenList,
            onDraft = draftEvents.onOpen,
            menuItems = menuItems,
            menuActions = menuActions,
            snackbarHostState = snackbarHostState,
            modifier = rootModifier
        )
    }
    if (draft.step is DraftStep.Asking || draft.step is DraftStep.Writing) DraftSheet(draft, uiState.form, draftEvents)
    draft.question?.let { DraftQuestionDialog(it, draftEvents) }
    if (uiState.showDiscard) {
        val title = if (uiState.isEditing) R.string.discard_changes_title else R.string.create_character_discard_title
        DiscardChangesDialog(
            title = stringResource(title),
            onDiscard = onDiscard,
            onKeepEditing = onKeepEditing
        )
    }
}

/** The form, or the list that is open in its place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormPage(
    uiState: CreateCharacterUiState,
    pages: SaveableStateHolder,
    onBack: () -> Unit,
    onFormChange: (CharacterCard) -> Unit,
    onChangePicture: () -> Unit,
    onSave: () -> Unit,
    onStartChat: () -> Unit,
    onRetryLoad: () -> Unit,
    onOpenList: (CharacterTextList) -> Unit,
    onDraft: () -> Unit,
    menuItems: CharacterMenuItems,
    menuActions: CharacterMenuActions,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val openList = uiState.openList
    val title = when {
        openList != null -> openList.title
        uiState.isEditing -> R.string.edit_character_title
        else -> R.string.create_character_title
    }
    var info by rememberSaveable { mutableStateOf<CharacterInfo?>(null) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                },
                actions = {
                    // Only for a character that exists, and over the form itself.
                    if (uiState.isEditing && uiState.load == CardLoad.Loaded && openList == null) {
                        CharacterMenu(uiState.savedName, menuItems, enabled = !uiState.isSaving, menuActions)
                    }
                }
            )
        },
        bottomBar = {
            when {
                uiState.load != CardLoad.Loaded -> Unit
                openList != null -> DoneBar(onDone = onBack)
                else -> SaveBar(uiState = uiState, onSave = onSave, onStartChat = onStartChat, onInfo = { info = it })
            }
        }
    ) { innerPadding ->
        val bodyModifier = Modifier.padding(innerPadding)
        when (uiState.load) {
            CardLoad.Loading -> CardLoading(bodyModifier)
            CardLoad.Failed -> CardLoadFailed(onRetry = onRetryLoad, modifier = bodyModifier)
            CardLoad.Loaded -> if (openList != null) {
                TextListPage(list = openList, uiState = uiState, onFormChange = onFormChange, onInfo = { info = it }, modifier = bodyModifier)
            } else {
                pages.SaveableStateProvider(FORM_PAGE) {
                    CharacterForm(
                        uiState = uiState,
                        onFormChange = onFormChange,
                        onChangePicture = onChangePicture,
                        onOpenList = onOpenList,
                        onInfo = { info = it },
                        modifier = bodyModifier,
                        onDraft = onDraft
                    )
                }
            }
        }
    }

    info?.let { CharacterInfoSheet(info = it, onDismiss = { info = null }) }
}

private const val FORM_PAGE = "form"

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
                form = CharacterCard("Dr: Who?", "A traveler in time.", "Hello! Run!"),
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
            uiState = CreateCharacterUiState(form = CharacterCard("Ash", "A ranger."), isSaving = true),
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

@Preview(name = "Discard dialog", showBackground = true)
@Composable
private fun CreateCharacterDiscardPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(form = CharacterCard("Ash"), showDiscard = true),
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}

private val editedForm = CharacterCard("Seraphina", "A guardian of the forest glade.", "Welcome back, traveler.")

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

@Preview(name = "Edit · just imported · light", showBackground = true)
@Preview(name = "Edit · just imported · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EditCharacterImportedPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(form = editedForm, editingId = "Seraphina.png", original = editedForm, isImported = true),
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

@Preview(name = "Edit · greetings not saved", showBackground = true)
@Composable
private fun EditCharacterGreetingsFailedPreview() {
    TravelingTavernTheme {
        CreateCharacterContent(
            uiState = CreateCharacterUiState(
                form = editedForm.copy(otherGreetings = listOf("The glade is quiet today.")),
                editingId = "Seraphina.png",
                original = editedForm,
                error = CreateCharacterError.GreetingsNotSaved
            ),
            onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }
}
