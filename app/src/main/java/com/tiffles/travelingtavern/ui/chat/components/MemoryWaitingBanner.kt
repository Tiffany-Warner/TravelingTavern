package com.tiffles.travelingtavern.ui.chat.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * "A memory for *name* is waiting" with Open that chat: Memory Books' preview is for another chat,
 * and is reviewed only there. Neutral, not red: nothing is wrong. [characterName] "": "another chat".
 */
@Composable
fun MemoryWaitingBanner(characterName: String, onOpenChat: () -> Unit, modifier: Modifier = Modifier) {
    // A live region, so TalkBack reads it when it appears.
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f).padding(vertical = 12.dp)) {
                Text(
                    text = if (characterName.isBlank()) stringResource(R.string.memory_waiting_unnamed)
                    else stringResource(R.string.memory_waiting, characterName),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            TextButton(onClick = onOpenChat) { Text(stringResource(R.string.memory_waiting_open_chat)) }
        }
    }
}

@Preview(name = "Waiting · light", showBackground = true)
@Preview(name = "Waiting · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryWaitingBannerPreview() {
    TravelingTavernTheme {
        MemoryWaitingBanner(characterName = "Seraphina", onOpenChat = {})
    }
}
