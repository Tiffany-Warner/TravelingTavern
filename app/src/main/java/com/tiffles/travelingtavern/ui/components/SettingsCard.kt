package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The title of a [SettingsCard], larger than the names of the rows in it. */
val settingsCardTitleStyle: TextStyle
    @Composable get() = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold)

/**
 * One section of a settings page on a card of its own, for a page with several. [title] is a heading for TalkBack; null when the first
 * row of [content] is the title. [supporting]: a line under the title. What is in the card has its own padding at the sides.
 */
@Composable
fun SettingsCard(title: String?, modifier: Modifier = Modifier, supporting: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(top = if (title == null) 4.dp else 12.dp, bottom = 8.dp)) {
            title?.let { Text(it, style = settingsCardTitleStyle, modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() }) }
            supporting?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            content()
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsCardPreview() = TravelingTavernTheme {
    Surface {
        SettingsCard("Memory Books", Modifier.padding(12.dp), supporting = "Also changes the chat on your desktop") {
            SwitchRow("Clip button", checked = true, onCheckedChange = {}, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}
