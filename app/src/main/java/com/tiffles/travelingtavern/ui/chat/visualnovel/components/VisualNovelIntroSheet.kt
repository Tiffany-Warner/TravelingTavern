package com.tiffles.travelingtavern.ui.chat.visualnovel.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** What visual novel mode is, over the chat it was turned on in. [onAction]: Add pictures, or Choose a picture without a portrait. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisualNovelIntroSheet(name: String, hasPortrait: Boolean, onAction: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        VisualNovelIntroContent(name, hasPortrait, onAction, onDismiss)
    }
}

/** What [VisualNovelIntroSheet] holds. */
@Composable
fun VisualNovelIntroContent(name: String, hasPortrait: Boolean, onAction: () -> Unit, onDismiss: () -> Unit) {
    val lines = if (hasPortrait) {
        listOf(stringResource(R.string.visual_novel_intro_what, name), stringResource(R.string.visual_novel_intro_pictures, name))
    } else {
        listOf(stringResource(R.string.visual_novel_intro_no_portrait, name), stringResource(R.string.visual_novel_intro_turn_off))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.visual_novel_intro_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = onAction, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(if (hasPortrait) R.string.visual_novel_add_pictures else R.string.visual_novel_choose_picture))
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.visual_novel_not_now))
            }
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VisualNovelIntroPreview() = TravelingTavernTheme {
    Surface { VisualNovelIntroContent("Ivy", hasPortrait = true, onAction = {}, onDismiss = {}) }
}

@Preview(name = "Without a portrait", showBackground = true)
@Composable
private fun VisualNovelIntroNoPortraitPreview() = TravelingTavernTheme {
    Surface { VisualNovelIntroContent("Ivy", hasPortrait = false, onAction = {}, onDismiss = {}) }
}
