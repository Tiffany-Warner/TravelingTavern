package com.tiffles.travelingtavern.ui.chat.scene.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.TILE_DISABLED_ALPHA
import com.tiffles.travelingtavern.ui.components.tileBackground
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** One thing the Scene sheet can ask for: an icon, [label] and a line about it. [end] goes across from the icon. */
@Composable
internal fun SceneTile(
    @DrawableRes iconRes: Int,
    label: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    end: @Composable () -> Unit = {}
) = TileContent(iconRes, label, detail, isOn = false, modifier.tileBackground().clickable(role = Role.Button, onClick = onClick), end = end)

/**
 * A tile that is a switch, on the accent container and with "On" while it [isOn]. [isKnown]: false looks as if it can't be
 * used; while it only waits (not [enabled]) its look stays.
 */
@Composable
internal fun SceneSwitchTile(
    @DrawableRes iconRes: Int,
    label: String,
    detail: String,
    isOn: Boolean,
    isKnown: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) = TileContent(
    iconRes, label, detail, isOn,
    modifier.tileBackground(isOn).toggleable(value = isOn, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    contentAlpha = if (isKnown) 1f else TILE_DISABLED_ALPHA
) {
    // TalkBack says "on" by itself.
    if (isOn) {
        Text(
            stringResource(R.string.scene_mind_read_on),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.clearAndSetSemantics {}
        )
    }
}

@Composable
private fun TileContent(
    @DrawableRes iconRes: Int,
    label: String,
    detail: String,
    isOn: Boolean,
    modifier: Modifier,
    contentAlpha: Float = 1f,
    end: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val color = if (isOn) colors.onPrimaryContainer else colors.onSurface
    Column(modifier = modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 16.dp).alpha(contentAlpha)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(iconRes), contentDescription = null, tint = color)
            end()
        }
        Text(label, style = MaterialTheme.typography.titleMedium, color = color)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = if (isOn) color else colors.onSurfaceVariant)
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SceneTilePreview() = TravelingTavernTheme {
    Surface {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SceneSwitchTile(R.drawable.ic_thought, "Mind read", "See Theo's secret thoughts", isOn = true, isKnown = true, enabled = true, {}, Modifier.fillMaxWidth())
            SceneTile(R.drawable.ic_bolt, "Stir things up", "Something unexpected happens", {}, Modifier.fillMaxWidth())
        }
    }
}
