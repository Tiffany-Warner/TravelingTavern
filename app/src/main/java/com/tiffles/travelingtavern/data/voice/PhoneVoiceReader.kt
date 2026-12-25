package com.tiffles.travelingtavern.data.voice

import android.icu.text.DisplayContext
import android.icu.text.LocaleDisplayNames
import android.icu.util.ULocale
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** This phone's voices, numbered and named in the phone's language, and the last ones read. */
@Singleton
class PhoneVoiceReader @Inject constructor(private val speech: PhoneSpeech) {

    private val _latest = MutableStateFlow<PhoneVoices?>(null)
    val latest: StateFlow<PhoneVoices?> = _latest.asStateFlow()

    /** Asks the engine again; throws a [PhoneSpeechException] when it doesn't answer. */
    suspend fun read(): PhoneVoices = phoneVoicesOf(speech.voices(), Locale.getDefault(), ::label).also { _latest.value = it }

    /** "English (Australia)", in the phone's language. Android has no short country names, so two come from here. */
    private fun label(locale: Locale): String {
        val names = LocaleDisplayNames.getInstance(ULocale.getDefault(), DisplayContext.CAPITALIZATION_FOR_UI_LIST_OR_MENU)
        val short = SHORT_COUNTRIES[locale.country].takeIf { Locale.getDefault().language == Locale.ENGLISH.language }
        return if (short != null) "${names.languageDisplayName(locale.language)} ($short)" else names.localeDisplayName(locale)
    }

    private companion object {
        val SHORT_COUNTRIES = mapOf("US" to "US", "GB" to "UK")
    }
}
