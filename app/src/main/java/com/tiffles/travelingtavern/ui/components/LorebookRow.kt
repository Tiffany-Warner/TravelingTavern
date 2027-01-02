package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * One lorebook in a list: its cover (the book tile when it has none) at [coverWidth], its name and
 * one line of [supportingText] ([overline] above the name, [extraText] last), then [trailing] (an untie button, a checkbox, a menu). The caller
 * adds any tap handling through [modifier].
 */
@Composable
fun LorebookRow(
    card: LorebookCard,
    supportingText: String,
    modifier: Modifier = Modifier,
    coverWidth: Dp = DEFAULT_COVER_WIDTH,
    extraText: String? = null,
    overline: String? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LorebookCover(
            coverUrl = card.coverUrl,
            fromTop = card.coverIsPortrait,
            crop = card.coverCrop,
            modifier = Modifier.width(coverWidth).clip(MaterialTheme.shapes.medium)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            overline?.let { SecondaryText(it, style = MaterialTheme.typography.bodySmall) }
            Text(card.lorebook.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            SecondaryText(supportingText)
            extraText?.let { SecondaryText(it, style = MaterialTheme.typography.bodySmall) }
        }
        trailing()
    }
}

@Composable
private fun SecondaryText(text: String, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    Text(text = text, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val DEFAULT_COVER_WIDTH = 64.dp

@Preview(name = "Lorebook row · light", showBackground = true)
@Preview(name = "Lorebook row · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LorebookRowPreview() {
    TravelingTavernTheme {
        LorebookRow(
            card = LorebookCard(Lorebook("Harbor City", 24, false, emptyList(), emptyList()), emptyList()),
            supportingText = "24 entries",
            extraText = "Saved in the card, goes with it on export"
        )
    }
}
