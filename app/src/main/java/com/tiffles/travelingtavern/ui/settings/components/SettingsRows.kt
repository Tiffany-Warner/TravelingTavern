package com.tiffles.travelingtavern.ui.settings.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** A section title on the Settings tab, in the secondary color (no accent: it isn't an action). */
@Composable
fun SettingsSectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .padding(top = 24.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}

/**
 * One row: a title and an optional secondary line. With [onClick] the whole row is the tap
 * target (at least 48dp tall); without it, the row only shows information.
 */
@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    onClick: (() -> Unit)? = null
) {
    val tappable = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(tappable)
            .padding(vertical = 8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        supporting?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsRowsPreview() {
    TravelingTavernTheme {
        Column {
            SettingsSectionHeader("Server")
            SettingsRow(title = "http://192.0.2.1:8000", supporting = "Login saved")
            SettingsRow(title = "Change server", onClick = {})
        }
    }
}
