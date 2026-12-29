package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Tiles next to each other, [columns] in a row, all of a row as tall as its tallest. With a large font there is one column
 * less, so that words still fit. Each tile puts the modifier it is given on itself.
 */
@Composable
fun TileGrid(columns: Int, tiles: List<@Composable (Modifier) -> Unit>, modifier: Modifier = Modifier) {
    val fitting = if (LocalDensity.current.fontScale > LARGE_FONT) columns - 1 else columns
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(fitting.coerceAtLeast(1)).forEach { row ->
            Row(modifier = Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile -> tile(Modifier.weight(1f).fillMaxHeight()) }
                repeat(fitting.coerceAtLeast(1) - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A tile's shape and color; the accent container while [isOn]. Goes before what makes the tile tappable. */
@Composable
fun Modifier.tileBackground(isOn: Boolean = false): Modifier = clip(MaterialTheme.shapes.large)
    .background(if (isOn) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)

/**
 * An icon over a label. [isSelected]: null for a button, else whether this one of several choices is picked. [isOn]: what a button
 * leads to is on, so it stands out like a picked one; [line] has to say so too. [line]: a few words
 * under the label; empty keeps the room for one, so that a tile without words lines up with one that has them.
 */
@Composable
fun IconTile(
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isSelected: Boolean? = null,
    isOn: Boolean = false,
    line: String? = null
) {
    val tap = if (isSelected == null) {
        Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    } else {
        Modifier.selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    }
    val isAccent = isOn || isSelected == true
    val color = if (isAccent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Column(
        modifier = modifier
            .tileBackground(isOn = isAccent)
            .then(tap)
            .heightIn(min = 96.dp)
            .padding(horizontal = 4.dp, vertical = 12.dp)
            .alpha(if (enabled) 1f else TILE_DISABLED_ALPHA),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(painterResource(iconRes), contentDescription = null, tint = color)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = color, textAlign = TextAlign.Center)
            line?.let { TileLine(it, isAccent) }
        }
    }
}

@Composable
private fun TileLine(text: String, isOnAccent: Boolean) = Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = if (isOnAccent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
    // Nothing to read for TalkBack when it only keeps the room.
    modifier = if (text.isEmpty()) Modifier.clearAndSetSemantics {} else Modifier
)

/** How much of a tile's content is left to see while it can't be tapped. */
const val TILE_DISABLED_ALPHA = 0.38f

private const val LARGE_FONT = 1.3f

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Large font", showBackground = true, fontScale = 2f)
@Composable
private fun TileGridPreview() = TravelingTavernTheme {
    Surface {
        TileGrid(
            columns = 3,
            tiles = listOf(
                { IconTile(R.drawable.ic_person_outline, "Selfie", {}, it, isSelected = true) },
                { IconTile(R.drawable.ic_movie, "The scene", {}, it, isSelected = false) },
                { IconTile(R.drawable.ic_edit, "Describe it", {}, it, enabled = false) }
            ),
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        )
    }
}
