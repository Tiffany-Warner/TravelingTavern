package com.tiffles.travelingtavern.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.ImageDecoder
import android.util.Log
import androidx.core.net.toUri
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Base64
import javax.inject.Inject
import kotlin.math.max

/**
 * [PictureEncoder] for content and file URIs. [PictureShape.Original] scales the picture down to
 * [MAX_EDGE_PX] on its long edge (SillyTavern crops and resizes a persona picture itself, and a
 * full-size photo would make the script handed to the WebView several megabytes long);
 * [PictureShape.Card] keeps the framed part, scaled to a character card ([CardCrop]); [PictureShape.Region]
 * keeps only the part the user chose, scaled down the same way ([RegionCrop]); [PictureShape.Expression] keeps
 * see-through parts, which JPEG can't.
 */
class ContentPictureEncoder @Inject constructor(
    @ApplicationContext private val context: Context
) : PictureEncoder {

    override suspend fun encode(uri: String, shape: PictureShape): String? = withContext(Dispatchers.IO) {
        try {
            val bitmap = decode(uri, shape)
            val isWebp = shape is PictureShape.Expression
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(if (isWebp) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.JPEG, QUALITY, out)
                out.toByteArray()
            }
            bitmap.recycle()
            (if (isWebp) "data:image/webp;base64," else "data:image/jpeg;base64,") + Base64.getEncoder().encodeToString(bytes)
        } catch (e: TooManyPixels) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't read the picked picture: ${e.javaClass.simpleName}")
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Couldn't read the picked picture: ${e.javaClass.simpleName}")
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "No permission to read the picked picture")
            null
        }
    }

    private fun decode(uri: String, shape: PictureShape): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri.toUri())
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            when (shape) {
                PictureShape.Original -> scaleDown(decoder, info.size.width, info.size.height)
                is PictureShape.Card -> cropToCard(decoder, info.size.width, info.size.height, shape.crop)
                is PictureShape.Region -> cropTo(decoder, RegionCrop.of(info.size.width, info.size.height, shape.crop, MAX_EDGE_PX))
                is PictureShape.Expression -> {
                    if (PictureShape.Expression.isTooLarge(info.size.width, info.size.height)) throw TooManyPixels()
                    cropTo(
                        decoder,
                        RegionCrop.within(
                            info.size.width, info.size.height, shape.crop, PictureShape.Expression.MAX_WIDTH, PictureShape.Expression.MAX_HEIGHT
                        )
                    )
                }
            }
            // Hardware bitmaps can't be compressed.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    private fun scaleDown(decoder: ImageDecoder, width: Int, height: Int) {
        val longEdge = max(width, height)
        if (longEdge > MAX_EDGE_PX) {
            val scale = MAX_EDGE_PX.toFloat() / longEdge
            decoder.setTargetSize((width * scale).toInt(), (height * scale).toInt())
        }
    }

    /** Scales so the framed part covers the card, then keeps the card's size of it (in scaled pixels). */
    private fun cropToCard(decoder: ImageDecoder, width: Int, height: Int, framed: PhotoCrop) {
        val crop = CardCrop.of(width, height, framed)
        decoder.setTargetSize(crop.scaledWidth, crop.scaledHeight)
        decoder.crop = Rect(crop.left, crop.top, crop.left + CardCrop.WIDTH, crop.top + CardCrop.HEIGHT)
    }

    /** Scales so the chosen part fits, then keeps only that part (in scaled pixels). */
    private fun cropTo(decoder: ImageDecoder, region: RegionCrop) {
        decoder.setTargetSize(region.scaledWidth, region.scaledHeight)
        decoder.crop = Rect(region.left, region.top, region.right, region.bottom)
    }

    private companion object {
        const val TAG = "PictureEncoder"
        const val MAX_EDGE_PX = 1024
        const val QUALITY = 90
    }
}
