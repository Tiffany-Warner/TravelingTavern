package com.tiffles.travelingtavern.domain.model

import java.text.Normalizer
import java.util.Locale

private val COMBINING_MARKS = Regex("\\p{Mn}+")

/** The text without outer spaces, capitals and accents, to compare or search by. */
internal fun String.foldForCompare(): String = trim().withoutAccents().lowercase(Locale.ROOT)

/** The text with its accents taken off, capitals kept: São is Sao. */
internal fun String.withoutAccents(): String = Normalizer.normalize(this, Normalizer.Form.NFD).replace(COMBINING_MARKS, "")
