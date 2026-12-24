package com.tiffles.travelingtavern.ui.memorybooks.summaries.make.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.memorybooks.summaries.make.MakeSummaryBlock
import com.tiffles.travelingtavern.ui.memorybooks.summaries.make.MakeSummaryUiState
import com.tiffles.travelingtavern.ui.memorybooks.summaries.makeRes
import com.tiffles.travelingtavern.ui.memorybooks.summaries.manyNoun
import com.tiffles.travelingtavern.ui.memorybooks.summaries.noun
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The one filled button, and the line under it: what the tap sends, or why the button is off. */
@Composable
internal fun MakeSummaryBar(state: MakeSummaryUiState.Ready, onMake: () -> Unit, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(onClick = onMake, enabled = state.canMake, modifier = Modifier.fillMaxWidth()) {
                if (state.working) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(stringResource(state.selected.makeRes()))
            }
            makeLine(state)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Null when the book has nothing to make it from: the card above says so. */
@Composable
private fun makeLine(state: MakeSummaryUiState.Ready): String? {
    val source = state.selected.source
    return when (val block = state.block) {
        MakeSummaryBlock.PopupWaiting -> stringResource(R.string.memories_make_popup_waiting)
        MakeSummaryBlock.ReplyRunning -> stringResource(R.string.memories_make_reply_running)
        MakeSummaryBlock.Working -> stringResource(R.string.memories_make_working)
        MakeSummaryBlock.NoSources -> null
        is MakeSummaryBlock.BelowMinimum -> stringResource(R.string.make_summary_needs, block.missing, source.noun(block.missing))
        MakeSummaryBlock.NothingTicked -> stringResource(R.string.make_summary_nothing_ticked, source.manyNoun())
        null -> stringResource(R.string.make_summary_sends, state.ticked.size, source.noun(state.ticked.size))
    }
}

@Preview(name = "Make bar · light", showBackground = true)
@Preview(name = "Make bar · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MakeSummaryBarPreview() {
    TravelingTavernTheme {
        MakeSummaryBar(
            state = MakeSummaryUiState.Ready(
                bookName = "Harbor Story", manual = false, kinds = SummaryKind.entries, selected = SummaryKind.Chapter, own = emptyList(),
                others = emptyList(), ticked = emptySet(), mayBeOtherChats = false, minimum = 5, review = true, originalsOff = true,
                block = MakeSummaryBlock.BelowMinimum(missing = 3)
            ),
            onMake = {}
        )
    }
}
