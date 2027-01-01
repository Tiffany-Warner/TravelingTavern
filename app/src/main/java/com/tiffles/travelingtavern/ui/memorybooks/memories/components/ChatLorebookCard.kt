package com.tiffles.travelingtavern.ui.memorybooks.memories.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.ui.components.LorebookRow
import com.tiffles.travelingtavern.ui.components.entryCountLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The chat's [lorebook] with Change, or one line with Choose when it has none (null). */
@Composable
fun ChatLorebookCard(lorebook: LorebookCard?, onChoose: () -> Unit, modifier: Modifier = Modifier) = BookSurface(modifier) {
    if (lorebook == null) {
        Row(
            modifier = Modifier.heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.chat_lorebook_none), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            CardButton(stringResource(R.string.memories_lorebook_choose), stringResource(R.string.memories_lorebook_choose_description), onChoose)
        }
    } else {
        LorebookRow(
            card = lorebook,
            supportingText = entryCountLabel(lorebook.lorebook.entryCount),
            overline = stringResource(R.string.chat_lorebook_title),
            coverWidth = 48.dp
        ) {
            CardButton(stringResource(R.string.memories_lorebook_change), stringResource(R.string.memories_lorebook_change_description), onChoose)
        }
    }
}

/** The lorebook memories are saved in when it isn't the chat's: Memory Books picks it, so there is nothing to change here. */
@Composable
fun SeparateBookCard(book: LorebookCard, modifier: Modifier = Modifier) = BookSurface(modifier) {
    LorebookRow(
        card = book,
        supportingText = stringResource(R.string.memories_picked_in_memory_books),
        overline = stringResource(R.string.memories_saved_in),
        coverWidth = 48.dp
    )
}

@Composable
private fun BookSurface(modifier: Modifier, content: @Composable () -> Unit) = Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor = MaterialTheme.colorScheme.onSurface,
    shape = MaterialTheme.shapes.large,
    modifier = modifier.fillMaxWidth(),
    content = content
)

/** [description]: what TalkBack reads, as [label] alone doesn't say what it changes. */
@Composable
private fun CardButton(label: String, description: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = description }) { Text(label) }
}

@Preview(name = "Chat lorebook card · light", showBackground = true)
@Preview(name = "Chat lorebook card · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatLorebookCardPreview() {
    TravelingTavernTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
            SeparateBookCard(LorebookCard(Lorebook("Mara's Memories", 9, false, emptyList(), emptyList()), emptyList()))
            ChatLorebookCard(LorebookCard(Lorebook("Harbor City", 24, false, emptyList(), emptyList()), emptyList()), onChoose = {})
            ChatLorebookCard(lorebook = null, onChoose = {})
        }
    }
}
