package com.tiffles.travelingtavern.ui.chat.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.ui.chat.ChatActions
import com.tiffles.travelingtavern.ui.components.CharacterAvatar
import com.tiffles.travelingtavern.ui.components.IconTile
import com.tiffles.travelingtavern.ui.components.SheetOptionRow
import com.tiffles.travelingtavern.ui.components.TileGrid
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * What Chat's ⋮ offers: [enabled] for what saves the chat (it waits for a reply); [chatShown] for reads of the
 * open chat; [memoryBooksOn]: Memories opens the chat's memories, else only its lorebook. [character]: null while it isn't known, so there is nothing to edit or set.
 */
data class ChatMenuState(
    val enabled: Boolean,
    val chatShown: Boolean,
    val memoryBooksOn: Boolean,
    val character: CharacterSummary? = null,
    val switches: CharacterSwitches = CharacterSwitches()
)

/** Whether something that can be on for one character is. */
enum class SwitchStatus { NotSetUp, Off, On }

/** The character's settings with a tile in the menu; null while SillyTavern hasn't said. */
data class CharacterSwitches(
    val realTime: SwitchStatus? = null,
    val autoVoice: SwitchStatus? = null,
    val autoPictures: SwitchStatus? = null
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
 * The menu's tiles. New chat waits while a reply is written, as it saves the chat, and so does Memories when it opens the
 * chat's lorebook. Edit character doesn't: only its Save waits. New chat has a line that says that a tap changes nothing yet.
 */
@Composable
private fun ChatMenuContent(state: ChatMenuState, actions: ChatActions, onNewChat: () -> Unit, closeThen: (() -> Unit) -> Unit) {
    fun tile(@DrawableRes icon: Int, @StringRes label: Int, enabled: Boolean, line: String = "", onClick: () -> Unit): @Composable (Modifier) -> Unit =
        { modifier -> IconTile(icon, stringResource(label), onClick, modifier, enabled, line = line) }

    SheetColumn(R.string.chat_menu_title) {
        TileGrid(
            columns = 3,
            tiles = listOf(
                tile(R.drawable.ic_add_comment, R.string.chat_new_title, state.enabled, stringResource(R.string.chat_new_line), onNewChat),
                tile(
                    R.drawable.ic_bookmark_outline,
                    R.string.memories_menu,
                    enabled = if (state.memoryBooksOn) state.chatShown else state.enabled,
                    line = stringResource(R.string.memories_menu_line)
                ) { closeThen(if (state.memoryBooksOn) actions.onOpenMemories else actions.onOpenLorebook) },
                tile(R.drawable.ic_format_size, R.string.chat_display_menu, state.chatShown) { closeThen(actions.onOpenChatDisplay) },
                tile(R.drawable.ic_edit, R.string.edit_character_menu, state.character != null) { closeThen(actions.onEditCharacter) }
            ),
            modifier = Modifier.padding(top = 8.dp)
        )
        state.character?.let { CharacterSettingsCard(it, state, actions, closeThen) }
    }
}

/**
 * What can be on for [character], each tile with whether it is. A tap opens the sheet with the switch and never flips it. Real
 * time waits while a reply is written, as it saves the character's card.
 */
@Composable
private fun CharacterSettingsCard(character: CharacterSummary, state: ChatMenuState, actions: ChatActions, closeThen: (() -> Unit) -> Unit) {
    val switches = state.switches
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CharacterAvatar(character.avatarUrl, character.name, size = 32.dp, initialStyle = MaterialTheme.typography.labelLarge)
                Text(
                    text = stringResource(R.string.character_menu, character.name),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
            }
            TileGrid(
                columns = 3,
                tiles = listOf(
                    { SwitchTile(R.drawable.ic_schedule, R.string.real_time_menu, switches.realTime, state.enabled, { closeThen(actions.onOpenRealTime) }, it) },
                    {
                        val enabled = state.chatShown && switches.autoVoice != null
                        SwitchTile(R.drawable.ic_mic, R.string.auto_voice_title, switches.autoVoice, enabled, { closeThen(actions.onOpenAutoVoice) }, it)
                    },
                    {
                        val enabled = state.chatShown && switches.autoPictures != null
                        SwitchTile(R.drawable.ic_image, R.string.auto_pictures_title, switches.autoPictures, enabled, { closeThen(actions.onOpenAutoPictures) }, it)
                    }
                )
            )
        }
    }
}

@Composable
private fun SwitchTile(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    status: SwitchStatus?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val line = when (status) {
        null -> ""
        SwitchStatus.NotSetUp -> stringResource(R.string.character_switch_not_set_up)
        SwitchStatus.Off -> stringResource(R.string.character_switch_off)
        SwitchStatus.On -> stringResource(R.string.character_switch_on)
    }
    IconTile(icon, stringResource(label), onClick, modifier, enabled, isOn = status == SwitchStatus.On, line = line)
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

private val previewState = ChatMenuState(
    enabled = true,
    chatShown = true,
    memoryBooksOn = true,
    character = CharacterSummary("Ivy.png", "Ivy", "", "", null),
    switches = CharacterSwitches(SwitchStatus.On, SwitchStatus.Off, SwitchStatus.NotSetUp)
)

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
