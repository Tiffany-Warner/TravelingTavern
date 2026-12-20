package com.tiffles.travelingtavern.ui.memorybooks.memories

import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.ui.chat.ChatLorebookViewModel
import com.tiffles.travelingtavern.ui.chat.components.ChatLorebookSheet
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.memorybooks.memories.components.MemoryCard
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Memories screen's taps, grouped so previews and tests stay readable. */
data class MemoriesActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSelectKind: (MemoryKind) -> Unit = {},
    val onOpenMemory: (book: String, uid: Int) -> Unit = { _, _ -> },
    val onChooseLorebook: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {}
)

/**
 * A chat's Memories, over Chat. With no Memory Book yet, Choose a lorebook opens the chat's
 * lorebook sheet (the same one as Chat's ⋮ → Lorebook); in Manual mode Memory Books picks the book.
 */
@Composable
fun MemoriesScreen(
    onBack: () -> Unit,
    onOpenMemory: (book: String, uid: Int) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: MemoriesViewModel = hiltViewModel(),
    lorebookViewModel: ChatLorebookViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lorebookState by lorebookViewModel.uiState.collectAsStateWithLifecycle()
    MemoriesContent(
        uiState = uiState,
        actions = MemoriesActions(
            onBack = onBack,
            onRetry = viewModel::retry,
            onSelectKind = viewModel::selectKind,
            onOpenMemory = onOpenMemory,
            onChooseLorebook = { lorebookViewModel.open(viewModel.chatFile) },
            onOpenFullSillyTavern = onOpenFullSillyTavern
        )
    )
    if (lorebookState.isOpen) {
        ChatLorebookSheet(
            state = lorebookState,
            onPick = lorebookViewModel::pick,
            onRemove = lorebookViewModel::requestRemove,
            onConfirm = lorebookViewModel::confirm,
            onCancelConfirm = lorebookViewModel::cancelConfirm,
            onDismiss = {
                lorebookViewModel.dismiss()
                // A chat lorebook change saves the chat, not a lorebook: read the book again.
                viewModel.refresh()
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoriesContent(
    uiState: MemoriesUiState,
    actions: MemoriesActions,
    modifier: Modifier = Modifier,
    bottomBar: @Composable () -> Unit = {}
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { MemoriesTitle(uiState) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = bottomBar
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                MemoriesUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                MemoriesUiState.Failed -> InlineBanner(
                    modifier = Modifier.padding(16.dp),
                    actions = { TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.lorebook_retry)) } }
                ) {
                    Text(stringResource(R.string.memories_load_failed), style = MaterialTheme.typography.bodyMedium)
                }
                is MemoriesUiState.NoBook -> NoBook(uiState, actions)
                is MemoriesUiState.Ready -> MemoryList(uiState, actions)
            }
        }
    }
}

@Composable
private fun MemoriesTitle(uiState: MemoriesUiState) {
    Column {
        Text(stringResource(R.string.memories_title))
        val ready = uiState as? MemoriesUiState.Ready ?: return@Column
        val book = if (ready.book.manual) stringResource(R.string.memories_book_manual, ready.bookName)
        else stringResource(R.string.memories_book, ready.bookName)
        Text(book, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun NoBook(state: MemoriesUiState.NoBook, actions: MemoriesActions) {
    if (state.manual) {
        EmptyState(
            message = stringResource(R.string.memories_no_book_manual),
            actionLabel = stringResource(R.string.memory_jobs_open_full),
            onAction = actions.onOpenFullSillyTavern
        )
    } else {
        EmptyState(
            message = stringResource(R.string.memories_no_book),
            actionLabel = stringResource(R.string.memories_choose_lorebook),
            onAction = actions.onChooseLorebook
        )
    }
}

@Composable
private fun MemoryList(state: MemoriesUiState.Ready, actions: MemoriesActions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "status") { StatusLine(state) }
        if (state.kinds.size > 1) item(key = "chips") { KindChips(state, actions.onSelectKind) }
        if (state.cards.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.memories_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            }
        }
        items(state.cards, key = { it.uid }) { entry ->
            MemoryCard(entry = entry, onClick = { actions.onOpenMemory(state.bookName, entry.uid) })
        }
    }
}

/** "Memories cover messages 0–29 · 3 new since", or "No memories yet". */
@Composable
private fun StatusLine(state: MemoriesUiState.Ready) {
    val coverage = state.coverage
    val covered = coverage?.let { stringResource(R.string.memories_coverage, it.first, it.last) }
    val newSince = coverage?.let {
        if (it.newSince > 0) stringResource(R.string.memories_new_since, it.newSince) else stringResource(R.string.memories_up_to_date)
    }
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
    ) {
        Text(
            text = buildAnnotatedString {
                if (covered == null) {
                    append(stringResource(R.string.memories_none_yet))
                } else {
                    append(covered)
                    append(stringResource(R.string.memory_review_scene_separator))
                    withStyle(SpanStyle(color = if (coverage.newSince > 0) accent else MaterialTheme.colorScheme.onSurfaceVariant)) { append(newSince) }
                }
            },
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun KindChips(state: MemoriesUiState.Ready, onSelect: (MemoryKind) -> Unit) {
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        state.kinds.forEach { kind ->
            FilterChip(selected = kind == state.selected, onClick = { onSelect(kind) }, label = { Text(stringResource(kind.label())) })
        }
    }
}

private fun MemoryKind.label(): Int = when (this) {
    MemoryKind.Memory -> R.string.memories_kind_memories
    MemoryKind.Summary -> R.string.memories_kind_summaries
    MemoryKind.Tracker -> R.string.memories_kind_trackers
    MemoryKind.Clip -> R.string.memories_kind_clips
}

@Preview(name = "Memories · light", showBackground = true)
@Preview(name = "Memories · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoriesContentPreview() {
    val entries = listOf(
        MemoryEntry(4, MemoryKind.Memory, MemoryTitle("[004] - ", "The lighthouse keeper's warning", "", 4), "Mara reached the lighthouse at dusk.", listOf("lighthouse"), true, 120, 160),
        MemoryEntry(9, MemoryKind.Summary, MemoryTitle("[ARC 001] - ", "Harbor City", "", 1), "Mara came looking for her brother.", emptyList(), true, tier = 1)
    )
    val book = MemoryBook("Harbor Story", manual = false, boundary = 160, messageCount = 199, processing = false, previews = false, overlapAllowed = false, profile = "Main", entries = entries)
    TravelingTavernTheme {
        MemoriesContent(
            uiState = MemoriesUiState.Ready(book, listOf(MemoryKind.Memory, MemoryKind.Summary), MemoryKind.Memory, entries.take(1), MemoryCoverage(1, 160, 38)),
            actions = MemoriesActions()
        )
    }
}

@Preview(name = "Memories · no book", showBackground = true)
@Composable
private fun MemoriesNoBookPreview() {
    TravelingTavernTheme { MemoriesContent(uiState = MemoriesUiState.NoBook(manual = false), actions = MemoriesActions()) }
}

@Preview(name = "Memories · failed", showBackground = true)
@Composable
private fun MemoriesFailedPreview() {
    TravelingTavernTheme { MemoriesContent(uiState = MemoriesUiState.Failed, actions = MemoriesActions()) }
}
