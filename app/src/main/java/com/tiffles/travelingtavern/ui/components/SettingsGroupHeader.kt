package com.tiffles.travelingtavern.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * A group's header above its rows: `labelLarge` in the secondary color, marked as a
 * heading so TalkBack can jump between groups. [first] leaves out the space above.
 */
@Composable
fun SettingsGroupHeader(text: String, modifier: Modifier = Modifier, first: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = if (first) 0.dp else 16.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}
