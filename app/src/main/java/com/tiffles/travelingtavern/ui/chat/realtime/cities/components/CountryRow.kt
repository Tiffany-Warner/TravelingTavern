package com.tiffles.travelingtavern.ui.chat.realtime.cities.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Opens and closes a country's cities. [isHome]: the character lives in one of them, so it looks chosen, as a city does. */
@Composable
fun CountryRow(name: String, cityCount: Int, isOpen: Boolean, isHome: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    PlaceRow(
        name = name,
        detail = pluralStringResource(R.plurals.cities_count, cityCount, cityCount),
        selected = isHome,
        modifier = Modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onToggle)
            // TalkBack says "expanded" or "collapsed" by the one that is there.
            .semantics {
                if (isHome) selected = true
                if (enabled) {
                    if (isOpen) collapse { onToggle(); true } else expand { onToggle(); true }
                }
            }
    ) {
        Icon(if (isOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CountryRowPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                CountryRow("Australia", cityCount = 11, isOpen = false, isHome = false, enabled = true, onToggle = {})
                CountryRow("Japan", cityCount = 5, isOpen = true, isHome = true, enabled = true, onToggle = {})
            }
        }
    }
}
