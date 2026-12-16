package com.tiffles.travelingtavern.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PhotoCrop

/** A lorebook cover's width to height (4:3); photos are cropped to it when chosen. */
const val LOREBOOK_COVER_RATIO = 4f / 3f

/**
 * [coverUrl] cropped to fill: the [crop] part when the user framed it, else from the top for a
 * character portrait ([fromTop], so the face stays in), else centered. The book icon shows in
 * its place until it has loaded (or for good, if it fails or there is none). Decorative: the
 * grid card and the detail screen show the name as text. [modifier] sets its width; the height follows at 4:3.
 */
@Composable
fun LorebookCover(coverUrl: String?, fromTop: Boolean, crop: PhotoCrop?, modifier: Modifier = Modifier) {
    var loaded by remember(coverUrl) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .aspectRatio(LOREBOOK_COVER_RATIO)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (!loaded) {
            Icon(
                painter = painterResource(R.drawable.ic_book_outline),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp).testTag(LorebookCoverTags.BOOK_TILE)
            )
        }
        if (coverUrl != null && crop != null) {
            FramedPicture(
                url = coverUrl,
                crop = crop,
                frameAspect = LOREBOOK_COVER_RATIO,
                onLoaded = { loaded = true },
                modifier = Modifier.matchParentSize().testTag(LorebookCoverTags.PICTURE)
            )
        } else if (coverUrl != null) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = if (fromTop) Alignment.TopCenter else Alignment.Center,
                onSuccess = { loaded = true },
                modifier = Modifier.matchParentSize().testTag(LorebookCoverTags.PICTURE)
            )
        }
    }
}

/** Test tags for the cover: both parts are decorative, so they have no text or description to find. */
object LorebookCoverTags {
    const val BOOK_TILE = "tt-lorebook-book-tile"
    const val PICTURE = "tt-lorebook-picture"
}

@Composable
fun entryCountLabel(count: Int?): String =
    if (count == null) stringResource(R.string.lorebooks_entries_unknown)
    else pluralStringResource(R.plurals.lorebooks_entries, count, count)
