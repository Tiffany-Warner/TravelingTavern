package com.tiffles.travelingtavern.ui.memorybooks.summaries.make.components

import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySource
import com.tiffles.travelingtavern.ui.components.InfoIcon
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.components.TextWithInfo
import com.tiffles.travelingtavern.ui.components.outlinedButtonColors
import com.tiffles.travelingtavern.ui.memorybooks.summaries.make.MakeSummaryActions
import com.tiffles.travelingtavern.ui.memorybooks.summaries.make.MakeSummaryUiState
import com.tiffles.travelingtavern.ui.memorybooks.summaries.manyNoun
import com.tiffles.travelingtavern.ui.memorybooks.summaries.nameRes
import com.tiffles.travelingtavern.ui.memorybooks.summaries.noun
import com.tiffles.travelingtavern.ui.memorybooks.summaries.withArticleRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The screen's scrolling part: the kind, a card when the book has too little for it, the entries and the switches. */
@Composable
internal fun MakeSummaryForm(
    state: MakeSummaryUiState.Ready,
    actions: MakeSummaryActions,
    onKindsInfo: () -> Unit,
    onOriginalsInfo: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        item(key = "kinds") { KindChips(state, actions.onSelectKind) }
        item(key = "kind line") {
            TextWithInfo(
                text = stringResource(R.string.make_summary_kind_line, stringResource(state.selected.withArticleRes()), state.selected.source.manyNoun()),
                infoLabel = stringResource(R.string.make_summary_kinds_info),
                onInfo = onKindsInfo,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
            )
        }
        if (state.available < state.minimum || state.available == 0) item(key = "minimum") { MinimumCard(state, actions.onLowerMinimum) }
        if (state.available > 0) item(key = "count") { CountLine(state, actions.onToggleAll) }
        sources(state.own, state, actions)
        if (state.mayBeOtherChats) item(key = "other chats possible") { QuietLine(stringResource(R.string.make_summary_other_chats_possible)) }
        if (state.others.isNotEmpty()) item(key = "other chats") { OtherChatsHeader() }
        sources(state.others, state, actions)
        item(key = "switches") { Switches(state, actions, onOriginalsInfo) }
    }
}

private fun LazyListScope.sources(entries: List<SummarySource>, state: MakeSummaryUiState.Ready, actions: MakeSummaryActions) {
    itemsIndexed(entries, key = { _, entry -> entry.uid }) { index, entry ->
        SourceRow(
            entry = entry,
            ticked = entry.uid in state.ticked,
            enabled = !state.working,
            onTick = { actions.onTick(entry.uid, it) },
            first = index == 0,
            last = index == entries.lastIndex
        )
    }
}

@Composable
private fun KindChips(state: MakeSummaryUiState.Ready, onSelect: (SummaryKind) -> Unit) {
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        state.kinds.forEach { kind ->
            FilterChip(
                selected = kind == state.selected,
                onClick = { onSelect(kind) },
                enabled = !state.working,
                label = { Text(stringResource(kind.nameRes())) }
            )
        }
    }
}

/** Fewer entries than Memory Books wants, with a button that lowers the number; or none at all. */
@Composable
private fun MinimumCard(state: MakeSummaryUiState.Ready, onLower: () -> Unit) {
    val article = stringResource(state.selected.withArticleRes())
    val source = state.selected.source
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.available == 0) {
                Text(stringResource(R.string.make_summary_none, source.manyNoun(), article), style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            // "a Chapter" inside a sentence, "A Chapter" at the start of one.
            val inSentence = article.replaceFirstChar { it.lowercase() }
            Text(
                stringResource(R.string.make_summary_minimum, state.minimum, source.noun(state.minimum), inSentence, state.available),
                style = MaterialTheme.typography.bodyLarge
            )
            OutlinedButton(onClick = onLower, enabled = !state.working, modifier = Modifier.fillMaxWidth(), colors = outlinedButtonColors()) {
                Text(stringResource(R.string.make_summary_lower, state.available))
            }
            Text(
                stringResource(R.string.make_summary_lower_note, inSentence),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** "5 of 6 memories", and Select all / Select none. */
@Composable
private fun CountLine(state: MakeSummaryUiState.Ready, onToggleAll: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.make_summary_count, state.ticked.size, state.available, state.selected.source.noun(state.available)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onToggleAll, enabled = !state.working) {
            Text(stringResource(if (state.allTicked) R.string.make_summary_select_none else R.string.make_summary_select_all))
        }
    }
}

@Composable
private fun QuietLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun OtherChatsHeader() {
    Text(
        stringResource(R.string.make_summary_other_chats),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() }
    )
}

@Composable
private fun Switches(state: MakeSummaryUiState.Ready, actions: MakeSummaryActions, onOriginalsInfo: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(
                label = stringResource(R.string.make_summary_review),
                supporting = stringResource(R.string.make_summary_review_detail),
                checked = state.review,
                onCheckedChange = actions.onReview,
                enabled = !state.working
            )
            SwitchRow(
                label = stringResource(R.string.make_summary_originals),
                supporting = stringResource(R.string.make_summary_originals_detail),
                checked = state.originalsOff,
                onCheckedChange = actions.onOriginalsOff,
                enabled = !state.working,
                info = { InfoIcon(label = stringResource(R.string.make_summary_originals_info), onClick = onOriginalsInfo) }
            )
        }
    }
}

@Preview(name = "Nothing to make it from · light", showBackground = true)
@Preview(name = "Nothing to make it from · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MakeSummaryFormPreview() {
    TravelingTavernTheme {
        Surface {
            MakeSummaryForm(
                state = MakeSummaryUiState.Ready(
                    bookName = "Harbor Story", manual = false, kinds = listOf(SummaryKind.Arc, SummaryKind.Chapter), selected = SummaryKind.Arc,
                    own = listOf(SummarySource(1, null, MemoryTitle("[001] - ", "Arrival in Harbor City", "", 1), 0, 40)),
                    others = emptyList(), ticked = setOf(1), mayBeOtherChats = false, minimum = 1, review = false, originalsOff = true, block = null
                ),
                actions = MakeSummaryActions(),
                onKindsInfo = {},
                onOriginalsInfo = {}
            )
        }
    }
}
