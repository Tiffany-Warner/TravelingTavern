package com.tiffles.travelingtavern.domain.model.appearance

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** A color of 0 to 255 per part. */
data class Rgb(val red: Int, val green: Int, val blue: Int) {

    /** How light it is, 0 to 1, as WCAG counts it. */
    val luminance: Double get() = 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)

    /** This color, [alpha] solid, over [behind]. */
    fun over(behind: Rgb, alpha: Double): Rgb {
        fun mix(top: Int, below: Int) = (top * alpha + below * (1 - alpha)).roundToInt()
        return Rgb(mix(red, behind.red), mix(green, behind.green), mix(blue, behind.blue))
    }

    /** The contrast of text in this color on [behind], 1 to 21. */
    fun contrastOn(behind: Rgb): Double {
        val lighter = max(luminance, behind.luminance)
        val darker = min(luminance, behind.luminance)
        return (lighter + 0.05) / (darker + 0.05)
    }

    companion object {
        val White = Rgb(255, 255, 255)
        val Black = Rgb(0, 0, 0)
    }
}

/** The tint before a character's own is known, and for a gray picture. */
val NeutralTint = Rgb(37, 37, 37)

/**
 * The dark color that lies over a picture whose average color is [average], so that white text can stand on it: its hue, never
 * strong, and always equally dark whatever the picture is like.
 */
fun pictureTint(average: Rgb): Rgb {
    val parts = listOf(average.red, average.green, average.blue)
    val strongest = parts.max()
    if (strongest == 0) return NeutralTint
    val strength = (strongest - parts.min()) / strongest.toDouble()
    val kept = if (strength == 0.0) 0.0 else min(strength, MAX_STRENGTH) / strength
    // The same hue with at most [MAX_STRENGTH], then as light or dark as the tint has to be.
    val pale = parts.map { strongest - (strongest - it) * kept }
    var low = 0.0
    var high = 255.0 / strongest
    repeat(BISECTIONS) {
        val middle = (low + high) / 2
        if (pale.toRgb(middle).luminance > LUMINANCE) high = middle else low = middle
    }
    return pale.toRgb(low)
}

private fun List<Double>.toRgb(factor: Double): Rgb = map { (it * factor).roundToInt().coerceIn(0, 255) }.let { (red, green, blue) -> Rgb(red, green, blue) }

private fun linear(part: Int): Double {
    val value = part / 255.0
    return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
}

private const val LUMINANCE = 0.019
private const val MAX_STRENGTH = 0.4
private const val BISECTIONS = 16
