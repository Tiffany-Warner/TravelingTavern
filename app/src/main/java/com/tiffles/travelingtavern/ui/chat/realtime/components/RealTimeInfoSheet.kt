package com.tiffles.travelingtavern.ui.chat.realtime.components

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.InfoSheetContent
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Real time sheet's switches that have an info icon. */
enum class RealTimeInfo { KnowsTheTime, NoticesAway }

/** What the switch [info] does, in plain words. */
@Composable
fun RealTimeInfoSheet(info: RealTimeInfo, characterName: String, onDismiss: () -> Unit) {
    InfoSheet(title = info.title(), paragraphs = info.paragraphs(characterName), onDismiss = onDismiss)
}

@Composable
private fun RealTimeInfo.title(): String = stringResource(
    when (this) {
        RealTimeInfo.KnowsTheTime -> R.string.real_time_on
        RealTimeInfo.NoticesAway -> R.string.real_time_away
    }
)

@Composable
private fun RealTimeInfo.paragraphs(characterName: String): List<AnnotatedString> = when (this) {
    RealTimeInfo.KnowsTheTime -> listOf(
        stringResource(R.string.real_time_on_info_1),
        stringResource(R.string.real_time_on_info_2, characterName),
        stringResource(R.string.real_time_on_info_3)
    )
    RealTimeInfo.NoticesAway -> listOf(
        stringResource(R.string.real_time_away_info_1, characterName),
        stringResource(R.string.real_time_away_info_2),
        stringResource(R.string.real_time_away_info_3, characterName)
    )
}.map(::AnnotatedString)

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RealTimeInfoPreview() {
    TravelingTavernTheme {
        Surface {
            InfoSheetContent(title = RealTimeInfo.KnowsTheTime.title(), paragraphs = RealTimeInfo.KnowsTheTime.paragraphs("Haru"))
        }
    }
}
