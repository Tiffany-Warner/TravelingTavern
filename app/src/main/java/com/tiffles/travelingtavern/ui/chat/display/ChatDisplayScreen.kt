package com.tiffles.travelingtavern.ui.chat.display

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.tiffles.travelingtavern.ui.chat.display.background.ChatBackgroundHost
import com.tiffles.travelingtavern.ui.chat.display.background.ChatBackgroundSection
import com.tiffles.travelingtavern.ui.chat.display.background.ChatBackgroundViewModel
import com.tiffles.travelingtavern.ui.chat.display.components.FontSizeSection
import com.tiffles.travelingtavern.ui.chat.display.components.LookPage
import com.tiffles.travelingtavern.ui.chat.display.components.MemoryBooksSection
import com.tiffles.travelingtavern.ui.chat.display.components.VisualNovelSection
import com.tiffles.travelingtavern.ui.chat.display.components.VisualNovelSectionActions
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Chat → ⋮ → Chat display. Full-screen, always opened over Chat, which stays as it is below. */
@Composable
fun ChatDisplayScreen(
    onBack: () -> Unit,
    onOpenExpressions: (characterId: String) -> Unit,
    viewModel: ChatDisplayViewModel = hiltViewModel(),
    backgroundViewModel: ChatBackgroundViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Also on the way back from the character's pictures.
    LifecycleResumeEffect(viewModel) {
        viewModel.countExpressions()
        onPauseOrDispose {}
    }
    var showsLook by rememberSaveable { mutableStateOf(false) }
    // Kept here, so that the way back from the look is to the same place.
    val scroll = rememberScrollState()
    if (showsLook) {
        BackHandler { showsLook = false }
        LookPage(uiState.visualNovel, uiState.sample, onBack = { showsLook = false }, onMessages = viewModel::chooseMessages, onRoom = viewModel::chooseRoom)
    } else {
        ChatDisplayContent(
            uiState = uiState,
            onBack = onBack,
            onTextSize = viewModel::setTextSize,
            onSet = viewModel::set,
            visualNovel = VisualNovelSectionActions(
                onTurn = viewModel::turnVisualNovel,
                onOpenLook = { showsLook = true },
                onOpenExpressions = { onOpenExpressions(viewModel.characterId) }
            ),
            scroll = scroll,
            background = { ChatBackgroundHost(backgroundViewModel) }
        )
    }
}

/** The page's parts, each on its own card: the text size, the chat's [background], visual novel mode, and with Memory Books on its switches. */
@Composable
fun ChatDisplayContent(
    uiState: ChatDisplayUiState,
    onBack: () -> Unit,
    onTextSize: (MessageTextSize) -> Unit,
    onSet: (DisplaySwitch, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    visualNovel: VisualNovelSectionActions = VisualNovelSectionActions(),
    scroll: ScrollState = rememberScrollState(),
    background: @Composable () -> Unit = {}
) {
    VoicePage(title = stringResource(R.string.chat_display_title), onBack = onBack, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FontSizeSection(selected = uiState.textSize, onPick = onTextSize)
            background()
            VisualNovelSection(uiState.visualNovel, uiState.characterName, uiState.expressions, visualNovel)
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
        onSet = { _, _ -> },
        background = { ChatBackgroundSection("Ivy", pictureUri = null, onOpen = {}) }
    )
}

@Preview(name = "Chat display · without Memory Books", showBackground = true)
@Composable
private fun ChatDisplayWithoutMemoryBooksPreview() = TravelingTavernTheme {
    ChatDisplayContent(ChatDisplayUiState(textSize = MessageTextSize.ExtraLarge), onBack = {}, onTextSize = {}, onSet = { _, _ -> })
}
