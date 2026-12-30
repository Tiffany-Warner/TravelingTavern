package com.tiffles.travelingtavern.ui.characters.expressions.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.expressions.EmotionPreparation
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** How far SillyTavern is with telling emotions apart; what went wrong comes with Try again. */
@Composable
fun EmotionPreparationCard(preparation: EmotionPreparation, onTryAgain: () -> Unit, modifier: Modifier = Modifier) {
    val hasButton = preparation != EmotionPreparation.Running
    QuietCard(hasButton, modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        when (preparation) {
            EmotionPreparation.Running -> {
                Text(stringResource(R.string.expressions_emotions_running), style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Detail(stringResource(R.string.expressions_emotions_running_how))
            }
            EmotionPreparation.Failed -> {
                Text(stringResource(R.string.expressions_emotions_failed), style = MaterialTheme.typography.titleMedium)
                Detail(stringResource(R.string.expressions_emotions_failed_how))
            }
            EmotionPreparation.NoAnswer ->
                Text(stringResource(R.string.expressions_emotions_no_answer), style = MaterialTheme.typography.bodyLarge)
        }
        if (hasButton) {
            CardButton(stringResource(R.string.expressions_emotions_again), onTryAgain)
        }
    }
}

/** SillyTavern itself asks the chat's AI for emotions, which the app doesn't need. */
@Composable
fun AsksAiCard(onOpenFullSillyTavern: () -> Unit, modifier: Modifier = Modifier) {
    QuietCard(hasButton = true, modifier) {
        Detail(stringResource(R.string.expressions_asks_ai))
        CardButton(stringResource(R.string.settings_open_full), onOpenFullSillyTavern)
    }
}

@Composable
private fun QuietCard(hasButton: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            // A button brings its own space with it.
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = if (hasButton) 4.dp else 16.dp),
            content = content
        )
    }
}

/** In line with the card's text. */
@Composable
private fun CardButton(text: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, contentPadding = PaddingValues(0.dp)) { Text(text) }

@Composable
private fun Detail(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EmotionCardsPreview() {
    TravelingTavernTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
            EmotionPreparation.entries.forEach { EmotionPreparationCard(it, onTryAgain = {}) }
            AsksAiCard(onOpenFullSillyTavern = {})
        }
    }
}
