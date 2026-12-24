package com.tiffles.travelingtavern.ui.memorybooks.memories.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * One Memory Books entry: its number, the title without it, its messages (or a summary's tier),
 * three lines of content and the keywords. An entry that is off is dimmed and says so.
 */
@Composable
fun MemoryCard(entry: MemoryEntry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).alpha(if (entry.enabled) 1f else OFF_ALPHA),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                entry.title.number?.let {
                    Text(stringResource(R.string.memories_number, it), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    text = entry.title.text.ifBlank { stringResource(R.string.lorebook_untitled_entry) },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                memoryMeta(entry)?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (entry.content.isNotBlank()) {
                Text(entry.content, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            val footer = listOfNotNull(
                entry.keywords.takeIf { it.isNotEmpty() }?.joinToString(" · "),
                if (entry.enabled) null else stringResource(R.string.memories_off)
            ).joinToString(" · ")
            if (footer.isNotEmpty()) {
                Text(footer, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** "Messages 120–160" for a memory, the tier for a summary ("Arc"), nothing for trackers and clips. */
@Composable
internal fun memoryMeta(entry: MemoryEntry): String? {
    val first = entry.firstMessage
    val last = entry.lastMessage
    return when {
        first != null && last != null -> stringResource(R.string.memory_review_scene_range, first, last)
        entry.kind == MemoryKind.Summary -> summaryTier(entry.tier)
        else -> null
    }
}

@Composable
private fun summaryTier(tier: Int?): String = stringResource(
    when (tier) {
        2 -> R.string.memories_tier_chapter
        3 -> R.string.memories_tier_book
        4 -> R.string.memories_tier_legend
        5 -> R.string.memories_tier_series
        6 -> R.string.memories_tier_epic
        else -> R.string.memories_tier_arc
    }
)

private const val OFF_ALPHA = 0.6f

@Preview(name = "Memory card · light", showBackground = true)
@Preview(name = "Memory card · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryCardPreview() {
    TravelingTavernTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
            MemoryCard(
                entry = MemoryEntry(
                    uid = 4, kind = MemoryKind.Memory, title = MemoryTitle("[004] - ", "The lighthouse keeper's warning", "", 4),
                    content = "Mara reached the lighthouse at dusk and found Old Tomas waiting with the lamp unlit.",
                    keywords = listOf("lighthouse", "Tomas"), enabled = true, firstMessage = 120, lastMessage = 160
                ),
                onClick = {}
            )
            MemoryCard(
                entry = MemoryEntry(
                    uid = 2, kind = MemoryKind.Memory, title = MemoryTitle("[002] - ", "A ship with no crew", "", 2),
                    content = "The Gull drifted into the harbour at dawn.", keywords = listOf("the Gull"), enabled = false,
                    firstMessage = 41, lastMessage = 81
                ),
                onClick = {}
            )
        }
    }
}
