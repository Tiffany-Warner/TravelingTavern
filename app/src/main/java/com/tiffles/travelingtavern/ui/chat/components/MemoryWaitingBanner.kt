package com.tiffles.travelingtavern.ui.chat.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.ui.chat.WaitingReview
import com.tiffles.travelingtavern.ui.components.BannerTone
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * "A memory for *name* is waiting" (or "Summaries for …") with Open that chat: Memory Books' preview is
 * for another chat, and is reviewed only there. Neutral, not red: nothing is wrong. Without a
 * character name: "another chat".
 */
@Composable
fun MemoryWaitingBanner(waiting: WaitingReview, onOpenChat: () -> Unit, modifier: Modifier = Modifier) {
    val name = waiting.chat.characterName
    // A live region, so TalkBack reads it when it appears.
    InlineBanner(
        tone = BannerTone.Neutral,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        actions = { TextButton(onClick = onOpenChat) { Text(stringResource(R.string.memory_waiting_open_chat)) } }
    ) {
        Text(
            text = when {
                waiting.summaries && name.isBlank() -> stringResource(R.string.summaries_waiting_unnamed)
                waiting.summaries -> stringResource(R.string.summaries_waiting, name)
                name.isBlank() -> stringResource(R.string.memory_waiting_unnamed)
                else -> stringResource(R.string.memory_waiting, name)
            },
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Preview(name = "Waiting · light", showBackground = true)
@Preview(name = "Waiting · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryWaitingBannerPreview() {
    TravelingTavernTheme {
        val chat = MemoryChat(characterId = "Seraphina.png", chatFile = "Seraphina - 1", characterName = "Seraphina")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MemoryWaitingBanner(waiting = WaitingReview(chat, summaries = false), onOpenChat = {})
            MemoryWaitingBanner(waiting = WaitingReview(chat, summaries = true), onOpenChat = {})
        }
    }
}
