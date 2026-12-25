package com.tiffles.travelingtavern.ui.settings.presets.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** One preset: its mark (a spinner while SillyTavern [isSwitching] to it), its name and its ⋮. */
@Composable
fun PresetRow(
    name: String,
    selected: Boolean,
    isSwitching: Boolean,
    enabled: Boolean,
    onUse: () -> Unit,
    onRename: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .weight(1f)
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onUse)
                .heightIn(min = 56.dp)
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PresetMark(selected, isSwitching, enabled)
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).alpha(if (enabled || isSwitching) 1f else DISABLED_ALPHA)
            )
        }
        PresetMenu(name, enabled, onRename)
    }
}

@Composable
private fun PresetMark(selected: Boolean, isSwitching: Boolean, enabled: Boolean) {
    Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        if (isSwitching) {
            val switching = stringResource(R.string.presets_switching)
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp).semantics { contentDescription = switching })
        } else {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
        }
    }
}

@Composable
private fun PresetMenu(name: String, enabled: Boolean, onRename: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.presets_more_options, name))
        }
        DropdownMenu(expanded = open && enabled, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.presets_rename)) }, onClick = { open = false; onRename() })
        }
    }
}

private const val DISABLED_ALPHA = 0.38f

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PresetRowPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                PresetRow("Default", selected = true, isSwitching = false, enabled = true, onUse = {}, onRename = {})
                PresetRow("Evening Stories v3", selected = false, isSwitching = true, enabled = false, onUse = {}, onRename = {})
                PresetRow("Short and Snappy", selected = false, isSwitching = false, enabled = false, onUse = {}, onRename = {})
            }
        }
    }
}
