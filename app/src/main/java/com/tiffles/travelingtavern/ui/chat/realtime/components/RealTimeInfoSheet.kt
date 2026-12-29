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

/** What Knows the real time does for [characterName], in plain words. */
@Composable
fun RealTimeInfoSheet(characterName: String, onDismiss: () -> Unit) {
    InfoSheet(title = stringResource(R.string.real_time_on), paragraphs = realTimeInfo(characterName), onDismiss = onDismiss)
}

@Composable
private fun realTimeInfo(characterName: String): List<AnnotatedString> = listOf(
    stringResource(R.string.real_time_on_info_1),
    stringResource(R.string.real_time_on_info_2, characterName),
    stringResource(R.string.real_time_on_info_3, characterName),
    stringResource(R.string.real_time_on_info_4)
).map(::AnnotatedString)

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RealTimeInfoPreview() {
    TravelingTavernTheme {
        Surface {
            InfoSheetContent(title = stringResource(R.string.real_time_on), paragraphs = realTimeInfo("Haru"))
        }
    }
}
