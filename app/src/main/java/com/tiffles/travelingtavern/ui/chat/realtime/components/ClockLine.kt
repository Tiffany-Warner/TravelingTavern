package com.tiffles.travelingtavern.ui.chat.realtime.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.ui.chat.realtime.isAtAnotherTime
import com.tiffles.travelingtavern.ui.chat.realtime.rememberMinuteClock
import com.tiffles.travelingtavern.ui.chat.realtime.rememberPhoneTimeFormat
import com.tiffles.travelingtavern.ui.chat.realtime.timeAt
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import java.time.ZoneId
import java.time.ZonedDateTime

/** Two lines don't fit Chat's top bar with a larger font. */
private const val MAX_FONT_SCALE = 1.3f

/** The time in [city] under the character's name, changing every minute; nothing when it is the user's own time. */
@Composable
fun ClockLine(city: City, characterName: String, enabled: Boolean, onClick: () -> Unit) {
    val now by rememberMinuteClock()
    ClockLineContent(city, now, characterName, enabled, onClick)
}

/**
 * The clock line at [now], the user's own time. Its touch area is 48dp high, like that of every small button,
 * which takes in the name above it.
 */
@Composable
fun ClockLineContent(city: City, now: ZonedDateTime, characterName: String, enabled: Boolean, onClick: () -> Unit) {
    if (LocalDensity.current.fontScale > MAX_FONT_SCALE || !city.isAtAnotherTime(now)) return
    val time = rememberPhoneTimeFormat(now).time(city.timeAt(now))
    val label = stringResource(R.string.clock_line_label, time, city.name, characterName)
    Text(
        text = stringResource(R.string.clock_line, time, city.name),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
    )
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ClockLinePreview() {
    TravelingTavernTheme {
        Surface {
            ClockLineContent(
                city = City("Asia/Tokyo", "Tokyo", "Japan"),
                now = ZonedDateTime.of(2026, 12, 24, 8, 12, 0, 0, ZoneId.of("America/Los_Angeles")),
                characterName = "Haru",
                enabled = true,
                onClick = {}
            )
        }
    }
}
