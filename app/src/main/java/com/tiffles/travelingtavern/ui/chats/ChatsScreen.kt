package com.tiffles.travelingtavern.ui.chats

import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.chats.ChatLabel
import com.tiffles.travelingtavern.domain.model.chats.RecentChat
import com.tiffles.travelingtavern.ui.chats.components.ChatLabelLine
import com.tiffles.travelingtavern.ui.chats.components.ChatOptionsSheet
import com.tiffles.travelingtavern.ui.components.CharacterAvatar
import com.tiffles.travelingtavern.ui.components.dialogs.ChatLorebookChoice
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteChatDialog
import com.tiffles.travelingtavern.ui.components.dialogs.NameDialog
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.label
import com.tiffles.travelingtavern.ui.components.relativeTime
import com.tiffles.travelingtavern.ui.memorybooks.jobs.MemoryJobsAction
import com.tiffles.travelingtavern.ui.navigation.OnTabReselected
import com.tiffles.travelingtavern.ui.navigation.TopLevelTab
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

@Composable
fun ChatsScreen(
    onOpenChat: (characterId: String, chatFile: String?) -> Unit,
    onBrowseCharacters: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChatsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val optionsState by viewModel.optionsState.collectAsStateWithLifecycle()
    val lorebookChoice by viewModel.lorebookChoice.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val now by rememberNow()

    OnTabReselected(TopLevelTab.CHATS) { listState.animateScrollToItem(0) }
    ChatsEventSnackbars(viewModel = viewModel, snackbarHostState = snackbarHostState)

    ChatsContent(
        uiState = uiState,
        isRefreshing = isRefreshing,
        now = now,
        onRefresh = viewModel::refresh,
        onChatClick = onOpenChat,
        onBrowseCharacters = onBrowseCharacters,
        onRetry = viewModel::retry,
        onOpenServerSettings = onOpenServerSettings,
        onOpenFullSillyTavern = onOpenFullSillyTavern,
        modifier = modifier,
        listState = listState,
        options = optionsState,
        onChatLongPress = viewModel::onChatLongPress,
        onShowHiddenChats = viewModel::onShowHiddenChats,
        snackbarHostState = snackbarHostState,
        topBarAction = { MemoryJobsAction(onOpenChat = onOpenChat, onOpenFullSillyTavern = onOpenFullSillyTavern) }
    )
    ChatsDialogs(
        state = optionsState,
        now = now,
        onRename = viewModel::onRename,
        onNameChange = viewModel::onNameChange,
        onSaveName = viewModel::onSaveName,
        onDismissRename = viewModel::onDismissRename,
        onHide = viewModel::onHide,
        onDelete = viewModel::onDelete,
        onDismissOptions = viewModel::onDismissOptions,
        onConfirmDelete = viewModel::onConfirmDelete,
        onDismissDelete = viewModel::onDismissDelete,
        lorebook = lorebookChoice,
        onDeleteLorebookChange = viewModel::onDeleteLorebookChange
    )
}

/** The current time, updated every minute so "5m" becomes "6m" without a refresh. */
@Composable
private fun rememberNow() = produceState(initialValue = Instant.now()) {
    while (true) {
        delay(1.minutes)
        value = Instant.now()
    }
}

/** Shows the ViewModel's one-shot events as snackbars; Undo on "Chat hidden" shows the chat again. */
@Composable
private fun ChatsEventSnackbars(viewModel: ChatsViewModel, snackbarHostState: SnackbarHostState) {
    val resources = LocalResources.current
    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.events.collect { event ->
            when (event) {
                is ChatsEvent.ChatHidden -> {
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.chats_hidden),
                        actionLabel = resources.getString(R.string.chats_undo),
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.onUndoHide(event.chat)
                }
                ChatsEvent.ChatLoading -> snackbarHostState.showSnackbar(resources.getString(R.string.chat_loading))
                is ChatsEvent.LorebookLeft ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_delete_lorebook_left, event.name))
                is ChatsEvent.DeleteFailed -> snackbarHostState.showSnackbar(
                    resources.getString(if (event.busy) R.string.delete_character_busy else R.string.chats_delete_failed)
                )
            }
        }
    }
}

/** The long press options sheet, the Rename dialog and the delete confirmation, whichever [state] has open. */
@Composable
fun ChatsDialogs(
    state: ChatOptionsState,
    now: Instant,
    onRename: () -> Unit,
    onNameChange: (String) -> Unit,
    onSaveName: () -> Unit,
    onDismissRename: () -> Unit,
    onHide: () -> Unit,
    onDelete: () -> Unit,
    onDismissOptions: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    lorebook: ChatLorebookChoice = ChatLorebookChoice(),
    onDeleteLorebookChange: (Boolean) -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault()
) {
    state.optionsFor?.let { chat ->
        ChatOptionsSheet(
            chat = chat,
            now = now,
            zone = zone,
            canDelete = state.canDelete,
            onRename = onRename,
            onHide = onHide,
            onDelete = onDelete,
            onDismiss = onDismissOptions
        )
    }
    state.renaming?.let { renaming ->
        NameDialog(
            title = stringResource(R.string.chats_rename_title),
            name = renaming.name,
            confirmLabel = stringResource(R.string.chats_rename_save),
            canConfirm = true,
            onNameChange = onNameChange,
            onConfirm = onSaveName,
            onDismiss = onDismissRename,
            error = stringResource(R.string.chats_rename_hint),
            isQuietError = true
        )
    }
    if (state.confirmDeleteFor != null) {
        ConfirmDeleteChatDialog(
            title = stringResource(R.string.chats_delete_title),
            message = stringResource(R.string.chats_delete_message),
            confirmLabel = stringResource(R.string.chats_option_delete),
            isWorking = state.isDeleting,
            onConfirm = onConfirmDelete,
            onDismiss = onDismissDelete,
            lorebook = lorebook,
            onDeleteLorebookChange = onDeleteLorebookChange
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsContent(
    uiState: ChatsUiState,
    isRefreshing: Boolean,
    now: Instant,
    onRefresh: () -> Unit,
    onChatClick: (characterId: String, chatFile: String?) -> Unit,
    onBrowseCharacters: () -> Unit,
    onRetry: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    zone: ZoneId = ZoneId.systemDefault(),
    options: ChatOptionsState = ChatOptionsState(),
    onChatLongPress: (RecentChat) -> Unit = {},
    onShowHiddenChats: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    topBarAction: @Composable () -> Unit = {}
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_chats)) },
                actions = {
                    topBarAction()
                    if (options.hasHiddenChats) ChatsMenu(onShowHiddenChats = onShowHiddenChats)
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                ChatsUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                is ChatsUiState.Error -> ConnectionBanner(
                    error = uiState.error,
                    onRetry = onRetry,
                    onOpenServerSettings = onOpenServerSettings,
                    onOpenFullSillyTavern = onOpenFullSillyTavern,
                    modifier = Modifier.padding(16.dp)
                )
                ChatsUiState.Empty -> EmptyState(
                    message = stringResource(R.string.chats_empty),
                    actionLabel = stringResource(R.string.chats_browse_characters),
                    onAction = onBrowseCharacters
                )
                is ChatsUiState.Success -> PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh) {
                    ChatList(
                        chats = uiState.chats,
                        now = now,
                        zone = zone,
                        onChatClick = onChatClick,
                        onChatLongPress = onChatLongPress,
                        listState = listState
                    )
                }
            }
        }
    }
}

/** ⋮ in the top bar, shown only while a chat is hidden. */
@Composable
private fun ChatsMenu(onShowHiddenChats: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.chats_more))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chats_show_hidden)) },
                onClick = {
                    expanded = false
                    onShowHiddenChats()
                }
            )
        }
    }
}

@Composable
private fun ChatList(
    chats: List<RecentChat>,
    now: Instant,
    zone: ZoneId,
    onChatClick: (characterId: String, chatFile: String?) -> Unit,
    onChatLongPress: (RecentChat) -> Unit,
    listState: LazyListState
) {
    chats.firstOrNull()?.let { StayAtTop(firstKey = it.rowKey(0), listState = listState) }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        itemsIndexed(chats, key = { index, chat -> chat.rowKey(index) }) { _, chat ->
            ChatRow(
                chat = chat,
                now = now,
                zone = zone,
                onClick = { onChatClick(chat.character.id, chat.chatFile) },
                onLongClick = { onChatLongPress(chat) }
            )
        }
    }
}

/** A character can have several chats, so the key is the pair (the position if the file is unknown). */
private fun RecentChat.rowKey(index: Int): String = character.id + "/" + (chatFile ?: "#$index")

/**
 * A new chat, or one with a new message, comes in as the first row ([firstKey]): a list that is at its top
 * shows it, where the list would keep the old first row in place and leave the new one hidden above it.
 */
@Composable
private fun StayAtTop(firstKey: String, listState: LazyListState) {
    SideEffect {
        val shown = listState.layoutInfo.visibleItemsInfo.firstOrNull() ?: return@SideEffect
        if (shown.index == 0 && shown.key != firstKey) listState.requestScrollToItem(0)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(chat: RecentChat, now: Instant, zone: ZoneId, onClick: () -> Unit, onLongClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = stringResource(R.string.chats_options_label),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
            .heightIn(min = 72.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CharacterAvatar(imageUrl = chat.character.avatarUrl, name = chat.character.name)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = chat.character.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            chat.label?.let { ChatLabelLine(label = it, now = now, zone = zone) }
            val preview = remember(chat.lastMessage) { chat.lastMessage?.toPreviewLine() }
            if (!preview.isNullOrEmpty()) {
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        chat.lastMessageAt?.let { at ->
            Text(
                text = relativeTime(at, now, zone).label(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** One line of plain text: roleplay emphasis markers dropped, line breaks folded. */
private fun String.toPreviewLine(): String = replace("*", "").replace(WHITESPACE, " ").trim()

private val WHITESPACE = Regex("\\s+")

private val previewNow: Instant = Instant.parse("2026-11-17T18:00:00Z")

private val previewChats = listOf(
    RecentChat(
        character = CharacterSummary("Seraphina.png", "Seraphina", "", "", null),
        lastMessage = "*She smiles softly.* Welcome back. How was your day?",
        lastMessageAt = previewNow.minusSeconds(300),
        label = ChatLabel(name = "Beach trip", startedAt = LocalDateTime.parse("2026-11-17T09:00:00"))
    ),
    RecentChat(
        character = CharacterSummary("Bob.png", "Bob", "", "", null),
        lastMessage = "\"Test? Haha, did my messages not go through or something?\"",
        lastMessageAt = previewNow.minus(Duration.ofHours(26))
    ),
    RecentChat(
        character = CharacterSummary("Oliver.png", "Oliver", "", "", null),
        lastMessage = null,
        lastMessageAt = previewNow.minus(Duration.ofDays(20))
    )
)

@Preview(name = "Chats · light", showBackground = true)
@Preview(name = "Chats · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatsContentSuccessPreview() {
    TravelingTavernTheme {
        ChatsContent(
            uiState = ChatsUiState.Success(previewChats), isRefreshing = false, now = previewNow,
            onRefresh = {}, onChatClick = { _, _ -> }, onBrowseCharacters = {}, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {},
            zone = ZoneId.of("UTC"), options = ChatOptionsState(hasHiddenChats = true)
        )
    }
}

@Preview(name = "Empty", showBackground = true)
@Composable
private fun ChatsContentEmptyPreview() {
    TravelingTavernTheme {
        ChatsContent(
            uiState = ChatsUiState.Empty, isRefreshing = false, now = previewNow,
            onRefresh = {}, onChatClick = { _, _ -> }, onBrowseCharacters = {}, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {}
        )
    }
}

@Preview(name = "Unreachable", showBackground = true)
@Composable
private fun ChatsContentErrorPreview() {
    TravelingTavernTheme {
        ChatsContent(
            uiState = ChatsUiState.Error(PageError.Unreachable), isRefreshing = false, now = previewNow,
            onRefresh = {}, onChatClick = { _, _ -> }, onBrowseCharacters = {}, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {}
        )
    }
}

@Preview(name = "Loading", showBackground = true)
@Composable
private fun ChatsContentLoadingPreview() {
    TravelingTavernTheme {
        ChatsContent(
            uiState = ChatsUiState.Loading, isRefreshing = false, now = previewNow,
            onRefresh = {}, onChatClick = { _, _ -> }, onBrowseCharacters = {}, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {}
        )
    }
}
