package com.tiffles.travelingtavern.ui.chat.continuechat.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.continuechat.ContinueChatActions
import com.tiffles.travelingtavern.ui.chat.continuechat.MemoriesCard
import com.tiffles.travelingtavern.ui.chat.continuechat.MemoryFirst
import com.tiffles.travelingtavern.ui.components.outlinedButtonColors
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import com.tiffles.travelingtavern.ui.theme.extendedColors

/** Which of the chat's memories the new chat gets, and what character [name] won't remember. [enabled]: its buttons work. */
@Composable
internal fun MemoriesToBringCard(card: MemoriesCard, name: String, enabled: Boolean, actions: ContinueChatActions) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (card) {
                MemoriesCard.Loading, MemoriesCard.Rereading -> LoadingSpinner()
                MemoriesCard.Failed -> {
                    CardTitle(stringResource(R.string.memories_load_failed))
                    CardButton(stringResource(R.string.lorebook_retry), onClick = actions.onRetry, enabled = enabled)
                }
                is MemoriesCard.Off -> {
                    CardTitle(stringResource(R.string.continue_chat_none))
                    CardLine(stringResource(R.string.continue_chat_memory_books_off, name))
                    card.lorebook?.let { CardLine(stringResource(R.string.continue_chat_lorebook_along, it)) }
                }
                is MemoriesCard.NoBook -> {
                    CardTitle(stringResource(R.string.continue_chat_none))
                    CardLine(stringResource(R.string.continue_chat_no_book, name))
                    if (card.manual) CardLine(stringResource(R.string.continue_chat_no_book_manual))
                    else CardButton(stringResource(R.string.memories_choose_lorebook), onClick = actions.onChooseLorebook, enabled = enabled)
                }
                is MemoriesCard.Book -> {
                    BookLines(card, name)
                    card.first?.let { MemoryFirstPart(it, card.uncovered, isSmall = card.isFewUncovered, enabled = enabled, actions = actions) }
                }
            }
        }
    }
}

@Composable
private fun BookLines(book: MemoriesCard.Book, name: String) {
    val others = otherKinds(book)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CardTitle(
            when {
                book.isEmpty -> stringResource(R.string.continue_chat_none_yet)
                book.memories > 0 -> pluralStringResource(R.plurals.continue_chat_memories_along, book.memories, book.memories)
                else -> pluralStringResource(R.plurals.continue_chat_others_along, book.summaries + book.trackers + book.clips, others)
            }
        )
        if (book.memories > 0 && others.isNotEmpty()) {
            Text(
                stringResource(R.string.continue_chat_with_others, others),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    when {
        // The part below tells what happens to those messages.
        book.first is MemoryFirst.Making || book.first == MemoryFirst.InReview -> Unit
        book.uncovered > 0 -> {
            val line = when {
                book.isFewUncovered -> if (book.noneCovered) R.plurals.continue_chat_uncovered_all_few else R.plurals.continue_chat_uncovered_few
                book.isEmpty && book.noneCovered -> R.plurals.continue_chat_uncovered_all
                else -> R.plurals.continue_chat_uncovered
            }
            CardLine(pluralStringResource(line, book.uncovered, book.uncovered, name))
        }
        !book.isEmpty && !book.noneCovered -> CoveredLine()
    }
}

/** "2 summaries, 1 tracker and 3 clips", without the kinds that have none. */
@Composable
private fun otherKinds(book: MemoriesCard.Book): String {
    val kinds = listOf(
        R.plurals.continue_chat_summaries to book.summaries,
        R.plurals.continue_chat_trackers to book.trackers,
        R.plurals.continue_chat_clips to book.clips
    ).filter { (_, count) -> count > 0 }.map { (noun, count) -> pluralStringResource(noun, count, count) }
    return when (kinds.size) {
        0 -> ""
        1 -> kinds[0]
        2 -> stringResource(R.string.continue_chat_two, kinds[0], kinds[1])
        else -> stringResource(R.string.continue_chat_three, kinds[0], kinds[1], kinds[2])
    }
}

@Composable
private fun CoveredLine() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.extendedColors.statusOk, modifier = Modifier.size(20.dp))
        CardLine(stringResource(R.string.continue_chat_covered))
    }
}

@Composable
private fun CardTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
internal fun CardLine(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge)

/** [isSmall]: only as wide as its text, for something the card doesn't push for. */
@Composable
internal fun CardButton(text: String, onClick: () -> Unit, enabled: Boolean, isSmall: Boolean = false) {
    OutlinedButton(
        colors = outlinedButtonColors(),
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        modifier = if (isSmall) Modifier else Modifier.fillMaxWidth()
    ) { Text(text) }
}

@Composable
private fun LoadingSpinner() {
    val loading = stringResource(R.string.continue_chat_memories_loading)
    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp).semantics { contentDescription = loading })
}

@Preview(name = "Memories to bring · light", showBackground = true)
@Preview(name = "Memories to bring · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoriesToBringCardPreview() {
    TravelingTavernTheme {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                MemoriesCard.Loading,
                MemoriesCard.Book(memories = 25, summaries = 2, trackers = 1, clips = 0, uncovered = 0, noneCovered = false),
                MemoriesCard.Book(memories = 25, summaries = 2, trackers = 1, clips = 0, uncovered = 1, noneCovered = false, first = MemoryFirst.Offer()),
                MemoriesCard.Book(memories = 0, summaries = 0, trackers = 0, clips = 0, uncovered = 14, noneCovered = true, first = MemoryFirst.Offer()),
                MemoriesCard.NoBook(manual = false),
                MemoriesCard.Off(lorebook = "Harbor Story"),
                MemoriesCard.Failed
            ).forEach { MemoriesToBringCard(it, name = "Mara", enabled = true, actions = ContinueChatActions()) }
        }
    }
}
