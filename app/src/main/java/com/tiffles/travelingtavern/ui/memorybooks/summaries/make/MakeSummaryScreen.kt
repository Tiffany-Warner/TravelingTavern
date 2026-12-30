package com.tiffles.travelingtavern.ui.memorybooks.summaries.make

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySource
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.components.boldStart
import com.tiffles.travelingtavern.ui.memorybooks.summaries.make.components.MakeSummaryBar
import com.tiffles.travelingtavern.ui.memorybooks.summaries.make.components.MakeSummaryForm
import com.tiffles.travelingtavern.ui.memorybooks.summaries.manyNoun
import com.tiffles.travelingtavern.ui.memorybooks.summaries.nameRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Make a summary screen's taps, grouped so previews and tests stay readable. */
data class MakeSummaryActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSelectKind: (SummaryKind) -> Unit = {},
    val onTick: (uid: Int, ticked: Boolean) -> Unit = { _, _ -> },
    val onToggleAll: () -> Unit = {},
    val onLowerMinimum: () -> Unit = {},
    val onReview: (Boolean) -> Unit = {},
    val onOriginalsOff: (Boolean) -> Unit = {},
    val onMake: () -> Unit = {}
)

/** Make a summary, from Memories: starts one Arc, Chapter … in Memory Books and goes back ([onStarted]). */
@Composable
fun MakeSummaryScreen(onBack: () -> Unit, onStarted: () -> Unit, viewModel: MakeSummaryViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val started by rememberUpdatedState(onStarted)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                MakeSummaryEvent.Started -> {
                    started()
                    return@collect
                }
                MakeSummaryEvent.Changed -> R.string.make_summary_changed
                MakeSummaryEvent.Busy -> R.string.make_summary_busy
                MakeSummaryEvent.ChatLoading -> R.string.make_summary_loading
                MakeSummaryEvent.NotOpen -> R.string.make_summary_not_open
                MakeSummaryEvent.Failed -> R.string.make_summary_failed
                MakeSummaryEvent.NotSaved -> R.string.make_summary_not_saved
            }
            snackbar.showSnackbar(resources.getString(message))
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onShown() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onHidden() }
    MakeSummaryContent(
        uiState = uiState,
        actions = MakeSummaryActions(
            onBack = onBack,
            onRetry = viewModel::retry,
            onSelectKind = viewModel::selectKind,
            onTick = viewModel::setTicked,
            onToggleAll = viewModel::toggleAll,
            onLowerMinimum = viewModel::lowerMinimum,
            onReview = viewModel::setReview,
            onOriginalsOff = viewModel::setOriginalsOff,
            onMake = viewModel::make
        ),
        snackbar = snackbar
    )
}

/** Which info sheet is open. */
private enum class InfoTopic { Kinds, Originals }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MakeSummaryContent(
    uiState: MakeSummaryUiState,
    actions: MakeSummaryActions,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val ready = uiState as? MakeSummaryUiState.Ready
    var info by rememberSaveable { mutableStateOf<InfoTopic?>(null) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { MakeSummaryTitle(ready) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = { ready?.let { MakeSummaryBar(it, onMake = actions.onMake) } },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                MakeSummaryUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                MakeSummaryUiState.Failed -> InlineBanner(
                    modifier = Modifier.padding(16.dp),
                    actions = { TextButton(onClick = actions.onRetry) { Text(stringResource(R.string.lorebook_retry)) } }
                ) {
                    Text(stringResource(R.string.memories_load_failed), style = MaterialTheme.typography.bodyMedium)
                }
                is MakeSummaryUiState.Ready -> MakeSummaryForm(
                    state = uiState,
                    actions = actions,
                    onKindsInfo = { info = InfoTopic.Kinds },
                    onOriginalsInfo = { info = InfoTopic.Originals }
                )
            }
        }
    }
    when (info) {
        InfoTopic.Kinds -> KindsInfo(kinds = ready?.kinds.orEmpty(), onDismiss = { info = null })
        InfoTopic.Originals -> InfoSheet(
            title = stringResource(R.string.make_summary_originals),
            paragraphs = listOf(AnnotatedString(stringResource(R.string.make_summary_originals_info_text))),
            onDismiss = { info = null }
        )
        null -> Unit
    }
}

@Composable
private fun MakeSummaryTitle(ready: MakeSummaryUiState.Ready?) {
    Column {
        Text(stringResource(R.string.make_summary_title))
        if (ready == null) return@Column
        val book = if (ready.manual) R.string.memories_book_manual else R.string.memories_book
        Text(
            stringResource(book, ready.bookName),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/** What a summary is for, and one line per kind that has a chip. */
@Composable
private fun KindsInfo(kinds: List<SummaryKind>, onDismiss: () -> Unit) {
    InfoSheet(
        title = stringResource(R.string.make_summary_kinds_title),
        paragraphs = listOf(AnnotatedString(stringResource(R.string.make_summary_kinds_intro))) + kinds.map { kind ->
            boldStart(stringResource(kind.nameRes()), stringResource(R.string.make_summary_kinds_row, kind.source.manyNoun()))
        },
        note = stringResource(R.string.make_summary_kinds_note),
        onDismiss = onDismiss
    )
}

@Preview(name = "Make a summary · light", showBackground = true)
@Preview(name = "Make a summary · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MakeSummaryArcPreview() {
    fun memory(number: Int, title: String, first: Int, last: Int, chat: String = "Mara - 1") =
        SummarySource(number, null, MemoryTitle("[00$number] - ", title, "", number), first, last, chat)
    TravelingTavernTheme {
        MakeSummaryContent(
            uiState = MakeSummaryUiState.Ready(
                bookName = "Harbor Story", manual = false, kinds = listOf(SummaryKind.Arc, SummaryKind.Chapter), selected = SummaryKind.Arc,
                own = listOf(memory(1, "Arrival in Harbor City", 0, 40), memory(2, "A ship with no crew", 41, 81)),
                others = listOf(memory(3, "The other shore", 0, 30, "Mara - 2")),
                ticked = setOf(1, 2), mayBeOtherChats = false, minimum = 1, review = true, originalsOff = true, block = null
            ),
            actions = MakeSummaryActions()
        )
    }
}

@Preview(name = "Make a summary · below the minimum", showBackground = true)
@Composable
private fun MakeSummaryBelowMinimumPreview() {
    TravelingTavernTheme {
        MakeSummaryContent(
            uiState = MakeSummaryUiState.Ready(
                bookName = "Harbor Story", manual = false, kinds = listOf(SummaryKind.Arc, SummaryKind.Chapter), selected = SummaryKind.Chapter,
                own = listOf(SummarySource(8, SummaryKind.Arc, MemoryTitle("[ARC 001] - ", "Harbor City", "", 1), madeFrom = 5)),
                others = emptyList(), ticked = setOf(8), mayBeOtherChats = true, minimum = 5, review = true, originalsOff = true,
                block = MakeSummaryBlock.BelowMinimum(missing = 4)
            ),
            actions = MakeSummaryActions()
        )
    }
}

@Preview(name = "Make a summary · failed", showBackground = true)
@Composable
private fun MakeSummaryFailedPreview() {
    TravelingTavernTheme { MakeSummaryContent(uiState = MakeSummaryUiState.Failed, actions = MakeSummaryActions()) }
}
