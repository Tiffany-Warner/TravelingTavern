package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

private val IconSize = 20.dp
private val TouchSize = 48.dp

/**
 * [text] with a circled i right after it, centered on the text; a tap on the i calls [onInfo]
 * (usually an [InfoSheet]). [infoLabel] is what TalkBack reads for it.
 */
@Composable
fun TextWithInfo(
    text: String,
    infoLabel: String,
    onInfo: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = Color.Unspecified
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = style, color = color, modifier = Modifier.weight(1f, fill = false))
        InfoIcon(label = infoLabel, onClick = onInfo)
    }
}

/**
 * The circled i. It takes only its own 20 dp in the layout, so it never pushes its line of text or
 * the line below apart; its 48 dp touch area reaches past that on every side.
 */
@Composable
fun InfoIcon(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier.layout { measurable, _ ->
            val touch = TouchSize.roundToPx()
            val icon = IconSize.roundToPx()
            val placeable = measurable.measure(Constraints.fixed(touch, touch))
            layout(icon, icon) { placeable.place((icon - touch) / 2, (icon - touch) / 2) }
        }
    ) {
        Icon(
            painterResource(R.drawable.ic_info),
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(IconSize)
        )
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TextWithInfoPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                TextWithInfo("An Arc sums up several memories.", infoLabel = "What are Arcs?", onInfo = {})
                SwitchRow(
                    label = "Turn off the originals",
                    checked = true,
                    onCheckedChange = {},
                    supporting = "They stay in the lorebook.",
                    info = { InfoIcon(label = "What does it do?", onClick = {}) }
                )
            }
        }
    }
}
