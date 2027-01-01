package com.tiffles.travelingtavern.ui.chat.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.ChatPickUiState
import com.tiffles.travelingtavern.ui.chat.PickOverlap
import com.tiffles.travelingtavern.ui.components.BannerTone
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.components.outlinedButtonColors
import com.tiffles.travelingtavern.ui.memorybooks.memories.MakeMemoryBlock
import com.tiffles.travelingtavern.ui.navigation.ChatChromeHeight
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Chat's top bar while choosing messages: ✕ and "Choose messages", nothing else. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChooseMessagesTopBar(onClose: () -> Unit) {
    TopAppBar(
        expandedHeight = ChatChromeHeight,
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.choose_messages_close))
            }
        },
        title = { Text(stringResource(R.string.choose_messages_title)) }
    )
}

/** The neutral hint over the chat: what to tap next. A live region, so TalkBack reads each change. */
@Composable
fun ChooseMessagesHint(state: ChatPickUiState, modifier: Modifier = Modifier) {
    val first = state.first
    val last = state.last
    val (title, body) = if (first != null && last != null) {
        rangeText(first, last) to stringResource(R.string.choose_messages_hint_move)
    } else {
        stringResource(R.string.choose_messages_hint_first) to stringResource(R.string.choose_messages_hint_faded)
    }
    InlineBanner(
        tone = BannerTone.Neutral,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        actions = {}
    ) {
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * The bottom bar while choosing: what is chosen, a line on why Make memory is off (or the profile),
 * Clear and Make memory. [modifier] carries the height reporting the shell needs.
 */
@Composable
fun ChooseMessagesBar(state: ChatPickUiState, onClear: () -> Unit, onMakeMemory: () -> Unit, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(barTitle(state), style = MaterialTheme.typography.titleMedium)
            val (line, color) = barLine(state)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = color)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onClear, enabled = state.first != null && !state.working, modifier = Modifier.weight(1f), colors = outlinedButtonColors()) {
                    Text(stringResource(R.string.choose_messages_clear))
                }
                Button(onClick = onMakeMemory, enabled = state.canMake, modifier = Modifier.weight(2f)) {
                    Text(stringResource(R.string.choose_messages_make))
                }
            }
        }
    }
}

@Composable
private fun barTitle(state: ChatPickUiState): String {
    val first = state.first
    val last = state.last
    val count = state.count
    return when {
        first == null -> stringResource(R.string.choose_messages_none)
        last == null || count == null -> stringResource(R.string.choose_messages_one_picked, first)
        else -> rangeText(first, last) + stringResource(R.string.memory_review_scene_separator) +
            pluralStringResource(R.plurals.memory_review_scene_count, count, count)
    }
}

/** The line under the title, in the error color when Memory Books would refuse the range. */
@Composable
private fun barLine(state: ChatPickUiState): Pair<String, Color> {
    val overlap = state.overlap
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    return when {
        state.block == MakeMemoryBlock.ReplyRunning -> stringResource(R.string.memories_make_reply_running) to quiet
        state.block == MakeMemoryBlock.MemoryRunning -> stringResource(R.string.memories_make_memory_running) to quiet
        overlap != null && !state.overlapAllowed -> overlapText(overlap, R.string.choose_messages_overlap, R.string.choose_messages_overlap_unnumbered) to MaterialTheme.colorScheme.error
        overlap != null -> overlapText(overlap, R.string.choose_messages_overlap_allowed, R.string.choose_messages_overlap_allowed_unnumbered) to quiet
        state.first != null && state.last == null -> stringResource(R.string.choose_messages_now_last) to quiet
        state.profile != null -> stringResource(R.string.choose_messages_profile, state.profile) to quiet
        else -> stringResource(R.string.choose_messages_hint_first) to quiet
    }
}

@Composable
private fun overlapText(overlap: PickOverlap, numbered: Int, unnumbered: Int): String =
    overlap.number?.let { stringResource(numbered, it) } ?: stringResource(unnumbered)

@Composable
private fun rangeText(first: Int, last: Int): String =
    if (first == last) stringResource(R.string.choose_messages_single, first) else stringResource(R.string.memory_review_scene_range, first, last)

@Preview(name = "Choose messages · light", showBackground = true)
@Preview(name = "Choose messages · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChooseMessagesPreview() {
    val state = ChatPickUiState(first = 11, last = 14, profile = "Main")
    TravelingTavernTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChooseMessagesTopBar(onClose = {})
            ChooseMessagesHint(state)
            ChooseMessagesBar(state, onClear = {}, onMakeMemory = {})
            ChooseMessagesBar(state.copy(overlap = PickOverlap(3)), onClear = {}, onMakeMemory = {})
        }
    }
}
