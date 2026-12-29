package com.tiffles.travelingtavern.ui.chat.continuechat.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.continuechat.ContinueChatActions
import com.tiffles.travelingtavern.ui.chat.continuechat.MemoryFirst
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.memorybooks.memories.MakeMemoryBlock
import com.tiffles.travelingtavern.ui.memorybooks.memories.reasonRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The Memories card's part about a memory of the [uncovered] messages, made before the new chat starts.
 * [isSmall]: they are so few that its button is a small one.
 */
@Composable
internal fun MemoryFirstPart(first: MemoryFirst, uncovered: Int, isSmall: Boolean, enabled: Boolean, actions: ContinueChatActions) {
    when (first) {
        is MemoryFirst.Offer -> {
            if (first.hasFailed) {
                val text = if (first.isChatLoading) R.string.continue_chat_make_loading else R.string.continue_chat_make_failed
                ErrorLine(stringResource(text), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            CardButton(
                stringResource(R.string.continue_chat_make_first),
                onClick = actions.onMakeMemory,
                enabled = enabled && first.block == null,
                isSmall = isSmall
            )
            QuietLine(
                first.block?.let { stringResource(it.reasonRes()) } ?: pluralStringResource(R.plurals.continue_chat_make_first_line, uncovered)
            )
            if (first.block == MakeMemoryBlock.PopupWaiting) AnswerButton(enabled, actions)
        }
        is MemoryFirst.Making -> {
            MakingRow(first)
            if (first.isAsking) AnswerButton(enabled, actions)
        }
        MemoryFirst.InReview -> {
            CardLine(stringResource(R.string.continue_chat_in_review))
            CardButton(stringResource(R.string.continue_chat_review), onClick = actions.onReview, enabled = enabled)
        }
    }
}

/** The way to the SillyTavern pop-up that waits for an answer. */
@Composable
private fun AnswerButton(enabled: Boolean, actions: ContinueChatActions) =
    CardButton(stringResource(R.string.memory_jobs_open_full), onClick = actions.onOpenFullSillyTavern, enabled = enabled)

@Composable
private fun MakingRow(making: MemoryFirst.Making) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ) {
        // The text beside it says what is running.
        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(2.dp).size(20.dp).clearAndSetSemantics {})
        Column {
            CardLine(making.title())
            QuietLine(
                stringResource(
                    when {
                        making.isAsking -> R.string.memories_make_popup_waiting
                        making.isReviewed -> R.string.continue_chat_making_line_review
                        else -> R.string.continue_chat_making_line
                    }
                )
            )
        }
    }
}

@Composable
private fun MemoryFirst.Making.title(): String = when {
    lastMessages != null -> pluralStringResource(R.plurals.continue_chat_making_last, lastMessages, lastMessages)
    messages != null -> stringResource(R.string.continue_chat_making_range, messages.first, messages.last)
    else -> stringResource(R.string.continue_chat_making)
}

@Composable
private fun QuietLine(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Preview(name = "Memory first · light", showBackground = true)
@Preview(name = "Memory first · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryFirstPartPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(
                    MemoryFirst.Offer(hasFailed = true),
                    MemoryFirst.Offer(MakeMemoryBlock.ReplyRunning),
                    MemoryFirst.Making(lastMessages = 14, messages = null, isReviewed = true),
                    MemoryFirst.Making(lastMessages = 14, messages = null, isReviewed = true, isAsking = true),
                    MemoryFirst.InReview
                ).forEach { MemoryFirstPart(it, uncovered = 14, isSmall = false, enabled = true, actions = ContinueChatActions()) }
            }
        }
    }
}
