package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The sheet a file is imported in. While [isRunning], a tap outside or a swipe doesn't close it; Back and Cancel
 * stop the import ([onCancel]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSheet(isRunning: Boolean, onCancel: () -> Unit, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedSheetState(),
        sheetGesturesEnabled = !isRunning,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !isRunning, shouldDismissOnClickOutside = !isRunning)
    ) {
        BackHandler(enabled = isRunning, onBack = onCancel)
        content()
    }
}

/** [label] over a progress bar, and Cancel. A locked phone would interrupt the import, so the screen stays on for it. */
@Composable
fun ImportRunning(label: String, onCancel: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.keepScreenOn().semantics { liveRegion = LiveRegionMode.Polite }
    )
    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    SheetOutlinedButton(stringResource(R.string.import_card_cancel), onClick = onCancel)
}

/** Why it didn't work, with another try and a way out. */
@Composable
fun ImportFailed(message: String, canChoose: Boolean, onChoose: () -> Unit, onClose: () -> Unit) {
    ErrorLine(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Button(
        onClick = onChoose,
        enabled = canChoose,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text(stringResource(R.string.import_card_choose)) }
    SheetOutlinedButton(stringResource(R.string.import_card_close), onClick = onClose)
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ImportSheetPartsPreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ImportRunning("Importing…", onCancel = {})
                ImportFailed("Couldn't open that file. Try another one.", canChoose = true, onChoose = {}, onClose = {})
            }
        }
    }
}
