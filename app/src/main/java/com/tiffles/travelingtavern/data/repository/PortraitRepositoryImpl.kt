package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.media.SmallPictures
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.domain.model.appearance.pictureTint
import com.tiffles.travelingtavern.domain.repository.PortraitRepository
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * [PortraitRepository] on very small copies of the portraits. SillyTavern gives a character without a portrait a copy of its own
 * question mark, under the character's file name, so only the picture itself tells.
 */
@Singleton
class PortraitRepositoryImpl @Inject constructor(private val pictures: SmallPictures) : PortraitRepository {

    /** By address, which changes with the portrait. */
    private val tints = ConcurrentHashMap<String, Rgb>()

    override suspend fun tint(portraitUrl: String): Rgb? {
        tints[portraitUrl]?.let { return it }
        val colors = colorsOf(portraitUrl) ?: return null
        val average = Rgb(colors.averageOf { it.red }, colors.averageOf { it.green }, colors.averageOf { it.blue })
        return pictureTint(average).also { tints[portraitUrl] = it }
    }

    override suspend fun isPlaceholder(portraitUrl: String): Boolean? {
        val colors = colorsOf(portraitUrl) ?: return null
        val questionMark = questionMarkFor(portraitUrl)?.let { colorsOf(it) } ?: return null
        return colors.isSameAs(questionMark)
    }

    private suspend fun colorsOf(url: String): List<Rgb>? = pictures.colorsOf(url, WIDTH, HEIGHT)?.map { it.toRgb() }

    private fun questionMarkFor(portraitUrl: String): String? =
        portraitUrl.substringBefore(PORTRAITS, missingDelimiterValue = "").takeIf { it.isNotEmpty() }?.plus(QUESTION_MARK)

    private fun List<Rgb>.averageOf(part: (Rgb) -> Int): Int = sumOf(part) / size

    /** SillyTavern saves the copy anew, so its colors differ a little. */
    private fun List<Rgb>.isSameAs(other: List<Rgb>): Boolean =
        zip(other).sumOf { (one, two) -> abs(one.red - two.red) + abs(one.green - two.green) + abs(one.blue - two.blue) } <= size * PARTS * MAX_DIFFERENCE

    private fun Int.toRgb() = Rgb(this shr 16 and 0xFF, this shr 8 and 0xFF, this and 0xFF)

    private companion object {
        const val WIDTH = 24
        const val HEIGHT = 36
        const val PARTS = 3
        const val MAX_DIFFERENCE = 6

        /** Where SillyTavern has the portraits, and its question mark. */
        const val PORTRAITS = "/characters/"
        const val QUESTION_MARK = "/img/ai4.png"
    }
}
