package com.tiffles.travelingtavern.ui.chat.scene.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** "Scene" beside the persona chip and shaped like it; in the accent container while Mind read is on. */
@Composable
fun SceneChip(mindReadOn: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color = if (mindReadOn) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val label = stringResource(if (mindReadOn) R.string.scene_chip_mind_read_on else R.string.scene_title)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = color,
        contentColor = contentColorFor(color),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .padding(start = 10.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
                .heightIn(min = CONTENT_HEIGHT)
                .alpha(if (enabled) 1f else DISABLED_ALPHA)
                .clearAndSetSemantics { contentDescription = label },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_movie), contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.scene_title), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        }
    }
}

/** The persona chip's picture and its arrow are this tall, so both chips are as high. */
private val CONTENT_HEIGHT = 24.dp

/** Material's alpha for disabled content. */
private const val DISABLED_ALPHA = 0.38f

@Preview(name = "Scene chip · light", showBackground = true)
@Preview(name = "Scene chip · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SceneChipPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                SceneChip(mindReadOn = false, enabled = true, onClick = {})
                SceneChip(mindReadOn = true, enabled = true, onClick = {})
                SceneChip(mindReadOn = true, enabled = false, onClick = {})
            }
        }
    }
}
