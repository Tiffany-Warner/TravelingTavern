package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterError
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The tokens sent with every message, the inline error (if any) and the screen's one filled button. */
@Composable
fun SaveBar(uiState: CreateCharacterUiState, onSave: () -> Unit, onInfo: (CharacterInfo) -> Unit) {
    FormBottomBar {
        AlwaysSentLine(tokens = uiState.alwaysSentTokens, onInfo = onInfo)
        uiState.error?.let { ErrorLine(stringResource(it.text(uiState.isEditing))) }
        Button(onClick = onSave, enabled = uiState.canSave, modifier = Modifier.fillMaxWidth()) {
            if (uiState.isSaving) SavingSpinner() else Text(stringResource(R.string.create_character_save))
        }
    }
}

/**
 * The bar at the bottom of the form and its lists, riding above the keyboard. On a short screen
 * (landscape) there is no room for both it and the text being typed, so it steps aside while the
 * keyboard is open.
 */
@Composable
fun FormBottomBar(content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().imePadding()) {
        if (isShortScreen() && isKeyboardOpen()) return@Column
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/** A red line saying what went wrong, with [below] it more about that. */
@Composable
fun ErrorLine(text: String, modifier: Modifier = Modifier, below: @Composable ColumnScope.() -> Unit = {}) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Outlined.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            below()
        }
    }
}

@Composable
private fun isShortScreen(): Boolean = LocalConfiguration.current.screenHeightDp < SHORT_SCREEN_DP

@Composable
private fun isKeyboardOpen(): Boolean {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    return remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }.value
}

/**
 * While [tokens] is null (still counting, or no count) the number is blank but keeps the room of the
 * last one, so the label doesn't wrap differently and the bar doesn't jump while typing.
 */
@Composable
private fun AlwaysSentLine(tokens: Int?, onInfo: (CharacterInfo) -> Unit) {
    val lastTokens = remember { mutableIntStateOf(0) }
    SideEffect { if (tokens != null) lastTokens.intValue = tokens }
    val shown = tokens ?: lastTokens.intValue
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.character_always_sent),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false)
            )
            CharacterInfoIcon(CharacterInfo.AlwaysSent, onInfo)
        }
        Text(
            pluralStringResource(R.plurals.entry_tokens, shown, shown),
            style = MaterialTheme.typography.titleSmall,
            modifier = if (tokens == null) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier
        )
    }
}

@Composable
private fun SavingSpinner() {
    val saving = stringResource(R.string.create_character_saving)
    Box(Modifier.semantics { contentDescription = saving }) {
        CircularProgressIndicator(modifier = Modifier.size(PROGRESS_SIZE), strokeWidth = 2.dp)
    }
}

private fun CreateCharacterError.text(isEditing: Boolean): Int = when (this) {
    CreateCharacterError.Failed -> if (isEditing) R.string.edit_character_failed else R.string.create_character_failed
    CreateCharacterError.MaybeSaved -> R.string.create_character_maybe_saved
    CreateCharacterError.GreetingsNotSaved -> R.string.character_greetings_not_saved
}

/** Below this height (Android's "compact" height) a keyboard leaves room for a line or two. */
private const val SHORT_SCREEN_DP = 480

private val PROGRESS_SIZE = 20.dp

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SaveBarPreview() {
    TravelingTavernTheme {
        Surface { SaveBar(uiState = CreateCharacterUiState(form = CharacterCard(name = "")), onSave = {}, onInfo = {}) }
    }
}
