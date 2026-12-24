package com.tiffles.travelingtavern.ui.memorybooks.review.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryScene
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Back, the heading ("Review memory", or "Tracker: *Name*" for a tracker), the scene line and ⋮. */
@Composable
fun ReviewMemoryTopBar(
    heading: String,
    scene: MemoryScene?,
    onBack: () -> Unit,
    onOpenFullSillyTavern: () -> Unit
) = ReviewTopBar(
    heading = heading,
    detail = scene?.let { sceneLine(it) },
    onBack = onBack,
    onOpenFullSillyTavern = onOpenFullSillyTavern
)

/** A review screen's top bar: Back, [heading], one line of [detail] under it when there is one, and ⋮. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewTopBar(
    heading: String,
    detail: String?,
    onBack: () -> Unit,
    onOpenFullSillyTavern: () -> Unit
) {
    TopAppBar(
        title = {
            Column {
                Text(heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                detail?.let { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
            }
        },
        actions = { ReviewMemoryMenu(onOpenFullSillyTavern) }
    )
}

/** "Messages 120–160 · 41 messages · Profile Main", leaving out what the page couldn't read; null when nothing is left. */
@Composable
private fun sceneLine(scene: MemoryScene): String? {
    val first = scene.firstMessage
    val last = scene.lastMessage
    val parts = listOfNotNull(
        if (first != null && last != null) stringResource(R.string.memory_review_scene_range, first, last) else null,
        scene.messageCount?.let { pluralStringResource(R.plurals.memory_review_scene_count, it, it) },
        scene.profile?.let { stringResource(R.string.memory_review_scene_profile, it) }
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(stringResource(R.string.memory_review_scene_separator))
}

@Composable
private fun ReviewMemoryMenu(onOpenFullSillyTavern: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.lorebook_more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.memory_review_open_full)) },
                onClick = {
                    open = false
                    onOpenFullSillyTavern()
                }
            )
        }
    }
}

/** Discard (text) and Save (filled), at the bottom above the keyboard. */
@Composable
fun ReviewMemoryButtons(
    canSave: Boolean,
    enabled: Boolean,
    onDiscard: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().imePadding().padding(16.dp)
    ) {
        TextButton(onClick = onDiscard, enabled = enabled) { Text(stringResource(R.string.memory_review_discard)) }
        Button(onClick = onSave, enabled = canSave, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.memory_review_save)) }
    }
}

@Preview(name = "Top bar · light", showBackground = true, widthDp = 390)
@Preview(name = "Top bar · dark", showBackground = true, widthDp = 390, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReviewMemoryTopBarPreview() {
    TravelingTavernTheme {
        ReviewMemoryTopBar(
            heading = "Review memory",
            scene = MemoryScene(firstMessage = 120, lastMessage = 160, messageCount = 41, profile = "Main"),
            onBack = {},
            onOpenFullSillyTavern = {}
        )
    }
}

@Preview(name = "Buttons · light", showBackground = true, widthDp = 390)
@Preview(name = "Buttons · dark", showBackground = true, widthDp = 390, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReviewMemoryButtonsPreview() {
    TravelingTavernTheme {
        ReviewMemoryButtons(canSave = true, enabled = true, onDiscard = {}, onSave = {})
    }
}
