package com.tiffles.travelingtavern.ui.chat.visualnovel.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The smiley in Chat's top bar: visual novel mode's switch, on the accent container while it is on. */
@Composable
fun VisualNovelToggle(isOn: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    IconToggleButton(
        checked = isOn,
        onCheckedChange = { onToggle() },
        enabled = enabled,
        colors = IconButtonDefaults.iconToggleButtonColors(
            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        modifier = Modifier.semantics { role = Role.Switch }
    ) {
        Icon(painterResource(R.drawable.ic_mood), contentDescription = stringResource(R.string.visual_novel_title))
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VisualNovelTogglePreview() = TravelingTavernTheme {
    Surface {
        Row {
            VisualNovelToggle(isOn = false, enabled = true, onToggle = {})
            VisualNovelToggle(isOn = true, enabled = true, onToggle = {})
        }
    }
}
