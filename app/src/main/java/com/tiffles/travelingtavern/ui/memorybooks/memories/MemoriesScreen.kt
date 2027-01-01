package com.tiffles.travelingtavern.ui.memorybooks.memories

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.ui.chat.ChatLorebookViewModel
import com.tiffles.travelingtavern.ui.chat.ChatMemoryReviewViewModel
import com.tiffles.travelingtavern.ui.chat.components.ChatLorebookSheet
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.components.outlinedButtonColors
import com.tiffles.travelingtavern.ui.memorybooks.memories.components.ChatLorebookCard
import com.tiffles.travelingtavern.ui.memorybooks.memories.components.MemoryCard
import com.tiffles.travelingtavern.ui.memorybooks.memories.components.SeparateBookCard
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionHost
import com.tiffles.travelingtavern.ui.memorybooks.review.MemoryReviewEffect
import com.tiffles.travelingtavern.ui.memorybooks.review.MemoryReviewEndNotice
import com.tiffles.travelingtavern.ui.memorybooks.review.ReviewMemoryEnd
import com.tiffles.travelingtavern.ui.memorybooks.summaries.nameRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Memories screen's taps, grouped so previews and tests stay readable. */
data class MemoriesActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSelectKind: (MemoryKind) -> Unit = {},
    val onOpenMemory: (book: String, uid: Int) -> Unit = { _, _ -> },
    val onChooseLorebook: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {},
    val onMakeMemory: () -> Unit = {},
    val onChooseMessages: () -> Unit = {},
    val onMakeSummary: () -> Unit = {},
    val onOpenChat: () -> Unit = {},
    val onDismissSummaryRun: () -> Unit = {},
    val onDismissMemoryFailure: () -> Unit = {}
)

/**
 * A chat's Memories, over Chat, with the chat's lorebook at the top: Change, or Choose a lorebook without one,
 * opens the chat's lorebook sheet. In Manual mode Memory Books picks the book for memories itself.
 * A memory preview for this chat opens Review memory here too, as it does over Chat.
 */
@Composable
fun MemoriesScreen(
    onBack: () -> Unit,
    onOpenMemory: (book: String, uid: Int) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onOpenReview: (PendingReview) -> Unit,
    onChooseMessages: () -> Unit,
    onMakeSummary: (characterId: String, chatFile: String, kind: SummaryKind?) -> Unit,
    reviewEnd: ReviewMemoryEnd?,
    onReviewEndShown: () -> Unit,
    viewModel: MemoriesViewModel = hiltViewModel(),
    lorebookViewModel: ChatLorebookViewModel = hiltViewModel(),
    memoryReviewViewModel: ChatMemoryReviewViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lorebookState by lorebookViewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(memoryReviewViewModel) { memoryReviewViewModel.onChatShown(true) }
    MemoryReviewEffect(memoryReviewViewModel, onOpenReview)
    MemoryReviewEndNotice(reviewEnd, snackbar, onReviewEndShown)
    MemoryQuestionHost(isShown = true, snackbar, onChooseMessages, onMakeSummary)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                MemoriesEvent.MemorySaved -> resources.getString(R.string.memories_saved)
                MemoriesEvent.MakeFailed -> resources.getString(R.string.memories_make_failed)
                MemoriesEvent.ChatLoading -> resources.getString(R.string.chat_loading_try_again)
                is MemoriesEvent.SummarySaved -> resources.getString(R.string.memories_summary_saved, resources.getString(event.kind.nameRes()))
            }
            snackbar.showSnackbar(message)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onShown() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onHidden() }
    MemoriesContent(
        uiState = uiState,
        actions = MemoriesActions(
            onBack = onBack,
            onRetry = viewModel::retry,
            onSelectKind = viewModel::selectKind,
            onOpenMemory = onOpenMemory,
            onChooseLorebook = { lorebookViewModel.open(viewModel.chatFile) },
            onOpenFullSillyTavern = onOpenFullSillyTavern,
            onMakeMemory = viewModel::makeMemory,
            onChooseMessages = onChooseMessages,
            onMakeSummary = { onMakeSummary(viewModel.characterId, viewModel.chatFile, null) },
            // Memories lies over its chat.
            onOpenChat = onBack,
            onDismissSummaryRun = viewModel::dismissSummaryRun,
            onDismissMemoryFailure = viewModel::dismissMemoryFailure
        ),
        snackbar = snackbar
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
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.memories_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = { (uiState as? MemoriesUiState.Ready)?.let { MakeMemoryBar(it.make, canMakeSummary = it.book.canMakeSummary, actions = actions) } },
        snackbarHost = { SnackbarHost(snackbar) }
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
                // The banner stays above the list: as its first item it could appear out of sight.
                is MemoriesUiState.Ready -> Column {
                    if (uiState.memoryFailed) MemoryFailedBanner(actions.onDismissMemoryFailure)
                    uiState.summaryRun?.let { SummaryRunBanner(it, actions) }
                    MemoryList(uiState, actions)
                }
            }
        }
    }
}

@Composable
private fun NoBook(state: MemoriesUiState.NoBook, actions: MemoriesActions) {
    if (state.manual) {
        Column {
            ChatLorebookCard(state.lorebook, actions.onChooseLorebook, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
            EmptyState(
                message = stringResource(R.string.memories_no_book_manual),
                actionLabel = stringResource(R.string.memory_jobs_open_full),
                onAction = actions.onOpenFullSillyTavern
            )
        }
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
        state.separateBook?.let { item(key = "memory book") { SeparateBookCard(it, Modifier.padding(top = 8.dp)) } }
        item(key = "lorebook") {
            ChatLorebookCard(state.lorebook, actions.onChooseLorebook, if (state.separateBook == null) Modifier.padding(top = 8.dp) else Modifier)
        }
        item(key = "status") { StatusLine(state) }
        if (state.kinds.size > 1) item(key = "chips") { KindChips(state, actions.onSelectKind) }
        if (state.cards.isEmpty() && state.fromOtherChats.isEmpty()) {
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
        if (state.fromOtherChats.isNotEmpty()) item(key = "other chats") { OtherChatsHeader() }
        items(state.fromOtherChats, key = { it.uid }) { entry ->
            MemoryCard(entry = entry, onClick = { actions.onOpenMemory(state.bookName, entry.uid) })
        }
    }
}

@Composable
private fun OtherChatsHeader() {
    Text(
        stringResource(R.string.memories_other_chats),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() }
    )
}

/** Memory Books began a memory of this chat, and it failed. */
@Composable
private fun MemoryFailedBanner(onDismiss: () -> Unit) {
    InlineBanner(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        actions = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.memories_summary_dismiss)) } }
    ) {
        Text(stringResource(R.string.memories_not_made), style = MaterialTheme.typography.bodyMedium)
    }
}

/** A summary that failed, or that may or may not have been made, when Memory jobs can't show it. */
@Composable
private fun SummaryRunBanner(run: SummaryRun, actions: MemoriesActions) {
    val kind = stringResource(run.kind.nameRes())
    val message = if (run.state == SummaryRunState.Failed) R.string.memories_summary_failed else R.string.memories_summary_unknown
    InlineBanner(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        actions = {}
    ) {
        // The buttons go under the text: beside it they would leave it no room.
        Column {
            Text(stringResource(message, kind), style = MaterialTheme.typography.bodyMedium)
            FlowRow {
                TextButton(onClick = actions.onOpenFullSillyTavern) { Text(stringResource(R.string.memory_jobs_open_full)) }
                TextButton(onClick = actions.onDismissSummaryRun) { Text(stringResource(R.string.memories_summary_dismiss)) }
            }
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
        modifier = Modifier.fillMaxWidth()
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

/**
 * One filled Make a memory button and the line under it (what it covers, or why it is off), Choose
 * messages, which goes back to the chat to pick the messages there, and Make a summary where the app
 * can start one. While a SillyTavern pop-up waits, Open chat goes to it.
 */
@Composable
private fun MakeMemoryBar(make: MakeMemoryState, canMakeSummary: Boolean, actions: MemoriesActions) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(onClick = actions.onMakeMemory, enabled = make.enabled, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.memories_make))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = actions.onChooseMessages, contentPadding = TightButtonPadding, modifier = Modifier.weight(1f), colors = outlinedButtonColors()) {
                    Text(stringResource(R.string.choose_messages_button), textAlign = TextAlign.Center)
                }
                if (canMakeSummary) {
                    OutlinedButton(onClick = actions.onMakeSummary, contentPadding = TightButtonPadding, modifier = Modifier.weight(1f), colors = outlinedButtonColors()) {
                        Text(stringResource(R.string.memories_make_summary), textAlign = TextAlign.Center)
                    }
                }
            }
            Text(
                text = makeLine(make),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (make.block == MakeMemoryBlock.PopupWaiting) {
                TextButton(onClick = actions.onOpenChat) { Text(stringResource(R.string.memory_jobs_open_chat)) }
            }
        }
    }
}

/** Lets two buttons share a narrow screen's width with their labels on one line. */
private val TightButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

@Composable
private fun makeLine(make: MakeMemoryState): String = make.block?.let { stringResource(it.reasonRes()) }
    ?: make.profile?.let { stringResource(R.string.memories_make_from_profile, make.from, it) }
    ?: stringResource(R.string.memories_make_from, make.from)

/** The line that says why Make a memory is off. */
@StringRes
internal fun MakeMemoryBlock.reasonRes(): Int = when (this) {
    MakeMemoryBlock.PopupWaiting -> R.string.memories_make_popup_waiting
    MakeMemoryBlock.OtherRunning -> R.string.memories_make_working
    MakeMemoryBlock.ReplyRunning -> R.string.memories_make_reply_running
    MakeMemoryBlock.MemoryRunning -> R.string.memories_make_memory_running
    MakeMemoryBlock.NothingNew -> R.string.memories_make_nothing_new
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
    val otherChat = MemoryEntry(2, MemoryKind.Memory, MemoryTitle("[002] - ", "A ship with no crew", "", 2), "The Gull drifted in at dawn.", emptyList(), true, chatFile = "Mara - 2")
    val book = MemoryBook("Harbor Story", manual = false, boundary = 160, messageCount = 199, processing = false, previews = false, overlapAllowed = false, profile = "Main", entries = entries, canMakeSummary = true)
    val lorebook = LorebookCard(Lorebook("Harbor Story", 3, false, emptyList(), emptyList()), emptyList())
    TravelingTavernTheme {
        MemoriesContent(
            uiState = MemoriesUiState.Ready(book, listOf(MemoryKind.Memory, MemoryKind.Summary), MemoryKind.Memory, entries.take(1), MemoryCoverage(1, 160, 38), fromOtherChats = listOf(otherChat), lorebook = lorebook),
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
