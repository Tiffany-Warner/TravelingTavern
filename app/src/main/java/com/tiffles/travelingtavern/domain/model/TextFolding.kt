package com.tiffles.travelingtavern.domain.model

import java.text.Normalizer
import java.util.Locale

private val COMBINING_MARKS = Regex("\\p{Mn}+")

/** The text without outer spaces, capitals and accents, to compare or search by. */
internal fun String.foldForCompare(): String =
    Normalizer.normalize(trim(), Normalizer.Form.NFD).replace(COMBINING_MARKS, "").lowercase(Locale.ROOT)
