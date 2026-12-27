package com.tiffles.travelingtavern.ui.gallery.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.GalleryPicture
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.flow.first

/**
 * [pictures] in three columns, more on a wide screen. Those that didn't load are tried again when [reads] changes. Scrolls to
 * [lastSeen] when that isn't wholly in view, and calls [onSeen].
 */
@Composable
internal fun GalleryGrid(
    pictures: List<GalleryPicture>,
    reads: Int,
    onOpen: (GalleryPicture) -> Unit,
    state: LazyGridState,
    lastSeen: String?,
    onSeen: () -> Unit
) {
    ShowLastSeen(pictures, state, lastSeen, onSeen)
    StayAtTop(pictures.first(), state)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = if (maxWidth < WIDE) GridCells.Fixed(3) else GridCells.Adaptive(minSize = 120.dp),
            state = state,
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(pictures, key = { _, picture -> picture.file }) { index, picture ->
                GalleryCell(picture, stringResource(R.string.gallery_picture, index + 1, pictures.size), reads) { onOpen(picture) }
            }
        }
    }
}

@Composable
private fun ShowLastSeen(pictures: List<GalleryPicture>, state: LazyGridState, lastSeen: String?, onSeen: () -> Unit) {
    val now by rememberUpdatedState(pictures)
    LaunchedEffect(lastSeen) {
        if (lastSeen == null) return@LaunchedEffect
        // What was measured before the picture was opened may be of an older list.
        val layout = snapshotFlow { state.layoutInfo }.first { it.totalItemsCount == now.size && it.visibleItemsInfo.isNotEmpty() }
        val index = now.indexOfFirst { it.file == lastSeen }
        if (index >= 0) {
            val cell = layout.visibleItemsInfo.find { it.key == lastSeen }
            val isInView = cell != null && cell.offset.y >= 0 && cell.offset.y + cell.size.height <= layout.viewportEndOffset
            if (!isInView) state.scrollToItem(index)
        }
        onSeen()
    }
}

/** A new picture comes in before [first]: a page that is at its top shows it, where the grid would keep the old first one in place. */
@Composable
private fun StayAtTop(first: GalleryPicture, state: LazyGridState) {
    var last by remember { mutableStateOf(first.file) }
    SideEffect {
        if (first.file == last) return@SideEffect
        last = first.file
        if (!state.canScrollBackward) state.requestScrollToItem(0)
    }
}

/** [picture] cropped from its top; a tile with an icon when it can't be loaded. */
@Composable
private fun GalleryCell(picture: GalleryPicture, label: String, reads: Int, onClick: () -> Unit) {
    var tries by remember(picture.url) { mutableIntStateOf(0) }
    var isFailed by remember(picture.url) { mutableStateOf(false) }
    LaunchedEffect(reads) {
        if (isFailed) {
            isFailed = false
            tries++
        }
    }
    Box(
        modifier = Modifier
            .aspectRatio(3f / 4f)
            .clip(MaterialTheme.shapes.extraSmall)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        if (isFailed) {
            Icon(painterResource(R.drawable.ic_broken_image), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(picture.url).memoryCacheKeyExtra("try", "$tries").build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            onSuccess = { isFailed = false },
            onError = { isFailed = true },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** From this width on more than three columns fit. */
private val WIDE = 600.dp

@Preview(name = "Not loaded · light", showBackground = true)
@Preview(name = "Not loaded · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun GalleryGridPreview() = TravelingTavernTheme {
    Surface { GalleryGrid(List(7) { GalleryPicture("$it", "$it", "") }, 0, {}, rememberLazyGridState(), null, {}) }
}
