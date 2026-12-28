package com.tiffles.travelingtavern.ui.chat.pictures.large

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Hide from AI, or Show to AI while the picture [isHidden]; the same icons as in a message's actions. */
@Composable
internal fun HideFromAiButton(isHidden: Boolean, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            painterResource(if (isHidden) R.drawable.ic_visibility else R.drawable.ic_visibility_off),
            contentDescription = stringResource(if (isHidden) R.string.chat_action_show else R.string.chat_action_hide)
        )
    }
}

/** Under what a picture shows: whether the chat's AI reads that. */
@Composable
internal fun WhoReadsIt(isHidden: Boolean) {
    Text(
        stringResource(if (isHidden) R.string.large_picture_hidden else R.string.large_picture_read),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HideFromAiPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                listOf(false, true).forEach { isHidden ->
                    HideFromAiButton(isHidden, enabled = true, onClick = {})
                    WhoReadsIt(isHidden)
                }
            }
        }
    }
}
