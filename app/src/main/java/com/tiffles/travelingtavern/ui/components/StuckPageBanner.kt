package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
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
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * SillyTavern is stuck at [stuck]: Refresh reloads the page, the only way out. Shown in Chat and full SillyTavern; nothing
 * reloads unless the user taps it.
 */
@Composable
fun StuckPageBanner(stuck: StuckPage, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    // A live region, so TalkBack reads it when it appears.
    InlineBanner(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        actions = { TextButton(onClick = onRefresh) { Text(stringResource(R.string.lease_refresh)) } }
    ) {
        val isChat = stuck == StuckPage.ChatNotLoaded
        Column {
            Text(
                text = stringResource(if (isChat) R.string.banner_chat_not_loaded else R.string.banner_reply_save_stuck),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(if (isChat) R.string.banner_chat_not_loaded_detail else R.string.banner_reply_save_stuck_detail),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Preview(name = "Stuck · light", showBackground = true)
@Preview(name = "Stuck · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StuckPageBannerPreview() {
    TravelingTavernTheme {
        Column {
            StuckPage.entries.forEach { StuckPageBanner(it, onRefresh = {}) }
        }
    }
}
