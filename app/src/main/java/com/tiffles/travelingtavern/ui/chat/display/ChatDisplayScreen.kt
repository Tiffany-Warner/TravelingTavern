package com.tiffles.travelingtavern.ui.chat.display

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.model.memorybooks.DisplaySwitch
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.ui.chat.display.components.FontSizeSection
import com.tiffles.travelingtavern.ui.chat.display.components.MemoryBooksSection
import com.tiffles.travelingtavern.ui.chat.display.components.VisualNovelSection
import com.tiffles.travelingtavern.ui.chat.display.components.VisualNovelSectionActions
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Chat → ⋮ → Chat display. Full-screen, always opened over Chat, which stays as it is below. */
@Composable
fun ChatDisplayScreen(onBack: () -> Unit, onOpenExpressions: (characterId: String) -> Unit, viewModel: ChatDisplayViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Also on the way back from the character's pictures.
    LifecycleResumeEffect(viewModel) {
        viewModel.countExpressions()
        onPauseOrDispose {}
    }
    ChatDisplayContent(
        uiState = uiState,
        onBack = onBack,
        onTextSize = viewModel::setTextSize,
        onSet = viewModel::set,
        visualNovel = VisualNovelSectionActions(
            onTurn = viewModel::turnVisualNovel,
            onMessages = viewModel::chooseMessages,
            onRoom = viewModel::chooseRoom,
            onOpenExpressions = { onOpenExpressions(viewModel.characterId) }
        )
    )
}

/** The page's parts, one below the other: visual novel mode, the font size, and with Memory Books on its switches. */
@Composable
fun ChatDisplayContent(
    uiState: ChatDisplayUiState,
    onBack: () -> Unit,
    onTextSize: (MessageTextSize) -> Unit,
    onSet: (DisplaySwitch, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    visualNovel: VisualNovelSectionActions = VisualNovelSectionActions()
) {
    VoicePage(title = stringResource(R.string.chat_display_title), onBack = onBack, modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            VisualNovelSection(uiState.visualNovel, uiState.characterName, uiState.expressions, visualNovel, uiState.sample)
            FontSizeSection(selected = uiState.textSize, onPick = onTextSize)
            uiState.memoryBooks?.let { MemoryBooksSection(state = it, onSet = onSet) }
        }
    }
}

@Preview(name = "Chat display · light", showBackground = true)
@Preview(name = "Chat display · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatDisplayPreview() = TravelingTavernTheme {
    ChatDisplayContent(
        uiState = ChatDisplayUiState(
            visualNovel = VisualNovelSettings(isOn = true),
            characterName = "Ivy",
            expressions = ExpressionCount.Added(12),
            textSize = MessageTextSize.Standard,
            memoryBooks = MemoryBooksDisplayState(display = MemoryBooksDisplay(line = true, jumpButton = false, clipButton = true), waiting = DisplaySwitch.Line)
        ),
        onBack = {},
        onTextSize = {},
        onSet = { _, _ -> }
    )
}

@Preview(name = "Chat display · without Memory Books", showBackground = true)
@Composable
private fun ChatDisplayWithoutMemoryBooksPreview() = TravelingTavernTheme {
    ChatDisplayContent(ChatDisplayUiState(textSize = MessageTextSize.ExtraLarge), onBack = {}, onTextSize = {}, onSet = { _, _ -> })
}
