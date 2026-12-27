package com.tiffles.travelingtavern.ui.chats.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ChatLabel
import com.tiffles.travelingtavern.domain.model.chats.ChatOffshoot
import com.tiffles.travelingtavern.ui.chat.realtime.rememberPhoneTimeFormat
import com.tiffles.travelingtavern.ui.components.RelativeTime
import com.tiffles.travelingtavern.ui.components.label
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** "Beach trip · Started Dec 12": tells a character's chats apart. A long name is cut, never the date. */
@Composable
fun ChatLabelLine(label: ChatLabel, now: Instant, zone: ZoneId, modifier: Modifier = Modifier) {
    val details = listOfNotNull(label.offshoot?.text(), label.startedAt?.let { startedText(it, label.showTime, now, zone) })
    Row(modifier = modifier) {
        label.name?.let { name ->
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        if (details.isNotEmpty()) {
            Text(
                text = (if (label.name == null) "" else SEPARATOR) + details.joinToString(SEPARATOR),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ChatOffshoot.text(): String = when (kind) {
    ChatOffshoot.Kind.Branch -> stringResource(R.string.chats_branch, number)
    ChatOffshoot.Kind.Checkpoint -> stringResource(R.string.chats_checkpoint, number)
}

@Composable
private fun startedText(startedAt: LocalDateTime, showTime: Boolean, now: Instant, zone: ZoneId): String {
    val today = now.atZone(zone).toLocalDate()
    val day = startedDay(startedAt.toLocalDate(), today)
    if (!showTime) return day
    val time = rememberPhoneTimeFormat(now.atZone(zone)).time(startedAt.atZone(zone))
    return stringResource(R.string.chats_started_time, day, time)
}

@Composable
private fun startedDay(date: LocalDate, today: LocalDate): String = when (date) {
    today -> stringResource(R.string.chats_started_today)
    today.minusDays(1) -> stringResource(R.string.chats_started_yesterday)
    else -> stringResource(R.string.chats_started_on, RelativeTime.OnDate(date, showYear = date.year != today.year).label())
}

private const val SEPARATOR = " · "

@Preview(name = "Label · light", showBackground = true, widthDp = 260)
@Preview(name = "Label · dark", showBackground = true, widthDp = 260, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatLabelLinePreview() {
    val now = Instant.parse("2026-12-27T18:00:00Z")
    val zone = ZoneId.of("UTC")
    val started = LocalDateTime.parse("2026-12-12T14:19:00")
    TravelingTavernTheme {
        Column {
            ChatLabelLine(ChatLabel(startedAt = started), now, zone)
            ChatLabelLine(ChatLabel(startedAt = started, showTime = true), now, zone)
            ChatLabelLine(ChatLabel(offshoot = ChatOffshoot(ChatOffshoot.Kind.Branch, 1), startedAt = started), now, zone)
            ChatLabelLine(ChatLabel(name = "The very long weekend at the beach", startedAt = started), now, zone)
        }
    }
}
