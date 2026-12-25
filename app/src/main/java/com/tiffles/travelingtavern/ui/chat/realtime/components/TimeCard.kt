package com.tiffles.travelingtavern.ui.chat.realtime.components

import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** "For Haru it's now" with [now]'s time, in the phone's 12- or 24-hour clock, and its day. TalkBack reads it as one. */
@Composable
fun TimeCard(characterName: String, now: ZonedDateTime, modifier: Modifier = Modifier) {
    val clock = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hma"
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.real_time_now, characterName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(now.inPhoneFormat(clock), style = MaterialTheme.typography.headlineLarge)
            Text(now.inPhoneFormat("EEEEMMMMd"), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** The parts named in [skeleton], in the order and language of the phone. */
@Composable
private fun ZonedDateTime.inPhoneFormat(skeleton: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TimeCardPreview() {
    TravelingTavernTheme {
        TimeCard(characterName = "Haru", now = ZonedDateTime.of(2026, 12, 25, 1, 12, 0, 0, ZoneId.of("UTC")))
    }
}
