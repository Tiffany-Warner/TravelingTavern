package com.tiffles.travelingtavern.ui.chat.realtime.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.ui.chat.prompts.components.EditPromptsRow
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeProblem
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeUiState
import com.tiffles.travelingtavern.ui.chat.realtime.rememberMinuteClock
import com.tiffles.travelingtavern.ui.chat.realtime.timeAt
import com.tiffles.travelingtavern.ui.components.InfoIcon
import com.tiffles.travelingtavern.ui.components.SheetErrorLine
import com.tiffles.travelingtavern.ui.components.SheetMessage
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import java.time.ZoneId
import java.time.ZonedDateTime

/** Chat → ⋮ → Real time: whether this character knows the real time, saved in their card. A tap on Edit prompts closes it first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RealTimeSheet(
    state: RealTimeUiState,
    onSetOn: (Boolean) -> Unit,
    onSetNoticesAway: (Boolean) -> Unit,
    onChooseHome: () -> Unit,
    onEditPrompts: () -> Unit,
    onDismiss: () -> Unit
) {
    var info by rememberSaveable { mutableStateOf<RealTimeInfo?>(null) }
    val now by rememberMinuteClock()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        RealTimeContent(
            state = state,
            now = now,
            onSetOn = onSetOn,
            onSetNoticesAway = onSetNoticesAway,
            onChooseHome = onChooseHome,
            onEditPrompts = {
                onDismiss()
                onEditPrompts()
            },
            onInfo = { info = it }
        )
    }
    info?.let { RealTimeInfoSheet(info = it, characterName = state.characterName, onDismiss = { info = null }) }
}

/** The sheet's content at [now], the user's own time: the title alone until the card is read, then the switches, or why there are none. */
@Composable
fun RealTimeContent(
    state: RealTimeUiState,
    now: ZonedDateTime,
    onSetOn: (Boolean) -> Unit,
    onSetNoticesAway: (Boolean) -> Unit,
    onChooseHome: () -> Unit,
    onEditPrompts: () -> Unit,
    onInfo: (RealTimeInfo) -> Unit
) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Text(
            text = stringResource(R.string.real_time_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() }
        )
        val setting = state.setting
        when {
            state.problem == RealTimeProblem.LoadFailed -> SheetMessage(stringResource(R.string.real_time_load_failed), Modifier.padding(16.dp))
            setting == null -> Unit
            setting.isNewer -> SheetMessage(stringResource(R.string.real_time_newer), Modifier.padding(16.dp))
            else -> {
                state.problem?.let { ProblemLine(it) }
                RealTimeSwitches(state, setting, now, onSetOn, onSetNoticesAway, onChooseHome, onEditPrompts, onInfo)
            }
        }
    }
}

@Composable
private fun RealTimeSwitches(
    state: RealTimeUiState,
    setting: RealTime,
    now: ZonedDateTime,
    onSetOn: (Boolean) -> Unit,
    onSetNoticesAway: (Boolean) -> Unit,
    onChooseHome: () -> Unit,
    onEditPrompts: () -> Unit,
    onInfo: (RealTimeInfo) -> Unit
) {
    val rowModifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
    SwitchRow(
        label = stringResource(R.string.real_time_on),
        supporting = stringResource(R.string.real_time_on_detail, state.characterName),
        checked = setting.isOn,
        enabled = !state.isSaving,
        onCheckedChange = onSetOn,
        modifier = rowModifier,
        info = { InfoIcon(label = stringResource(R.string.real_time_on_info_label), onClick = { onInfo(RealTimeInfo.KnowsTheTime) }) }
    )
    if (!setting.isOn) return
    TimeCard(characterName = state.characterName, now = state.home.timeAt(now), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp))
    HomeRow(place = state.home?.inWords() ?: setting.city, onClick = onChooseHome)
    SwitchRow(
        label = stringResource(R.string.real_time_away),
        supporting = stringResource(R.string.real_time_away_detail, state.characterName),
        checked = setting.noticesAway,
        enabled = !state.isSaving,
        onCheckedChange = onSetNoticesAway,
        modifier = rowModifier,
        info = { InfoIcon(label = stringResource(R.string.real_time_away_info_label), onClick = { onInfo(RealTimeInfo.NoticesAway) }) }
    )
    EditPromptsRow(onClick = onEditPrompts, inset = 16.dp)
}

/** Where they live: opens the list of cities. [place]: null for the user's own time. */
@Composable
private fun HomeRow(place: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.real_time_home), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = place ?: stringResource(R.string.real_time_same_time),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "Tokyo, Japan", or only the name when there is no country or it is the same ("Singapore"). */
@Composable
private fun City.inWords(): String =
    if (country.isEmpty() || country == name) name else stringResource(R.string.real_time_city_and_country, name, country)

/** Why the change was taken back; TalkBack reads it when it appears. */
@Composable
internal fun ProblemLine(problem: RealTimeProblem) {
    Box(modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        SheetErrorLine(stringResource(if (problem == RealTimeProblem.Busy) R.string.real_time_busy else R.string.real_time_not_saved))
    }
}

@Composable
private fun RealTimePreview(state: RealTimeUiState) {
    TravelingTavernTheme {
        Surface {
            RealTimeContent(
                state = state.copy(isOpen = true, characterName = "Haru"),
                now = ZonedDateTime.of(2026, 12, 25, 1, 12, 0, 0, ZoneId.of("UTC")),
                onSetOn = {},
                onSetNoticesAway = {},
                onChooseHome = {},
                onEditPrompts = {},
                onInfo = {}
            )
        }
    }
}

@Preview(name = "Real time · on · light", showBackground = true)
@Preview(name = "Real time · on · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RealTimeOnPreview() = RealTimePreview(RealTimeUiState(setting = RealTime(isOn = true), home = City("Asia/Tokyo", "Tokyo", "Japan")))

@Preview(name = "Real time · off, not saved", showBackground = true)
@Composable
private fun RealTimeNotSavedPreview() = RealTimePreview(RealTimeUiState(setting = RealTime(), problem = RealTimeProblem.NotSaved))

@Preview(name = "Real time · couldn't read", showBackground = true)
@Composable
private fun RealTimeLoadFailedPreview() = RealTimePreview(RealTimeUiState(problem = RealTimeProblem.LoadFailed))
