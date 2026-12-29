package com.tiffles.travelingtavern.ui.chat.visualnovel

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import com.tiffles.travelingtavern.ui.theme.BackgroundDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** A character's [picture], and its two copies for the time in which the keyboard is open, made once: nothing is blurred or faded while it moves. */
class LoadedPicture(
    val picture: ImageBitmap,
    /** 2:3, its sides and its lower end faded out. */
    val faded: ImageBitmap,
    /** A few blurred pixels, which look like a strong blur when they are drawn over the whole screen. */
    val blurred: ImageBitmap
)

/** For a window [width] pixels wide. */
suspend fun withCopies(picture: ImageBitmap, width: Int): LoadedPicture = withContext(Dispatchers.Default) {
    val source = picture.asAndroidBitmap()
    LoadedPicture(
        picture = source.forDrawing().asImageBitmap(),
        faded = faded(source, minOf(source.width, (width * TYPING_SCALE).roundToInt())).asImageBitmap(),
        blurred = blurred(source).asImageBitmap()
    )
}

/** [width]: as wide as it is shown at most. */
private fun faded(source: Bitmap, width: Int): Bitmap {
    val height = (width * PICTURE_HEIGHT).roundToInt()
    val copy = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(copy)
    // Another shape than 2:3 is cut, its top kept.
    val scale = maxOf(width.toFloat() / source.width, height.toFloat() / source.height)
    val left = (width - source.width * scale) / 2
    canvas.drawBitmap(source, null, RectF(left, 0f, width - left, source.height * scale), Paint(Paint.FILTER_BITMAP_FLAG))
    val fade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    val (none, all) = Color.TRANSPARENT to Color.BLACK
    val sides = floatArrayOf(0f, SIDE_FADE, 1f - SIDE_FADE, 1f)
    fade.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, intArrayOf(none, all, all, none), sides, Shader.TileMode.CLAMP)
    canvas.drawPaint(fade)
    fade.shader = LinearGradient(0f, height * (1f - END_FADE), 0f, height.toFloat(), all, none, Shader.TileMode.CLAMP)
    canvas.drawPaint(fade)
    return copy.forDrawing()
}

/** In the graphics memory, where it is drawn fastest; itself when there is no room. */
private fun Bitmap.forDrawing(): Bitmap = copy(Bitmap.Config.HARDWARE, false) ?: this

private fun blurred(source: Bitmap): Bitmap {
    // In two steps, or most of the picture's pixels wouldn't count.
    val small = source.drawnAt(BLUR_WIDTH * STEP, BLUR_HEIGHT * STEP).drawnAt(BLUR_WIDTH, BLUR_HEIGHT)
    val pixels = IntArray(BLUR_WIDTH * BLUR_HEIGHT)
    small.getPixels(pixels, 0, BLUR_WIDTH, 0, 0, BLUR_WIDTH, BLUR_HEIGHT)
    val result = (1..BLUR_TIMES).fold(pixels) { last, _ -> averaged(last, BLUR_WIDTH, BLUR_HEIGHT) }
    return Bitmap.createBitmap(result, BLUR_WIDTH, BLUR_HEIGHT, Bitmap.Config.ARGB_8888)
}

/** On the app's dark background, for a see-through picture. */
private fun Bitmap.drawnAt(width: Int, height: Int): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
    val canvas = Canvas(it)
    canvas.drawColor(BackgroundDark.toArgb())
    canvas.drawBitmap(this, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
}

/** Each of the solid [pixels] as the average of itself and its neighbors; at an edge the pixel there counts for those that are missing. */
internal fun averaged(pixels: IntArray, width: Int, height: Int): IntArray = IntArray(pixels.size) { at ->
    val (x, y) = at % width to at / width
    var red = 0
    var green = 0
    var blue = 0
    for (dy in -1..1) for (dx in -1..1) {
        val color = pixels[(y + dy).coerceIn(0, height - 1) * width + (x + dx).coerceIn(0, width - 1)]
        red += color shr 16 and 0xFF
        green += color shr 8 and 0xFF
        blue += color and 0xFF
    }
    (0xFF shl 24) or (red / NEIGHBORS shl 16) or (green / NEIGHBORS shl 8) or blue / NEIGHBORS
}

/** The parts of the picture's width and height in which its sides and its lower end fade out. */
private const val SIDE_FADE = 0.2f
private const val END_FADE = 0.35f

private const val BLUR_WIDTH = 24
private const val BLUR_HEIGHT = 36
private const val STEP = 6
private const val BLUR_TIMES = 3
private const val NEIGHBORS = 9
