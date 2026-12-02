package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlin.math.min

/** A loaded picture to crop: what to draw and its width-to-height ratio. */
data class CropImage(val painter: Painter, val aspectRatio: Float)

/**
 * A full-screen crop step for the picture at [imageUri] (a content URI): the picture under a fixed
 * frame of [frameAspect] (width / height), moved by dragging and zoomed by pinching. Use hands the
 * framed part to [onUse]; Cancel and Back call [onCancel]. Its position survives a rotation.
 */
@Composable
fun PhotoCropDialog(
    imageUri: String,
    frameAspect: Float,
    onUse: (PhotoCrop) -> Unit,
    onCancel: () -> Unit
) {
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        MatchSystemBarIcons()
        val context = LocalPlatformContext.current
        val request = remember(imageUri) {
            ImageRequest.Builder(context).data(imageUri).size(PREVIEW_MAX_PX).build()
        }
        val painter = rememberAsyncImagePainter(request)
        val state by painter.state.collectAsStateWithLifecycle()
        var frame by rememberSaveable(imageUri, stateSaver = CropFrame.Saver) { mutableStateOf(CropFrame()) }
        val image = (state as? AsyncImagePainter.State.Success)?.let { loaded ->
            val size = loaded.painter.intrinsicSize
            if (size.width > 0f && size.height > 0f) CropImage(loaded.painter, size.width / size.height) else null
        }
        PhotoCropContent(
            image = image,
            loadFailed = state is AsyncImagePainter.State.Error,
            frameAspect = frameAspect,
            frame = frame,
            // Reads the latest position when applied, so gesture steps between recompositions all count.
            onFrameUpdate = { update -> frame = update(frame) },
            onUse = { image?.let { onUse(frame.crop(it.aspectRatio, frameAspect)) } },
            onCancel = onCancel
        )
    }
}

/**
 * The dialog draws behind the system bars, in its own window: give that window's status and
 * navigation bar icons the contrast the theme's surface needs (dark icons on a light surface).
 */
@Composable
private fun MatchSystemBarIcons() {
    val view = LocalView.current
    val darkIcons = MaterialTheme.colorScheme.surface.luminance() > HALF_LUMINANCE
    DisposableEffect(view, darkIcons) {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = darkIcons
                isAppearanceLightNavigationBars = darkIcons
            }
        }
        onDispose {}
    }
}

/**
 * The crop screen's content: a title, the crop area (a spinner while [image] loads, a message if
 * it [loadFailed]), then Cancel and Use. Use is enabled once the picture is shown.
 */
@Composable
fun PhotoCropContent(
    image: CropImage?,
    loadFailed: Boolean,
    frameAspect: Float,
    frame: CropFrame,
    onFrameUpdate: ((CropFrame) -> CropFrame) -> Unit,
    onUse: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.safeDrawingPadding()) {
            Text(
                text = stringResource(R.string.crop_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(16.dp).semantics { heading() }
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    image != null -> CropArea(image, frameAspect, frame, onFrameUpdate)
                    loadFailed -> Text(
                        text = stringResource(R.string.crop_load_failed),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                    else -> CircularProgressIndicator()
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.crop_cancel)) }
                Button(onClick = onUse, enabled = image != null) { Text(stringResource(R.string.crop_use)) }
            }
        }
    }
}

/** The picture under the fixed frame; outside the frame it is dimmed toward the surface color. */
@Composable
private fun CropArea(
    image: CropImage,
    frameAspect: Float,
    frame: CropFrame,
    onFrameUpdate: ((CropFrame) -> CropFrame) -> Unit
) {
    val currentOnUpdate by rememberUpdatedState(onFrameUpdate)
    val dim = MaterialTheme.colorScheme.surface.copy(alpha = OUTSIDE_ALPHA)
    val border = MaterialTheme.colorScheme.onSurface
    val description = stringResource(R.string.crop_area_description)
    BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        val density = LocalDensity.current
        // The largest frame of the fixed shape that fits.
        val frameWidth = with(density) { min(maxWidth.toPx(), maxHeight.toPx() * frameAspect) }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .semantics { contentDescription = description }
                .pointerInput(image.aspectRatio, frameAspect, frameWidth) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        currentOnUpdate { current ->
                            current
                                .zoomed(zoom, image.aspectRatio, frameAspect)
                                .moved(pan.x, pan.y, frameWidth, image.aspectRatio, frameAspect)
                        }
                    }
                }
        ) {
            val frameSize = Size(frameWidth, frameWidth / frameAspect)
            val frameTopLeft = Offset((size.width - frameSize.width) / 2, (size.height - frameSize.height) / 2)
            drawPicture(image, frame.clamped(image.aspectRatio, frameAspect), frameAspect, frameTopLeft, frameSize)
            dimOutside(dim, frameTopLeft, frameSize)
            drawRect(border, frameTopLeft, frameSize, style = Stroke(FRAME_BORDER.toPx()))
        }
    }
}

/** Draws the picture scaled and placed so [frame]'s part fills the frame. */
private fun DrawScope.drawPicture(image: CropImage, frame: CropFrame, frameAspect: Float, frameTopLeft: Offset, frameSize: Size) {
    val (visibleWidth, visibleHeight) = frame.visible(image.aspectRatio, frameAspect)
    val shown = Size(frameSize.width / visibleWidth, frameSize.height / visibleHeight)
    val left = frameTopLeft.x + frameSize.width / 2 - frame.centerX * shown.width
    val top = frameTopLeft.y + frameSize.height / 2 - frame.centerY * shown.height
    translate(left, top) { with(image.painter) { draw(shown) } }
}

private fun DrawScope.dimOutside(color: Color, frameTopLeft: Offset, frameSize: Size) {
    val frameBottom = frameTopLeft.y + frameSize.height
    drawRect(color, Offset.Zero, Size(size.width, frameTopLeft.y))
    drawRect(color, Offset(0f, frameBottom), Size(size.width, size.height - frameBottom))
    drawRect(color, Offset(0f, frameTopLeft.y), Size(frameTopLeft.x, frameSize.height))
    drawRect(
        color,
        Offset(frameTopLeft.x + frameSize.width, frameTopLeft.y),
        Size(size.width - frameTopLeft.x - frameSize.width, frameSize.height)
    )
}

/** Big enough to look sharp full screen, small enough not to load a whole camera photo. */
private const val PREVIEW_MAX_PX = 2048
private const val OUTSIDE_ALPHA = 0.7f
private const val HALF_LUMINANCE = 0.5f
private val FRAME_BORDER = 2.dp

@Preview(name = "Crop · light", showBackground = true)
@Preview(name = "Crop · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PhotoCropContentPreview() {
    TravelingTavernTheme {
        PhotoCropContent(
            image = CropImage(ColorPainter(MaterialTheme.colorScheme.tertiary), aspectRatio = 3f / 4f),
            loadFailed = false,
            frameAspect = 4f / 3f,
            frame = CropFrame(),
            onFrameUpdate = {}, onUse = {}, onCancel = {}
        )
    }
}

@Preview(name = "Crop · loading", showBackground = true)
@Composable
private fun PhotoCropLoadingPreview() {
    TravelingTavernTheme {
        PhotoCropContent(
            image = null, loadFailed = false, frameAspect = 4f / 3f, frame = CropFrame(),
            onFrameUpdate = {}, onUse = {}, onCancel = {}
        )
    }
}

@Preview(name = "Crop · failed", showBackground = true)
@Composable
private fun PhotoCropFailedPreview() {
    TravelingTavernTheme {
        PhotoCropContent(
            image = null, loadFailed = true, frameAspect = 4f / 3f, frame = CropFrame(),
            onFrameUpdate = {}, onUse = {}, onCancel = {}
        )
    }
}
