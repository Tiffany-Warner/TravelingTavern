package com.tiffles.travelingtavern.ui.settings.components

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import com.tiffles.travelingtavern.ui.components.Choice
import com.tiffles.travelingtavern.ui.components.ChoiceList
import com.tiffles.travelingtavern.ui.components.ChoiceSheet
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The app's colors: Same as phone, Light or Dark. [selected]: null while the saved choice is read. */
@Composable
fun AppearanceSheet(selected: Appearance?, onPick: (Appearance) -> Unit, onDismiss: () -> Unit) {
    ChoiceSheet(
        title = stringResource(R.string.settings_appearance),
        choices = Appearance.entries.map { Choice(it, appearanceLabel(it)) },
        selected = selected,
        onPick = onPick,
        onDismiss = onDismiss,
        note = stringResource(R.string.settings_appearance_note)
    )
}

/** What a choice is called, in the sheet and on the Settings row. */
@Composable
fun appearanceLabel(appearance: Appearance): String = stringResource(
    when (appearance) {
        Appearance.SameAsPhone -> R.string.settings_appearance_same_as_phone
        Appearance.Light -> R.string.settings_appearance_light
        Appearance.Dark -> R.string.settings_appearance_dark
    }
)

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AppearanceSheetPreview() {
    TravelingTavernTheme {
        Surface {
            ChoiceList(
                title = stringResource(R.string.settings_appearance),
                choices = Appearance.entries.map { Choice(it, appearanceLabel(it)) },
                selected = Appearance.SameAsPhone,
                onPick = {},
                note = stringResource(R.string.settings_appearance_note)
            )
        }
    }
}
