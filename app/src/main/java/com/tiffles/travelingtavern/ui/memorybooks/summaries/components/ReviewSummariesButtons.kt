package com.tiffles.travelingtavern.ui.memorybooks.summaries.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.components.KeywordDraft
import com.tiffles.travelingtavern.ui.components.outlinedButtonColors
import com.tiffles.travelingtavern.ui.memorybooks.summaries.ReviewSummariesUiState
import com.tiffles.travelingtavern.ui.memorybooks.summaries.SummaryDraft
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Try again with what it does, then Discard and Save (Save all when only the whole round can be
 * saved). Every tap that makes Memory Books ask the model says so before it.
 */
@Composable
fun ReviewSummariesButtons(
    state: ReviewSummariesUiState.Reviewing,
    onDiscard: () -> Unit,
    onTryAgain: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().imePadding().padding(16.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ModelLine(pluralStringResource(R.plurals.summary_review_try_again_note, state.cards.size), Modifier.weight(1f))
            OutlinedButton(onClick = onTryAgain, enabled = !state.busy, colors = outlinedButtonColors()) { Text(stringResource(R.string.summary_review_try_again)) }
        }
        if (state.saveWritesAgain) ModelLine(stringResource(R.string.summary_review_save_again_note))
        if (state.saveAsksForKeywords) ModelLine(stringResource(R.string.summary_review_save_keywords_note))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onDiscard, enabled = !state.busy) { Text(stringResource(R.string.memory_review_discard)) }
            Button(onClick = onSave, enabled = state.canSave, modifier = Modifier.weight(1f)) {
                Text(stringResource(if (state.choices) R.string.memory_review_save else R.string.summary_review_save_all))
            }
        }
    }
}

@Composable
private fun ModelLine(text: String, modifier: Modifier = Modifier) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Preview(name = "Summary buttons · light", showBackground = true, widthDp = 390)
@Preview(name = "Summary buttons · dark", showBackground = true, widthDp = 390, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReviewSummariesButtonsPreview() {
    TravelingTavernTheme {
        ReviewSummariesButtons(
            state = ReviewSummariesUiState.Reviewing(
                previewId = 1,
                tier = "Arc",
                kind = SummaryKind.Arc,
                choices = true,
                saved = 0,
                leftOver = 1,
                cards = listOf(
                    SummaryDraft(0, "One", "Text", KeywordDraft(), keep = true, sources = emptyList()),
                    SummaryDraft(1, "Two", "Text", KeywordDraft(keywords = listOf("harbour")), keep = true, sources = emptyList())
                )
            ),
            onDiscard = {},
            onTryAgain = {},
            onSave = {}
        )
    }
}
