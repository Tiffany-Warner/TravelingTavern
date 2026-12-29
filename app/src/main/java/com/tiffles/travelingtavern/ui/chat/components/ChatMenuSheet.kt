package com.tiffles.travelingtavern.ui.chat.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.ChatActions
import com.tiffles.travelingtavern.ui.components.IconTile
import com.tiffles.travelingtavern.ui.components.SheetOptionRow
import com.tiffles.travelingtavern.ui.components.TileGrid
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * What Chat's ⋮ offers: [enabled] for what saves the chat (it waits for a reply); [chatShown] for reads of the
 * open chat; [canEdit] once the character is known; [memoryBooksOn] adds Memories; [realTimeOn]: null while that isn't known.
 */
data class ChatMenuState(
    val enabled: Boolean,
    val chatShown: Boolean,
    val canEdit: Boolean,
    val memoryBooksOn: Boolean,
    val realTimeOn: Boolean? = null
)

/** What Chat's ⋮ opens. New chat shows its choices in the same sheet; any other tap closes it first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatMenuSheet(state: ChatMenuState, actions: ChatActions, onDismiss: () -> Unit) {
    var showsNewChat by rememberSaveable { mutableStateOf(false) }
    val closeThen = { action: () -> Unit ->
        onDismiss()
        action()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        if (showsNewChat) NewChatContent(state, actions, closeThen) else ChatMenuContent(state, actions, onNewChat = { showsNewChat = true }, closeThen)
    }
}

/**
 * The menu's tiles. New chat, Lorebook and Real time wait while a reply is written, as they save the chat. Edit character
 * doesn't: only its Save waits. New chat and Real time have a line that says that a tap changes nothing yet, and what is set.
 */
@Composable
private fun ChatMenuContent(state: ChatMenuState, actions: ChatActions, onNewChat: () -> Unit, closeThen: (() -> Unit) -> Unit) {
    fun tile(@DrawableRes icon: Int, @StringRes label: Int, enabled: Boolean, line: String = "", onClick: () -> Unit): @Composable (Modifier) -> Unit =
        { modifier -> IconTile(icon, stringResource(label), onClick, modifier, enabled, line = line) }

    SheetColumn(R.string.chat_menu_title) {
        TileGrid(
            columns = 3,
            tiles = listOfNotNull(
                tile(R.drawable.ic_add_comment, R.string.chat_new_title, state.enabled, stringResource(R.string.chat_new_line), onNewChat),
                if (state.memoryBooksOn) {
                    tile(R.drawable.ic_bookmark_outline, R.string.memories_menu, state.chatShown) { closeThen(actions.onOpenMemories) }
                } else {
                    null
                },
                tile(R.drawable.ic_book_outline, R.string.chat_lorebook_menu, state.enabled) { closeThen(actions.onOpenLorebook) },
                tile(R.drawable.ic_schedule, R.string.real_time_menu, state.enabled, realTimeLine(state.realTimeOn)) { closeThen(actions.onOpenRealTime) },
                tile(R.drawable.ic_format_size, R.string.chat_display_menu, state.chatShown) { closeThen(actions.onOpenChatDisplay) },
                tile(R.drawable.ic_edit, R.string.edit_character_menu, state.canEdit) { closeThen(actions.onEditCharacter) }
            ),
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun realTimeLine(isOn: Boolean?): String = when (isOn) {
    null -> ""
    true -> stringResource(R.string.real_time_menu_on)
    false -> stringResource(R.string.real_time_menu_off)
}

/** The three ways to a new chat. Only Delete and restart loses anything, and it asks first. */
@Composable
private fun NewChatContent(state: ChatMenuState, actions: ChatActions, closeThen: (() -> Unit) -> Unit) {
    SheetColumn(R.string.chat_new_title) {
        SheetOptionRow(
            iconRes = R.drawable.ic_add_comment,
            label = stringResource(R.string.chat_start_fresh),
            color = MaterialTheme.colorScheme.onSurface,
            enabled = state.enabled,
            onClick = { closeThen(actions.onStartNewChat) },
            detail = stringResource(R.string.chat_start_fresh_detail)
        )
        SheetOptionRow(
            iconRes = R.drawable.ic_call_split,
            label = stringResource(R.string.continue_chat_title),
            color = MaterialTheme.colorScheme.onSurface,
            enabled = state.enabled,
            onClick = { closeThen(actions.onContinueInNewChat) },
            detail = stringResource(if (state.memoryBooksOn) R.string.chat_continue_detail else R.string.chat_continue_detail_no_memories)
        )
        SheetOptionRow(
            iconRes = R.drawable.ic_delete,
            label = stringResource(R.string.chat_restart),
            color = MaterialTheme.colorScheme.error,
            enabled = state.enabled,
            onClick = { closeThen(actions.onRestartChat) },
            detail = stringResource(R.string.chat_restart_detail)
        )
    }
}

@Composable
private fun SheetColumn(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
        content()
    }
}

private val previewState = ChatMenuState(enabled = true, chatShown = true, canEdit = true, memoryBooksOn = true, realTimeOn = false)

@Preview(name = "Menu · light", showBackground = true)
@Preview(name = "Menu · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatMenuPreview() = TravelingTavernTheme { Surface { ChatMenuContent(previewState, ChatActions(), onNewChat = {}, closeThen = {}) } }

@Preview(name = "Menu · while a reply is written, no Memory Books", showBackground = true)
@Composable
private fun ChatMenuWaitingPreview() =
    TravelingTavernTheme { Surface { ChatMenuContent(previewState.copy(enabled = false, memoryBooksOn = false), ChatActions(), onNewChat = {}, closeThen = {}) } }

@Preview(name = "New chat · light", showBackground = true)
@Preview(name = "New chat · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NewChatPreview() = TravelingTavernTheme { Surface { NewChatContent(previewState, ChatActions(), closeThen = {}) } }
