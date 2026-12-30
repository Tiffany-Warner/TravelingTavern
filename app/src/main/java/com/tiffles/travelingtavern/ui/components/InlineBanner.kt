package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** How an [InlineBanner] looks: red for something to fix, neutral for a plain notice. */
enum class BannerTone { Error, Neutral }

/**
 * The inline banner at the top of a screen's content: [text] takes the room left of [actions]
 * (usually `TextButton`s, 8 dp apart), in the colors of [tone]. Only the look; each banner decides
 * its own text and buttons. [actionsBelow] puts the buttons under the text, for a longer text with two of them. Not announced by TalkBack unless [modifier] makes it a live region.
 */
@Composable
fun InlineBanner(
    modifier: Modifier = Modifier,
    tone: BannerTone = BannerTone.Error,
    actionsBelow: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
    text: @Composable () -> Unit
) {
    val (container, content) = tone.colors()
    Surface(
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth()
    ) {
        if (actionsBelow) TextOverActions(actions, text) else TextBesideActions(actions, text)
    }
}

@Composable
private fun TextBesideActions(actions: @Composable RowScope.() -> Unit, text: @Composable () -> Unit) {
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

/** The buttons wrap onto a second line when large text leaves no room for both. */
@Composable
private fun TextOverActions(actions: @Composable RowScope.() -> Unit, text: @Composable () -> Unit) {
    Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp)) {
        Box(modifier = Modifier.padding(end = 8.dp)) { text() }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
        ) { actions() }
    }
}

@Composable
private fun BannerTone.colors(): Pair<Color, Color> = when (this) {
    BannerTone.Error -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    BannerTone.Neutral -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurface
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun InlineBannerPreview() {
    TravelingTavernTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InlineBanner(actions = { TextButton(onClick = {}) { Text("Retry") } }) {
                Text("Can't reach your server.", style = MaterialTheme.typography.bodyMedium)
            }
            InlineBanner(tone = BannerTone.Neutral, actions = { TextButton(onClick = {}) { Text("Open") } }) {
                Text("A notice.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
