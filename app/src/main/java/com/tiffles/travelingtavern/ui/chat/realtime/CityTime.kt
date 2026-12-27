package com.tiffles.travelingtavern.ui.chat.realtime

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.tiffles.travelingtavern.domain.model.characters.City
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What a clock in this city shows at [now]; [now] itself without a city. */
fun City?.timeAt(now: ZonedDateTime): ZonedDateTime = if (this == null) now else now.withZoneSameInstant(ZoneId.of(zone))

/** Whether clocks in this city and the user's own show something else at [now]. */
fun City.isAtAnotherTime(now: ZonedDateTime): Boolean = timeAt(now).offset != now.offset

/** Writes dates and times the way the phone does: its language, and its 12- or 24-hour clock. */
class PhoneTimeFormat(private val locale: Locale, is24Hour: Boolean) {

    private val hourAndMinute = if (is24Hour) "Hm" else "hma"
    private val clock = formatter(hourAndMinute)
    private val dayAndClock = formatter("E$hourAndMinute")
    private val date = formatter("EEEEMMMMd")

    /** 1:12 AM */
    fun time(at: ZonedDateTime): String = at.format(clock)

    /** Friday, December 25 */
    fun date(at: ZonedDateTime): String = at.format(date)

    /** The time, with the day before it when that isn't the user's day at [now]: Fri 1:12 AM. */
    fun timeInList(at: ZonedDateTime, now: ZonedDateTime): String = at.format(if (isAnotherDay(at, now)) dayAndClock else clock)

    /** The parts named in [skeleton], in the order the language puts them. */
    private fun formatter(skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
}

internal fun isAnotherDay(theirs: ZonedDateTime, yours: ZonedDateTime): Boolean = theirs.toLocalDate() != yours.toLocalDate()

/** [PhoneTimeFormat] for the phone's settings. [now] ticks, so a changed 12- or 24-hour setting shows within a minute. */
@Composable
fun rememberPhoneTimeFormat(now: ZonedDateTime): PhoneTimeFormat {
    val context: Context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = remember(now, context) { DateFormat.is24HourFormat(context) }
    return remember(locale, is24Hour) { PhoneTimeFormat(locale, is24Hour) }
}
