package com.tiffles.travelingtavern.data.voice

import com.tiffles.travelingtavern.domain.model.voice.PhoneVoice
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoices
import java.util.Locale

/**
 * The engine's voices as the app shows them: [phone]'s language first, its own country's before others', then by
 * language. The order never depends on the engine's, so "Voice 3" stays the same voice. [label] names a language.
 */
internal fun phoneVoicesOf(voices: List<EngineVoice>, phone: Locale, label: (Locale) -> String): PhoneVoices {
    val own = phone.twoLetter()
    val sorted = voices.distinctBy { it.id }
        .map { it.copy(locale = it.locale.twoLetter()) }
        .sortedWith(
            compareBy(
                { it.locale.language != own.language },
                { it.locale.country != own.country || it.locale.language != own.language },
                { it.locale.toLanguageTag() },
                { it.id }
            )
        )
    return PhoneVoices(
        all = sorted.mapIndexed { index, voice -> PhoneVoice(voice.id, index + 1, label(voice.locale)) },
        hasPhoneLanguage = sorted.any { it.locale.language == own.language }
    )
}

/** Some engines name their languages with three letters (`eng-USA`), the phone with two (`en-US`). */
private fun Locale.twoLetter(): Locale {
    val language = if (language.length == ISO3_LENGTH) LANGUAGES[language.lowercase()] ?: language else language
    val country = if (country.length == ISO3_LENGTH) COUNTRIES[country.uppercase()] ?: country else country
    return Locale.Builder().setLocale(Locale.ROOT).setLanguage(language).setRegion(country).build()
}

private const val ISO3_LENGTH = 3

private val LANGUAGES: Map<String, String> by lazy {
    Locale.getISOLanguages().associateBy { Locale.forLanguageTag(it).isO3Language }
}

private val COUNTRIES: Map<String, String> by lazy {
    Locale.getISOCountries().associateBy { Locale.Builder().setRegion(it).build().isO3Country }
}
