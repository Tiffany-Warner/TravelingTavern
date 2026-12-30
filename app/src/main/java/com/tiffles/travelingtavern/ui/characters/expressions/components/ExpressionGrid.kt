package com.tiffles.travelingtavern.ui.characters.expressions.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.ui.components.ListedPicture
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * [header], then a cell per emotion in three columns, more on a wide screen. The one of [adding] shows that its picture is on its
 * way. Pictures that didn't load are tried again when [reads] changes.
 */
@Composable
internal fun ExpressionGrid(
    pictures: Map<Emotion, ExpressionPicture>,
    reads: Int,
    adding: Emotion?,
    enabled: Boolean,
    onOpen: (Emotion) -> Unit,
    header: @Composable () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = if (maxWidth < WIDE) GridCells.Fixed(3) else GridCells.Adaptive(minSize = 120.dp),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
            items(Emotion.entries, key = { it.name }) { emotion ->
                ExpressionCell(emotion, pictures[emotion], reads, isAdding = emotion == adding, enabled = enabled) { onOpen(emotion) }
            }
        }
    }
}

@Composable
private fun ExpressionCell(
    emotion: Emotion,
    picture: ExpressionPicture?,
    reads: Int,
    isAdding: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val name = stringResource(emotion.nameRes)
    val label = if (picture == null) {
        stringResource(R.string.expressions_empty_cell, name.lowercase(LocalConfiguration.current.locales[0]))
    } else {
        stringResource(R.string.expressions_full_cell, name)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 5f)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) {
            if (picture != null) ListedPicture(picture.url, reads)
            when {
                isAdding -> AddingMark()
                picture == null -> Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // The cell itself says it to TalkBack. A long name gets smaller with a large font, so that it stays whole.
        Text(
            name,
            style = MaterialTheme.typography.bodyMedium,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.bodyMedium.fontSize),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {}
        )
    }
}

/** Readable over any picture. */
@Composable
private fun AddingMark() {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = ADDING_ALPHA)),
        contentAlignment = Alignment.Center
    ) { CircularProgressIndicator() }
}

private const val ADDING_ALPHA = 0.7f

/** From this width on more than three columns fit. */
private val WIDE = 600.dp

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExpressionGridPreview() = TravelingTavernTheme {
    Surface {
        ExpressionGrid(mapOf(Emotion.Anger to ExpressionPicture("", emptyList())), 0, Emotion.Amusement, enabled = false, onOpen = {}) {
            Text("1 of 28 added.")
        }
    }
}
