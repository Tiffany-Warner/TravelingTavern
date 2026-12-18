package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The red inline banner: [text] takes the room left of [actions] (usually `TextButton`s, 8 dp
 * apart). Only the look; each banner decides its own text and buttons. Not announced by TalkBack
 * unless [modifier] makes it a live region.
 */
@Composable
fun ErrorBanner(
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit,
    text: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The text fills the room left of the buttons, as its own weight(1f) would.
            Box(modifier = Modifier.weight(1f).padding(vertical = 12.dp), propagateMinConstraints = true) { text() }
            actions()
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ErrorBannerPreview() {
    TravelingTavernTheme {
        ErrorBanner(actions = { TextButton(onClick = {}) { Text("Retry") } }) {
            Text("Can't reach your server.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
