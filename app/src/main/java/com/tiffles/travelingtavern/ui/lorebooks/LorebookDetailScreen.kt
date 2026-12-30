package com.tiffles.travelingtavern.ui.lorebooks

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookTie
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteSheet
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.components.CropFrame
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.LOREBOOK_COVER_RATIO
import com.tiffles.travelingtavern.ui.components.LorebookCover
import com.tiffles.travelingtavern.ui.components.PhotoCropDialog
import com.tiffles.travelingtavern.ui.components.dialogs.UntieLorebookDialog
import com.tiffles.travelingtavern.ui.components.rememberImagePickers
import com.tiffles.travelingtavern.ui.lorebooks.components.ClearEntriesDialog
import com.tiffles.travelingtavern.ui.lorebooks.components.LorebookPictureSheet
import com.tiffles.travelingtavern.ui.lorebooks.components.PictureSheetPage
import com.tiffles.travelingtavern.ui.lorebooks.components.RemovePictureDialog
import com.tiffles.travelingtavern.ui.lorebooks.components.TieCharactersSheet
import com.tiffles.travelingtavern.ui.lorebooks.components.TiedToSection
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

@Composable
fun LorebookDetailScreen(
    onBack: () -> Unit,
    onOpenEntry: (lorebook: String, uid: Int?) -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: LorebookDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failedMessage = stringResource(R.string.lorebook_action_failed)
    val pictureFailedMessage = stringResource(R.string.lorebook_picture_failed)
    var deleteSheetOpen by rememberSaveable { mutableStateOf(false) }
    var clearDialogOpen by rememberSaveable { mutableStateOf(false) }
    var pictureSheet by rememberSaveable { mutableStateOf<PictureSheetPage?>(null) }
    var removePictureOpen by rememberSaveable { mutableStateOf(false) }
    var tieSheetOpen by rememberSaveable { mutableStateOf(false) }
    // A failed tie shows inside the sheet while it's open (the sheet would cover a snackbar).
    var tieFailedInSheet by rememberSaveable { mutableStateOf(false) }
    val tieFailedMessage = stringResource(R.string.lorebook_tie_failed)
    // A picked photo goes through the crop step first. The sheet stays open (greyed out while
    // it saves) and closes once the photo is saved; Cancel in the crop step returns to it.
    var cropUri by rememberSaveable { mutableStateOf<String?>(null) }
    // A character's picture is framed the same way; only the framing is saved.
    var cropCharacterId by rememberSaveable { mutableStateOf<String?>(null) }
    val pickers = rememberImagePickers(onPicked = { cropUri = it })

    LaunchedEffect(viewModel) { viewModel.closed.collect { onBack() } }
    LaunchedEffect(viewModel) { viewModel.entriesCleared.collect { clearDialogOpen = false } }
    LaunchedEffect(viewModel) {
        viewModel.actionFailed.collect {
            deleteSheetOpen = false
            clearDialogOpen = false
            snackbar.showSnackbar(failedMessage)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.tieFailed.collect {
            if (tieSheetOpen) tieFailedInSheet = true else snackbar.showSnackbar(tieFailedMessage)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.pictureSaved.collect {
            pictureSheet = null
            removePictureOpen = false
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.pictureFailed.collect {
            pictureSheet = null
            removePictureOpen = false
            snackbar.showSnackbar(pictureFailedMessage)
        }
    }

    LorebookDetailContent(
        name = viewModel.name,
        uiState = uiState,
        snackbar = snackbar,
        onBack = onBack,
        onGlobalChange = viewModel::setGlobal,
        onEntryClick = { onOpenEntry(viewModel.name, it) },
        onAddEntry = { onOpenEntry(viewModel.name, null) },
        onPictureClick = { pictureSheet = PictureSheetPage.Options },
        onEditTies = { tieSheetOpen = true },
        onClearClick = { clearDialogOpen = true },
        onDeleteClick = { deleteSheetOpen = true },
        onRetry = viewModel::retry,
        onOpenServerSettings = onOpenServerSettings,
        onOpenFullSillyTavern = onOpenFullSillyTavern
    )

    val success = uiState as? LorebookDetailUiState.Success
    if (tieSheetOpen && success != null) {
        TieCharactersSheet(
            options = success.tieOptions,
            onTieChange = { id, tied ->
                tieFailedInSheet = false
                viewModel.setTie(id, tied)
            },
            onDismiss = {
                tieSheetOpen = false
                tieFailedInSheet = false
            },
            enabled = !success.isWorking,
            failed = tieFailedInSheet
        )
    }
    val untying = success?.untieCharacter
    if (success != null && untying != null) {
        UntieLorebookDialog(
            lorebookName = success.name,
            characterName = untying.name,
            isPrimary = success.untieIsPrimary,
            onConfirm = viewModel::confirmUntie,
            onDismiss = viewModel::cancelUntie
        )
    }
    if (deleteSheetOpen && success != null) {
        ConfirmDeleteSheet(
            title = stringResource(R.string.lorebook_delete_title, success.name),
            message = stringResource(R.string.lorebook_delete_message),
            details = deleteDetails(success),
            isWorking = success.isWorking,
            onConfirm = viewModel::delete,
            onDismiss = { deleteSheetOpen = false }
        )
    }
    if (clearDialogOpen && success != null && success.entries.isNotEmpty()) {
        ClearEntriesDialog(
            lorebookName = success.name,
            entries = success.entries,
            isWorking = success.isWorking,
            onConfirm = viewModel::clearEntries,
            onDismiss = { clearDialogOpen = false }
        )
    }
    val sheetPage = pictureSheet
    if (sheetPage != null && success != null) {
        LorebookPictureSheet(
            page = sheetPage,
            hasPicture = success.picture != null,
            characters = success.pictureCharacters,
            isWorking = success.isWorking,
            onChoosePhoto = pickers::choosePhoto,
            onBrowseFiles = pickers::browseFiles,
            onUseCharacter = { pictureSheet = PictureSheetPage.Characters },
            onPickCharacter = { character ->
                // A character without a picture has nothing to frame: keep the automatic crop.
                if (character.portraitUrl.isBlank()) viewModel.useCharacterPicture(character, crop = null)
                else cropCharacterId = character.id
            },
            onRemove = {
                pictureSheet = null
                removePictureOpen = true
            },
            onDismiss = { if (!success.isWorking) pictureSheet = null }
        )
    }
    val pickedUri = cropUri
    if (pickedUri != null) {
        PhotoCropDialog(
            imageUri = pickedUri,
            frameAspect = LOREBOOK_COVER_RATIO,
            onUse = { crop ->
                cropUri = null
                viewModel.usePhoto(pickedUri, crop)
            },
            onCancel = { cropUri = null }
        )
    }
    val framedCharacter = success?.pictureCharacters?.find { it.id == cropCharacterId }
    if (framedCharacter != null) {
        PhotoCropDialog(
            imageUri = framedCharacter.portraitUrl,
            frameAspect = LOREBOOK_COVER_RATIO,
            onUse = { crop ->
                cropCharacterId = null
                viewModel.useCharacterPicture(framedCharacter, crop)
            },
            onCancel = { cropCharacterId = null },
            // Starts where the automatic crop is: the top of the picture, where the face usually is.
            initialFrame = CropFrame(centerY = 0f)
        )
    }
    if (removePictureOpen && success != null) {
        RemovePictureDialog(
            lorebookName = success.name,
            isPhoto = success.picture is LorebookPicture.Photo,
            isWorking = success.isWorking,
            onConfirm = viewModel::removePicture,
            onDismiss = { removePictureOpen = false }
        )
    }
}

/**
 * The links a delete leaves behind (Additional links go with the lorebook): the characters that
 * keep it as their Primary Lorebook, then the personas it's attached to, then "Its picture is
 * deleted too." when it has a photo (a character's picture stays with the character).
 */
@Composable
internal fun deleteDetails(state: LorebookDetailUiState.Success): List<String> = listOfNotNull(
    primaryLine(state.primaryCharacters),
    personaLine(state.personaNames),
    stringResource(R.string.lorebook_delete_photo).takeIf { state.picture is LorebookPicture.Photo }
)

@Composable
private fun primaryLine(characters: List<CharacterSummary>): String? {
    if (characters.isEmpty()) return null
    val names = characters.joinToString(", ") { it.name }
    return pluralStringResource(R.plurals.lorebook_delete_linked_primary, characters.size, names)
}

@Composable
private fun personaLine(personaNames: List<String>): String? {
    if (personaNames.isEmpty()) return null
    val currentPersona = stringResource(R.string.lorebook_current_persona)
    return stringResource(R.string.lorebook_delete_linked, personaNames.joinToString(", ") { it.ifBlank { currentPersona } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LorebookDetailContent(
    name: String,
    uiState: LorebookDetailUiState,
    onBack: () -> Unit,
    onGlobalChange: (Boolean) -> Unit,
    onEntryClick: (uid: Int?) -> Unit,
    onAddEntry: () -> Unit,
    onPictureClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onRetry: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    modifier: Modifier = Modifier,
    onEditTies: () -> Unit = {},
    onClearClick: () -> Unit = {},
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                },
                actions = {
                    if (uiState is LorebookDetailUiState.Success) {
                        OverflowMenu(canClear = uiState.entries.isNotEmpty(), onClearClick = onClearClick, onDeleteClick = onDeleteClick)
                    }
                }
            )
        },
        floatingActionButton = {
            if (uiState is LorebookDetailUiState.Success) {
                FloatingActionButton(onClick = onAddEntry) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.lorebook_add_entry))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            DetailBody(
                uiState = uiState,
                actions = EntryListActions(onGlobalChange, onEntryClick, onAddEntry, onPictureClick, onEditTies),
                onRetry = onRetry,
                onOpenServerSettings = onOpenServerSettings,
                onOpenFullSillyTavern = onOpenFullSillyTavern
            )
        }
    }
}

@Composable
private fun OverflowMenu(canClear: Boolean, onClearClick: () -> Unit, onDeleteClick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.lorebook_more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (canClear) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lorebook_clear)) },
                    onClick = {
                        open = false
                        onClearClick()
                    }
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.lorebook_delete)) },
                onClick = {
                    open = false
                    onDeleteClick()
                }
            )
        }
    }
}

/** What the loaded detail's rows can do. */
private class EntryListActions(
    val onGlobalChange: (Boolean) -> Unit,
    val onEntryClick: (Int?) -> Unit,
    val onAddEntry: () -> Unit,
    val onPictureClick: () -> Unit,
    val onEditTies: () -> Unit
)

@Composable
private fun DetailBody(
    uiState: LorebookDetailUiState,
    actions: EntryListActions,
    onRetry: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit
) {
    when (uiState) {
        LorebookDetailUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is LorebookDetailUiState.Error -> ConnectionBanner(
            error = uiState.error,
            onRetry = onRetry,
            onOpenServerSettings = onOpenServerSettings,
            onOpenFullSillyTavern = onOpenFullSillyTavern,
            modifier = Modifier.padding(16.dp)
        )
        LorebookDetailUiState.NotFound -> MessageText(stringResource(R.string.lorebook_not_found))
        LorebookDetailUiState.LoadFailed -> EmptyState(
            message = stringResource(R.string.lorebook_load_failed),
            actionLabel = stringResource(R.string.lorebook_retry),
            onAction = onRetry
        )
        is LorebookDetailUiState.Success -> EntryList(uiState, actions)
    }
}

@Composable
private fun MessageText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(16.dp)
    )
}

@Composable
private fun EntryList(state: LorebookDetailUiState.Success, actions: EntryListActions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        // Bottom padding keeps the last entry clear of the FAB.
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        item(key = "picture") { PictureHeader(state, actions.onPictureClick) }
        item(key = "global") { GlobalRow(state, actions.onGlobalChange) }
        item(key = "tied") {
            TiedToSection(
                ties = state.ties,
                personaNames = state.personaNames,
                onEdit = actions.onEditTies,
                enabled = !state.isWorking,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        if (state.entries.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    message = stringResource(R.string.lorebook_no_entries),
                    actionLabel = stringResource(R.string.lorebook_add_entry),
                    onAction = actions.onAddEntry,
                    modifier = Modifier.padding(top = 32.dp)
                )
            }
        }
        items(state.entries, key = { it.uid ?: -1 }) { entry ->
            EntryCard(
                entry = entry,
                onClick = { actions.onEntryClick(entry.uid) },
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)
            )
        }
    }
}

/**
 * The lorebook's cover, small and centered, as on the Lorebooks grid (the book tile when none). It
 * is the only way to the Picture sheet, so TalkBack reads it as a "Change picture" button.
 */
@Composable
private fun PictureHeader(state: LorebookDetailUiState.Success, onClick: () -> Unit) {
    val label = stringResource(R.string.picture_change)
    Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        LorebookCover(
            coverUrl = state.coverUrl,
            fromTop = state.coverIsPortrait,
            crop = state.coverCrop,
            modifier = Modifier
                .width(HEADER_PICTURE_WIDTH)
                .clip(MaterialTheme.shapes.large)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label }
        )
    }
}

private val HEADER_PICTURE_WIDTH = 120.dp

@Composable
private fun GlobalRow(state: LorebookDetailUiState.Success, onGlobalChange: (Boolean) -> Unit) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        trailingContent = {
            Switch(checked = state.isGlobal, onCheckedChange = onGlobalChange, enabled = !state.isWorking)
        }
    ) {
        Text(stringResource(R.string.lorebook_global))
    }
}

/** One entry on its own card, so it's clear where one ends and the next starts. The whole card opens it. */
@Composable
private fun EntryCard(entry: LorebookEntry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = entry.title.ifBlank { stringResource(R.string.lorebook_untitled_entry) },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                EntrySummary(entry)
            }
            if (!entry.enabled) {
                Text(
                    text = stringResource(R.string.lorebook_entry_off),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun EntrySummary(entry: LorebookEntry) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (entry.keywords.isNotEmpty()) KeywordChips(entry.keywords)
        if (entry.content.isNotBlank()) {
            Text(
                text = entry.content.replace(WHITESPACE, " ").trim(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Keywords as small neutral pills (labels, not buttons). */
@Composable
private fun KeywordChips(keywords: List<String>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        maxLines = 2
    ) {
        keywords.forEach { keyword ->
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Text(
                    text = keyword,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

private val WHITESPACE = Regex("\\s+")

private val previewEntries = listOf(
    LorebookEntry(0, "Eldoria", listOf("eldoria", "wood", "forest"), "A magical forest in the far west.", true),
    LorebookEntry(1, "", listOf("glade"), "The Glade is a sunlit clearing.", false)
)

@Preview(name = "Detail · light", showBackground = true)
@Preview(name = "Detail · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LorebookDetailContentPreview() {
    TravelingTavernTheme {
        LorebookDetailContent(
            name = "Eldoria",
            uiState = LorebookDetailUiState.Success(
                name = "Eldoria",
                entries = previewEntries,
                isGlobal = false,
                primaryCharacters = emptyList(),
                personaNames = emptyList(),
                isWorking = false,
                ties = listOf(LorebookTie(CharacterSummary("Seraphina.png", "Seraphina", "", "", null), isPrimary = false))
            ),
            onBack = {}, onGlobalChange = {}, onEntryClick = {}, onAddEntry = {}, onPictureClick = {}, onDeleteClick = {},
            onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {}
        )
    }
}

@Preview(name = "No entries", showBackground = true)
@Composable
private fun LorebookDetailEmptyPreview() {
    TravelingTavernTheme {
        LorebookDetailContent(
            name = "New lorebook",
            uiState = LorebookDetailUiState.Success("New lorebook", emptyList(), false, emptyList(), emptyList(), false),
            onBack = {}, onGlobalChange = {}, onEntryClick = {}, onAddEntry = {}, onPictureClick = {}, onDeleteClick = {},
            onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {}
        )
    }
}
