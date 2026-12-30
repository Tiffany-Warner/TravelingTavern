package com.tiffles.travelingtavern.data.expressions

import androidx.core.net.toUri
import com.tiffles.travelingtavern.data.media.CardFileReader
import com.tiffles.travelingtavern.data.media.PictureEncoder
import com.tiffles.travelingtavern.data.media.PictureShape
import com.tiffles.travelingtavern.data.media.TooManyPixels
import com.tiffles.travelingtavern.data.media.WholeFile
import com.tiffles.travelingtavern.data.media.readWhole
import com.tiffles.travelingtavern.di.CacheFolder
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionFile
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionZip
import com.tiffles.travelingtavern.domain.model.expressions.PickedExpression
import com.tiffles.travelingtavern.domain.model.expressions.ZipLook
import com.tiffles.travelingtavern.domain.model.expressions.byEmotion
import com.tiffles.travelingtavern.domain.repository.PickedExpressionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Base64
import java.util.UUID
import javax.inject.Inject

/** [PickedExpressionRepository] with Android's own picture decoder. A picture from a ZIP file is in the cache only while it is dealt with. */
class PickedExpressionRepositoryImpl @Inject internal constructor(
    private val files: CardFileReader,
    private val encoder: PictureEncoder,
    private val moving: MovingPictures,
    private val zips: ZipFiles,
    @param:CacheFolder private val cache: File
) : PickedExpressionRepository {

    override suspend fun isMoving(uri: String): Boolean = moving.typeOf(uri) != null

    override suspend fun isShownOneMoving(url: String): Boolean = moving.isLoadedOneMoving(url)

    override suspend fun read(uri: String, crop: PhotoCrop): PickedExpression {
        val type = moving.typeOf(uri) ?: return still(uri, crop)
        return when (val whole = files.readWhole(uri, MAX_MOVING_BYTES)) {
            is WholeFile.Read -> PickedExpression.Ready(ExpressionFile(type, whole.content))
            WholeFile.TooBig -> PickedExpression.TooLarge
            WholeFile.Unreadable -> PickedExpression.Unreadable
        }
    }

    private suspend fun still(uri: String, crop: PhotoCrop): PickedExpression {
        val encoded = try {
            encoder.encode(uri, PictureShape.Expression(crop)) ?: return PickedExpression.Unreadable
        } catch (_: TooManyPixels) {
            return PickedExpression.TooLarge
        }
        val content = withContext(Dispatchers.Default) { Base64.getDecoder().decode(encoded.substringAfter(',')) }
        return PickedExpression.Ready(ExpressionFile("webp", content))
    }

    override suspend fun lookInside(uri: String): ZipLook {
        val names = mutableListOf<Pair<Int, String>>()
        val end = zips.walk(uri, target = { place, name -> names += place to fileName(name); null }, onFile = { true })
        val places = names.filter { (_, name) -> name.substringAfterLast('.', "").lowercase() in ENDINGS }
            .byEmotion { (_, name) -> name }
            .mapValues { (_, files) -> files.first().first }
        return when {
            end == ZipEnd.TooLarge -> ZipLook.TooLarge
            end != ZipEnd.Done -> ZipLook.Unreadable
            places.isEmpty() -> ZipLook.None
            else -> ZipLook.Found(ExpressionZip(uri, places))
        }
    }

    override suspend fun eachIn(
        zip: ExpressionZip,
        wanted: Set<Emotion>,
        onPicture: suspend (Emotion, PickedExpression) -> Boolean
    ): Boolean {
        val emotions = zip.places.filterKeys { it in wanted }.entries.associate { (emotion, place) -> place to emotion }
        val file = File(cache, "$LEFT_OVER${UUID.randomUUID()}")
        // From a time Android closed the app in the middle.
        withContext(Dispatchers.IO) { cache.listFiles { old -> old.name.startsWith(LEFT_OVER) }?.forEach { it.delete() } }
        var left = emotions.size
        try {
            val end = zips.walk(
                uri = zip.uri,
                target = { place, _ -> file.takeIf { place in emotions } },
                onFile = { place -> onPicture(emotions.getValue(place), fromZip(file)) && --left > 0 }
            )
            return end == ZipEnd.Stopped || (end == ZipEnd.Done && left == 0)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
    }

    /** All of the picture in [file], in its own shape. */
    private suspend fun fromZip(file: File): PickedExpression {
        val uri = file.toUri().toString()
        val type = moving.typeOf(uri) ?: return still(uri, PhotoCrop.Full)
        if (file.length() > MAX_MOVING_BYTES) return PickedExpression.TooLarge
        return PickedExpression.Ready(ExpressionFile(type, withContext(Dispatchers.IO) { file.readBytes() }))
    }

    /** Without the folders, however they are written. */
    private fun fileName(name: String) = name.substringAfterLast('/').substringAfterLast('\\')

    private companion object {
        const val LEFT_OVER = "expression-"
        val ENDINGS = setOf("png", "jpg", "jpeg", "webp", "gif")
        const val MAX_MOVING_BYTES = 10L * 1024 * 1024
    }
}
