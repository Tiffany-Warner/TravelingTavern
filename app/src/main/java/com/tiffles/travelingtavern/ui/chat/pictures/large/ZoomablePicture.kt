package com.tiffles.travelingtavern.ui.chat.pictures.large

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.network.HttpException
import coil3.request.ImageRequest
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlin.math.roundToInt

/**
 * The picture at [url], whole: as wide as the screen, or [maxHeight] high when it would be higher than that, as in landscape.
 * Two fingers zoom; [onZoomed] tells whether it is larger than whole. [over] is drawn on it.
 */
@Composable
internal fun ZoomablePicture(
    url: String,
    description: String,
    maxHeight: Dp,
    modifier: Modifier = Modifier,
    onZoomed: (Boolean) -> Unit = {},
    over: @Composable BoxScope.() -> Unit = {}
) {
    var tries by remember(url) { mutableIntStateOf(0) }
    var loading by remember(url, tries) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
    Box(modifier = modifier.fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
        val request = ImageRequest.Builder(LocalContext.current).data(url).memoryCacheKeyExtra("try", "$tries").build()
        AsyncImage(
            model = request,
            contentDescription = description,
            contentScale = ContentScale.Fit,
            onState = { loading = it },
            modifier = Modifier.fillMaxWidth().wholeWithin(maxHeight, (loading as? AsyncImagePainter.State.Success)?.painter).zoomable(url, onZoomed)
        )
        when (val now = loading) {
            is AsyncImagePainter.State.Error -> NotLoaded(isGone = now.isGone(), onRetry = { tries++ })
            is AsyncImagePainter.State.Success -> Unit
            else -> Box(Modifier.fillMaxWidth().heightIn(min = EMPTY_HEIGHT), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        over()
    }
}

/** As high as [picture] is at this width, at most [maxHeight]. */
private fun Modifier.wholeWithin(maxHeight: Dp, picture: Painter?): Modifier = layout { measurable, constraints ->
    val own = picture?.intrinsicSize?.takeIf { it.isSpecified && it.width > 0f && it.height > 0f }
    val most = maxHeight.roundToPx()
    val height = own?.let { (constraints.maxWidth * it.height / it.width).roundToInt().coerceIn(1, most.coerceAtLeast(1)) }
    val placeable = measurable.measure(if (height == null) constraints.copy(maxHeight = most) else constraints.copy(minHeight = height, maxHeight = height))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** SillyTavern answered that it has no such picture. */
private fun AsyncImagePainter.State.Error.isGone(): Boolean = (result.throwable as? HttpException)?.response?.code == 404

/** In the place of a picture that can't be shown. It is only called deleted when SillyTavern said so. */
@Composable
internal fun NotLoaded(isGone: Boolean, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = EMPTY_HEIGHT).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painterResource(R.drawable.ic_broken_image),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp).size(40.dp)
        )
        Text(
            stringResource(if (isGone) R.string.large_picture_gone else R.string.large_picture_not_loaded),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        if (!isGone) TextButton(onClick = onRetry) { Text(stringResource(R.string.large_picture_retry)) }
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NotLoadedPreview() {
    TravelingTavernTheme { Surface { NotLoaded(isGone = false, onRetry = {}) } }
}

/** Two fingers zoom in, up to [MAX_ZOOM] times; one finger then moves the picture. Another [key] starts whole again. */
@Composable
private fun Modifier.zoomable(key: String, onZoomed: (Boolean) -> Unit): Modifier {
    var zoom by remember(key) { mutableFloatStateOf(1f) }
    var offset by remember(key) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val isZoomed = zoom > 1f
    val report by rememberUpdatedState(onZoomed)
    LaunchedEffect(key, isZoomed) { report(isZoomed) }
    val state = rememberTransformableState { zoomChange, offsetChange, _ ->
        zoom = (zoom * zoomChange).coerceIn(1f, MAX_ZOOM)
        offset = (offset + offsetChange * zoom).within(size, zoom)
    }
    return this
        .onSizeChanged { size = it }
        .graphicsLayer {
            scaleX = zoom
            scaleY = zoom
            translationX = offset.x
            translationY = offset.y
        }
        // While it shows whole, one finger scrolls the page.
        .transformable(state, canPan = { zoom > 1f })
}

/** As far as a picture of [size], [zoom] times as large, can move without leaving its frame. */
private fun Offset.within(size: IntSize, zoom: Float): Offset {
    val x = size.width * (zoom - 1) / 2
    val y = size.height * (zoom - 1) / 2
    return Offset(this.x.coerceIn(-x, x), this.y.coerceIn(-y, y))
}

/** Over a picture: which one of [count] shows, and the way to the others. */
@Composable
internal fun PictureArrows(index: Int, count: Int, onPrevious: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = ARROWS_ALPHA), CircleShape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPrevious, enabled = index > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.large_picture_previous))
        }
        Text(
            stringResource(R.string.large_picture_number, index + 1, count),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        IconButton(onClick = onNext, enabled = index < count - 1) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.large_picture_next))
        }
    }
}

private const val MAX_ZOOM = 5f
private const val ARROWS_ALPHA = 0.8f
private val EMPTY_HEIGHT = 240.dp
