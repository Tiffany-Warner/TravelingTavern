package com.tiffles.travelingtavern.ui.memorybooks.summaries.make.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySource
import com.tiffles.travelingtavern.ui.memorybooks.summaries.nameRes
import com.tiffles.travelingtavern.ui.memorybooks.summaries.noun
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * One entry to make a summary from: its checkbox, number and title, and its messages or what it was
 * made from. The rows of a list touch and share one card, rounded above the [first] and below the [last].
 */
@Composable
internal fun SourceRow(
    entry: SummarySource,
    ticked: Boolean,
    onTick: (Boolean) -> Unit,
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val card = MaterialTheme.shapes.large
    val none = CornerSize(0.dp)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = card.copy(
            topStart = if (first) card.topStart else none,
            topEnd = if (first) card.topEnd else none,
            bottomStart = if (last) card.bottomStart else none,
            bottomEnd = if (last) card.bottomEnd else none
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .toggleable(value = ticked, enabled = enabled, role = Role.Checkbox, onValueChange = onTick)
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The row handles the tap; the checkbox only shows the state.
            Checkbox(checked = ticked, onCheckedChange = null, enabled = enabled)
            Column(modifier = Modifier.weight(1f)) {
                SourceTitle(entry)
                sourceDetail(entry)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** "#4 The keeper's warning" for a memory, "Arc 1 Harbor City" for a summary. */
@Composable
private fun SourceTitle(entry: SummarySource) {
    val number = entry.title.number?.let { number ->
        entry.kind?.let { stringResource(R.string.make_summary_number, stringResource(it.nameRes()), number) } ?: stringResource(R.string.memories_number, number)
    }
    val title = entry.title.text.ifBlank { stringResource(R.string.lorebook_untitled_entry) }
    val accent = MaterialTheme.colorScheme.primary
    Text(
        text = buildAnnotatedString {
            number?.let {
                withStyle(SpanStyle(color = accent)) { append(it) }
                append(" ")
            }
            append(title)
        },
        style = MaterialTheme.typography.titleMedium
    )
}

/** "Messages 0–40" for a memory, "Made from 5 memories" for a summary, null when Memory Books doesn't say. */
@Composable
private fun sourceDetail(entry: SummarySource): String? {
    val first = entry.firstMessage
    val last = entry.lastMessage
    val madeFrom = entry.madeFrom
    return when {
        entry.kind != null -> madeFrom?.let { stringResource(R.string.make_summary_made_from, it, entry.kind.source.noun(it)) }
        first != null && last != null -> stringResource(R.string.memory_review_scene_range, first, last)
        else -> null
    }
}

@Preview(name = "Source rows · light", showBackground = true)
@Preview(name = "Source rows · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SourceRowPreview() {
    TravelingTavernTheme {
        Column(modifier = Modifier.padding(16.dp)) {
            SourceRow(SummarySource(1, null, MemoryTitle("[001] - ", "Arrival in Harbor City", "", 1), 0, 40), ticked = true, onTick = {}, first = true, last = false)
            SourceRow(
                SummarySource(8, SummaryKind.Arc, MemoryTitle("[ARC 001] - ", "Harbor City", "", 1), madeFrom = 5),
                ticked = false, onTick = {}, first = false, last = true
            )
        }
    }
}
