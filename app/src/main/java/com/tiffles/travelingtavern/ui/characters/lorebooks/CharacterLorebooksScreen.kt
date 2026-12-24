package com.tiffles.travelingtavern.ui.characters.lorebooks

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.ui.characters.lorebooks.components.AddLorebooksSheet
import com.tiffles.travelingtavern.ui.characters.lorebooks.components.PrimaryLorebookCard
import com.tiffles.travelingtavern.ui.components.CharacterAvatar
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.components.LorebookRow
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.components.entryCountLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

@Composable
fun CharacterLorebooksScreen(
    onBack: () -> Unit,
    onOpenLorebook: (name: String) -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: CharacterLorebooksViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    // A failure shows inside the sheet while it's open (the sheet would cover a snackbar).
    var sheetError by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                CharacterLorebooksEvent.Added -> {
                    sheetOpen = false
                    sheetError = null
                    null
                }
                CharacterLorebooksEvent.AddFailed -> resources.getString(R.string.character_lorebooks_add_failed)
                is CharacterLorebooksEvent.UntieFailed -> resources.getString(R.string.character_lorebooks_untie_failed, event.name)
            }
            when {
                message == null -> Unit
                sheetOpen -> sheetError = message
                else -> snackbar.showSnackbar(message)
            }
        }
    }

    CharacterLorebooksContent(
        uiState = uiState,
        onBack = onBack,
        onOpenLorebook = onOpenLorebook,
        onUntie = viewModel::requestUntie,
        onAdd = {
            sheetError = null
            sheetOpen = true
        },
        onRetry = viewModel::retry,
        onOpenServerSettings = onOpenServerSettings,
        onOpenFullSillyTavern = onOpenFullSillyTavern,
        snackbar = snackbar
    )

    val success = uiState as? CharacterLorebooksUiState.Success
    if (sheetOpen && success != null) {
        AddLorebooksSheet(
            options = success.addOptions,
            onAdd = {
                sheetError = null
                viewModel.add(it)
            },
            onUntie = {
                sheetError = null
                viewModel.requestUntie(it)
            },
            onDismiss = {
                sheetOpen = false
                sheetError = null
            },
            isAdding = success.isAdding,
            errorMessage = sheetError
        )
    }
    val untie = success?.untie
    if (success != null && untie != null) {
        ConfirmDialog(
            title = stringResource(R.string.lorebook_untie_title, untie.name, success.character.name),
            message = stringResource(R.string.lorebook_untie_message),
            confirmLabel = stringResource(R.string.lorebook_untie_action),
            onConfirm = viewModel::confirmUntie,
            onDismiss = viewModel::cancelUntie,
            note = if (untie.isPrimary) stringResource(R.string.lorebook_untie_primary_note) else null
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterLorebooksContent(
    uiState: CharacterLorebooksUiState,
    onBack: () -> Unit,
    onOpenLorebook: (name: String) -> Unit,
    onUntie: (name: String) -> Unit,
    onAdd: () -> Unit,
    onRetry: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val success = uiState as? CharacterLorebooksUiState.Success
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { TitleWithCharacter(success?.character) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = { if (success != null) AddButton(enabled = !success.isAdding, onClick = onAdd) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                CharacterLorebooksUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                is CharacterLorebooksUiState.Error -> ConnectionBanner(
                    error = uiState.error,
                    onRetry = onRetry,
                    onOpenServerSettings = onOpenServerSettings,
                    onOpenFullSillyTavern = onOpenFullSillyTavern,
                    modifier = Modifier.padding(16.dp)
                )
                CharacterLorebooksUiState.NotFound -> SectionText(stringResource(R.string.chat_character_not_found))
                is CharacterLorebooksUiState.Success -> LinkList(uiState, onOpenLorebook, onUntie)
            }
        }
    }
}

/** "Lorebooks" with the character's picture and name, as the screen's title. */
@Composable
private fun TitleWithCharacter(character: CharacterSummary?) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        character?.let { CharacterAvatar(imageUrl = it.avatarUrl, name = it.name, size = 36.dp) }
        Column {
            Text(stringResource(R.string.character_lorebooks_title))
            character?.let {
                Text(
                    text = it.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LinkList(state: CharacterLorebooksUiState.Success, onOpenLorebook: (String) -> Unit, onUntie: (String) -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "primary-header") { SectionHeader(stringResource(R.string.character_lorebooks_primary)) }
        item(key = "primary") {
            val primary = state.primary
            if (primary == null) {
                SectionText(stringResource(R.string.character_lorebooks_no_primary))
            } else {
                PrimaryLorebookCard(
                    card = primary,
                    onOpen = { onOpenLorebook(primary.lorebook.name) },
                    onUntie = { onUntie(primary.lorebook.name) },
                    enabled = primary.lorebook.name !in state.saving,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                )
            }
        }
        item(key = "additional-header") {
            val count = state.additional.size
            SectionHeader(
                if (count == 0) stringResource(R.string.character_lorebooks_additional)
                else stringResource(R.string.character_lorebooks_additional_count, count)
            )
        }
        if (state.additional.isEmpty()) {
            item(key = "no-additional") { SectionText(stringResource(R.string.character_lorebooks_no_additional)) }
        }
        items(state.additional, key = { "lorebook:${it.lorebook.name}" }) { card ->
            AdditionalRow(
                card = card,
                enabled = card.lorebook.name !in state.saving,
                onOpen = { onOpenLorebook(card.lorebook.name) },
                onUntie = { onUntie(card.lorebook.name) }
            )
        }
    }
}

/** One Additional Lorebook: tap opens it, ✕ unties it (after the confirmation). */
@Composable
private fun AdditionalRow(card: LorebookCard, enabled: Boolean, onOpen: () -> Unit, onUntie: () -> Unit) {
    val entries = entryCountLabel(card.lorebook.entryCount)
    LorebookRow(
        card = card,
        supportingText = if (card.lorebook.isGlobal) stringResource(R.string.character_lorebooks_global, entries) else entries,
        modifier = Modifier.clickable(enabled = enabled, onClick = onOpen)
    ) {
        IconButton(onClick = onUntie, enabled = enabled) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.character_lorebooks_untie, card.lorebook.name))
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp).semantics { heading() }
    )
}

@Composable
private fun SectionText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/** The screen's one filled button, at the bottom. */
@Composable
private fun AddButton(enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)
    ) {
        Icon(Icons.Filled.Add, contentDescription = null)
        Text(stringResource(R.string.character_lorebooks_add), modifier = Modifier.padding(start = 8.dp))
    }
}

private fun previewCard(name: String, entries: Int, global: Boolean = false) =
    LorebookCard(Lorebook(name, entries, global, emptyList(), emptyList()), emptyList())

private val previewState = CharacterLorebooksUiState.Success(
    character = CharacterSummary("Mara.png", "Mara Quinn", "", "", null),
    primary = previewCard("Harbor City", 24),
    additional = listOf(previewCard("Quinn Family History", 9), previewCard("Smugglers of the Bay", 15, global = true)),
    addOptions = emptyList()
)

@Preview(name = "Lorebooks · light", showBackground = true)
@Preview(name = "Lorebooks · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterLorebooksPreview() {
    TravelingTavernTheme {
        CharacterLorebooksContent(
            uiState = previewState,
            onBack = {}, onOpenLorebook = {}, onUntie = {}, onAdd = {},
            onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {}
        )
    }
}

@Preview(name = "No Primary, nothing Additional", showBackground = true)
@Composable
private fun CharacterLorebooksEmptyPreview() {
    TravelingTavernTheme {
        CharacterLorebooksContent(
            uiState = previewState.copy(primary = null, additional = emptyList()),
            onBack = {}, onOpenLorebook = {}, onUntie = {}, onAdd = {},
            onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {}
        )
    }
}
