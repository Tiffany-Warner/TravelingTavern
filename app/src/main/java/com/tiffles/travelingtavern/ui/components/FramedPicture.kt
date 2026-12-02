package com.tiffles.travelingtavern.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.tiffles.travelingtavern.domain.model.PhotoCrop

/**
 * The [crop] part of the picture at [url], filling a frame of [frameAspect] (width / height) the
 * way the crop screen showed it. If the picture changed shape since the crop was saved, the frame
 * is moved and zoomed just enough to stay inside it ([CropFrame.fromCrop]). Draws nothing until
 * the picture has loaded; [onLoaded] is called then. Decorative: no content description.
 */
@Composable
fun FramedPicture(
    url: String,
    crop: PhotoCrop,
    frameAspect: Float,
    onLoaded: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalPlatformContext.current
    val request = remember(url) { ImageRequest.Builder(context).data(url).size(FRAMED_MAX_PX).build() }
    val painter = rememberAsyncImagePainter(
        model = request,
        onState = { if (it is AsyncImagePainter.State.Success) onLoaded() }
    )
    val state by painter.state.collectAsStateWithLifecycle()
    val image = (state as? AsyncImagePainter.State.Success)?.painter?.let { loaded ->
        val size = loaded.intrinsicSize
        if (size.width > 0f && size.height > 0f) CropImage(loaded, size.width / size.height) else null
    }
    // Rebuilt on each composition: cheap arithmetic, and it recomposes only when the picture loads.
    val frame = image?.let { CropFrame.fromCrop(crop, it.aspectRatio, frameAspect) }
    // The picture is drawn larger than the frame; only the frame may show.
    Canvas(modifier = modifier.clipToBounds()) {
        if (image != null && frame != null) drawFramed(image, frame, frameAspect, Offset.Zero, size)
    }
}

/** Draws [image] scaled and placed so [frame]'s part fills the frame at [frameTopLeft], [frameSize] big. */
internal fun DrawScope.drawFramed(image: CropImage, frame: CropFrame, frameAspect: Float, frameTopLeft: Offset, frameSize: Size) {
    val (visibleWidth, visibleHeight) = frame.visible(image.aspectRatio, frameAspect)
    val shown = Size(frameSize.width / visibleWidth, frameSize.height / visibleHeight)
    val left = frameTopLeft.x + frameSize.width / 2 - frame.centerX * shown.width
    val top = frameTopLeft.y + frameSize.height / 2 - frame.centerY * shown.height
    translate(left, top) { with(image.painter) { draw(shown) } }
}

/** Sharp enough for a grid cover, small enough not to load a whole large picture. */
private const val FRAMED_MAX_PX = 1024
