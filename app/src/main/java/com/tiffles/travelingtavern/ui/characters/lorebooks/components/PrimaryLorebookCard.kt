package com.tiffles.travelingtavern.ui.characters.lorebooks.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.ui.components.LorebookRow
import com.tiffles.travelingtavern.ui.components.entryCountLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The character's Primary Lorebook as one large card: cover, name, entry count and that it's saved
 * in the card. Tapping it opens the lorebook; its ⋮ offers Untie. [enabled] false while it saves.
 */
@Composable
fun PrimaryLorebookCard(
    card: LorebookCard,
    onOpen: () -> Unit,
    onUntie: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Card(
        onClick = onOpen,
        enabled = enabled,
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        LorebookRow(
            card = card,
            supportingText = entryCountLabel(card.lorebook.entryCount),
            extraText = stringResource(R.string.character_lorebooks_primary_hint),
            coverWidth = PRIMARY_COVER_WIDTH
        ) {
            UntieMenu(name = card.lorebook.name, enabled = enabled, onUntie = onUntie)
        }
    }
}

private val PRIMARY_COVER_WIDTH = 80.dp

@Composable
private fun UntieMenu(name: String, enabled: Boolean, onUntie: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.character_lorebooks_more, name))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.lorebook_untie_action)) },
                onClick = {
                    open = false
                    onUntie()
                }
            )
        }
    }
}

@Preview(name = "Primary · light", showBackground = true)
@Preview(name = "Primary · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PrimaryLorebookCardPreview() {
    TravelingTavernTheme {
        PrimaryLorebookCard(
            card = LorebookCard(Lorebook("Harbor City", 24, false, emptyList(), emptyList()), emptyList()),
            onOpen = {},
            onUntie = {}
        )
    }
}
