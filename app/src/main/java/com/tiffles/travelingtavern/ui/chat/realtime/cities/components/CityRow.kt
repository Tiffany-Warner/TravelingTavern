package com.tiffles.travelingtavern.ui.chat.realtime.cities.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * One choice: its [name] over a quiet [detail], and the [time] there. The current one is on the accent container
 * with a check. [isInCountry]: moved in, below its country's row.
 */
@Composable
fun CityRow(
    name: String,
    detail: String,
    time: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    isInCountry: Boolean = false
) {
    PlaceRow(
        name = name,
        detail = detail,
        selected = selected,
        modifier = Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        startPadding = if (isInCountry) 32.dp else 16.dp
    ) {
        Text(time, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The look a city and a country share: [name] over [detail], then [trailing] and, when [selected], a check. */
@Composable
internal fun PlaceRow(
    name: String,
    detail: String,
    selected: Boolean,
    modifier: Modifier,
    startPadding: Dp = 16.dp,
    trailing: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val quiet = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .then(modifier)
            .heightIn(min = 60.dp)
            .padding(start = startPadding, top = 8.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = if (selected) colors.onPrimaryContainer else colors.onSurface)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = quiet)
        }
        CompositionLocalProvider(LocalContentColor provides quiet) {
            trailing()
            if (selected) Icon(Icons.Filled.Check, contentDescription = null)
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CityRowPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                CityRow("Tokyo", "Japan", "Fri 1:12 AM", selected = true, enabled = true, onClick = {})
                CityRow("Accra", "Ghana", "4:12 PM", selected = false, enabled = true, onClick = {})
                CityRow("Perth", "", "Fri 12:12 AM", selected = false, enabled = true, onClick = {}, isInCountry = true)
            }
        }
    }
}
