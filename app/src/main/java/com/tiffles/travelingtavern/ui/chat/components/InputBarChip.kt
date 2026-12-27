package com.tiffles.travelingtavern.ui.chat.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** A chip under the message field, shaped like the persona chip; in the accent container while [isOn]. TalkBack reads [description]. */
@Composable
fun InputBarChip(
    @DrawableRes icon: Int,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOn: Boolean = false,
    description: String = label
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (isOn) colors.primaryContainer else colors.surfaceContainerHighest,
        contentColor = if (isOn) colors.onPrimaryContainer else colors.onSurface,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .padding(start = 10.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
                .heightIn(min = CONTENT_HEIGHT)
                .alpha(if (enabled) 1f else DISABLED_ALPHA)
                .clearAndSetSemantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * The chips under the message field. When they don't fit, the [first] one gets narrower, down to [FIRST_MIN_WIDTH]; if that
 * isn't enough, the row scrolls sideways.
 */
@Composable
internal fun InputBarChipRow(first: (@Composable () -> Unit)?, modifier: Modifier = Modifier, others: @Composable () -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val shown = constraints.maxWidth
        Layout(
            contents = listOf(first ?: {}, others),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) { (firstOnes, otherOnes), _ ->
            val gap = GAP.roundToPx()
            val rest = otherOnes.map { it.measure(Constraints()) }
            val restWidth = rest.sumOf { it.width + gap } - if (firstOnes.isEmpty()) gap else 0
            val narrow = firstOnes.map { it.measure(Constraints(maxWidth = maxOf(shown - restWidth, FIRST_MIN_WIDTH.roundToPx()))) }
            val all = narrow + rest
            val height = all.maxOf { it.height }
            layout(narrow.sumOf { it.width } + restWidth, height) {
                var x = 0
                all.forEach { chip ->
                    chip.placeRelative(x, (height - chip.height) / 2)
                    x += chip.width + gap
                }
            }
        }
    }
}

/** The persona chip's picture and its arrow are this tall, so all chips are as high. */
private val CONTENT_HEIGHT = 24.dp

private val GAP = 8.dp

/** The persona's picture, its arrow and a few letters. */
private val FIRST_MIN_WIDTH = 112.dp

/** Material's alpha for disabled content. */
private const val DISABLED_ALPHA = 0.38f

@Preview(name = "Chips · light", showBackground = true)
@Preview(name = "Chips · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun InputBarChipPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                InputBarChip(R.drawable.ic_mic, "Record again", enabled = true, onClick = {})
                InputBarChip(R.drawable.ic_mic, "Record again", enabled = false, onClick = {})
                InputBarChip(R.drawable.ic_movie, "Scene", enabled = true, onClick = {}, isOn = true)
            }
        }
    }
}
