package com.tiffles.travelingtavern.ui.chat.continuechat

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.chat.ChatLorebookViewModel
import com.tiffles.travelingtavern.ui.chat.ChatMemoryReviewViewModel
import com.tiffles.travelingtavern.ui.chat.components.ChatLorebookSheet
import com.tiffles.travelingtavern.ui.chat.continuechat.components.GreetingSheet
import com.tiffles.travelingtavern.ui.chat.continuechat.components.MemoriesToBringCard
import com.tiffles.travelingtavern.ui.chat.continuechat.components.StartChatBar
import com.tiffles.travelingtavern.ui.chat.continuechat.components.WithoutNewMemoryDialog
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.TextWithInfo
import com.tiffles.travelingtavern.ui.components.boldStart
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.components.outlinedButtonColors
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionHost
import com.tiffles.travelingtavern.ui.memorybooks.review.MemoryReviewEffect
import com.tiffles.travelingtavern.ui.memorybooks.review.MemoryReviewEndNotice
import com.tiffles.travelingtavern.ui.memorybooks.review.ReviewMemoryEnd
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The screen's taps, grouped so previews and tests stay readable. */
data class ContinueChatActions(
    val onBack: () -> Unit = {},
    val onTextChange: (String) -> Unit = {},
    val onPickGreeting: (String) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMakeMemory: () -> Unit = {},
    val onReview: () -> Unit = {},
    val onChooseLorebook: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {},
    val onStart: () -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onCancelQuestion: () -> Unit = {}
)

/**
 * Continue in a new chat, over Chat. [onStarted]: the page has the new chat open; [onOpenChat]: it is saved,
 * but Chat still has to open it. A memory preview for this chat opens Review memory here, as it does over Chat,
 * and Choose a lorebook opens Chat's lorebook sheet. A SillyTavern pop-up is answered in full SillyTavern, over
 * this screen, so what is written stays.
 */
@Composable
fun ContinueChatScreen(
    onBack: () -> Unit,
    onStarted: () -> Unit,
    onOpenChat: (characterId: String, chatFile: String) -> Unit,
    onOpenReview: (PendingReview) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onMakeSummary: (characterId: String, chatFile: String, kind: SummaryKind?) -> Unit,
    reviewEnd: ReviewMemoryEnd?,
    onReviewEndShown: () -> Unit,
    viewModel: ContinueChatViewModel = hiltViewModel(),
    lorebookViewModel: ChatLorebookViewModel = hiltViewModel(),
    memoryReviewViewModel: ChatMemoryReviewViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val leave by rememberUpdatedState(onBack)
    val started by rememberUpdatedState(onStarted)
    val openChat by rememberUpdatedState(onOpenChat)
    val openReview by rememberUpdatedState(onOpenReview)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ContinueChatEvent.Leave -> leave()
                ContinueChatEvent.Started -> started()
                is ContinueChatEvent.OpenChat -> openChat(viewModel.characterId, event.chatFile)
                is ContinueChatEvent.OpenReview -> openReview(event.review)
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onShown() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onHidden() }
    // Nothing opens over a start: it ends with another chat.
    LaunchedEffect(memoryReviewViewModel, uiState.isStarting) { memoryReviewViewModel.onChatShown(!uiState.isStarting) }
    val snackbar = remember { SnackbarHostState() }
    MemoryReviewEffect(memoryReviewViewModel, onOpenReview)
    MemoryReviewEndNotice(reviewEnd, snackbar, onReviewEndShown)
    MemoryQuestionHost(isShown = !uiState.isStarting, snackbar, onChooseMessages = null, onMakeSummary = onMakeSummary)
    BackHandler(onBack = viewModel::onBack)
    ContinueChatContent(
        uiState = uiState,
        actions = ContinueChatActions(
            onBack = viewModel::onBack,
            onTextChange = viewModel::onTextChange,
            onPickGreeting = viewModel::onPickGreeting,
            onRetry = viewModel::readMemories,
            onMakeMemory = viewModel::makeMemoryFirst,
            onReview = viewModel::openReview,
            onChooseLorebook = { lorebookViewModel.open(viewModel.chatFile) },
            onOpenFullSillyTavern = onOpenFullSillyTavern,
            onStart = viewModel::onStart,
            onConfirm = viewModel::onConfirm,
            onCancelQuestion = viewModel::onCancelQuestion
        ),
        snackbar = snackbar
    )
    LorebookSheet(lorebookViewModel, onSettled = viewModel::refreshMemories)
}

/** Chat's lorebook sheet. [onSettled]: it was closed, and what it saved is saved. */
@Composable
private fun LorebookSheet(viewModel: ChatLorebookViewModel, onSettled: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (!state.isOpen) return
    ChatLorebookSheet(
        state = state,
        onPick = viewModel::pick,
        onRemove = viewModel::requestRemove,
        onConfirm = viewModel::confirm,
        onCancelConfirm = viewModel::cancelConfirm,
        onDismiss = { viewModel.dismiss(onSettled) }
    )
}

private enum class OpenSheet { Info, Greetings }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContinueChatContent(
    uiState: ContinueChatUiState,
    actions: ContinueChatActions,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    var sheet by rememberSaveable { mutableStateOf<OpenSheet?>(null) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { ContinueChatTitle(uiState.name) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        },
        bottomBar = { StartChatBar(uiState, onStart = actions.onStart) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Column(
            modifier = Modifier.padding(innerPadding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            TextWithInfo(
                text = if (uiState.bringsMemories) stringResource(R.string.continue_chat_intro_memories, uiState.name)
                else stringResource(R.string.continue_chat_intro),
                infoLabel = stringResource(R.string.continue_chat_info),
                onInfo = { sheet = OpenSheet.Info }
            )
            FirstMessage(uiState, onTextChange = actions.onTextChange, onUseGreeting = { sheet = OpenSheet.Greetings })
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.memories_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() }
                )
                MemoriesToBringCard(uiState.card, name = uiState.name, enabled = !uiState.isStarting, actions = actions)
            }
        }
    }
    when (sheet) {
        OpenSheet.Info -> HowItWorks(uiState.name, onDismiss = { sheet = null })
        OpenSheet.Greetings -> GreetingSheet(
            greetings = uiState.greetings,
            onPick = { greeting ->
                sheet = null
                actions.onPickGreeting(greeting)
            },
            onDismiss = { sheet = null }
        )
        null -> Unit
    }
    uiState.question?.let { Question(it, uiState.name, actions) }
}

@Composable
private fun ContinueChatTitle(name: String) {
    Column {
        Text(stringResource(R.string.continue_chat_title), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (name.isEmpty()) return@Column
        Text(
            stringResource(R.string.continue_chat_with, name),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** The message's label and box, and Use a greeting when the card has any. */
@Composable
private fun FirstMessage(uiState: ContinueChatUiState, onTextChange: (String) -> Unit, onUseGreeting: () -> Unit) {
    val label = stringResource(R.string.continue_chat_message, uiState.name)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                stringResource(R.string.continue_chat_message_line),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LongTextField(
            value = uiState.text,
            onValueChange = onTextChange,
            label = label,
            showLabel = false,
            placeholder = stringResource(R.string.continue_chat_message_hint, uiState.name),
            readOnly = uiState.isStarting,
            minLines = 5,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        if (uiState.greetings.isNotEmpty()) {
            OutlinedButton(onClick = onUseGreeting, enabled = !uiState.isStarting, shape = MaterialTheme.shapes.medium, colors = outlinedButtonColors()) {
                Text(stringResource(R.string.continue_chat_greeting))
            }
        }
    }
}

@Composable
private fun HowItWorks(name: String, onDismiss: () -> Unit) {
    InfoSheet(
        title = stringResource(R.string.continue_chat_info_title),
        paragraphs = listOf(
            AnnotatedString(stringResource(R.string.continue_chat_info_intro)),
            boldStart(stringResource(R.string.continue_chat_info_along), stringResource(R.string.continue_chat_info_along_text)),
            boldStart(stringResource(R.string.continue_chat_info_behind), stringResource(R.string.continue_chat_info_behind_text, name)),
            AnnotatedString(stringResource(R.string.continue_chat_info_after))
        ),
        onDismiss = onDismiss
    )
}

@Composable
private fun Question(question: ContinueChatQuestion, name: String, actions: ContinueChatActions) {
    when (question) {
        ContinueChatQuestion.Discard -> DiscardChangesDialog(
            title = stringResource(R.string.discard_changes_title),
            onDiscard = actions.onConfirm,
            onKeepEditing = actions.onCancelQuestion
        )
        is ContinueChatQuestion.Replace -> ConfirmDialog(
            title = stringResource(R.string.continue_chat_replace_title),
            message = null,
            confirmLabel = stringResource(R.string.continue_chat_replace),
            onConfirm = actions.onConfirm,
            onDismiss = actions.onCancelQuestion
        )
        ContinueChatQuestion.StartWithout -> ConfirmDialog(
            title = stringResource(R.string.continue_chat_without_title),
            message = stringResource(R.string.continue_chat_without_text, name),
            confirmLabel = stringResource(R.string.continue_chat_without_start),
            onConfirm = actions.onConfirm,
            onDismiss = actions.onCancelQuestion
        )
        is ContinueChatQuestion.WithoutNewMemory -> WithoutNewMemoryDialog(question, name, onStart = actions.onConfirm, onWait = actions.onCancelQuestion)
    }
}

@Preview(name = "Continue in a new chat · light", showBackground = true)
@Preview(name = "Continue in a new chat · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ContinueChatPreview() {
    TravelingTavernTheme {
        ContinueChatContent(
            uiState = ContinueChatUiState(
                name = "Mara",
                text = "*Three weeks later. Rain again.* \"You came back,\" Mara says.",
                greetings = listOf(Greeting(null, "\"You're late,\" Mara says.")),
                card = MemoriesCard.Book(memories = 24, summaries = 2, trackers = 1, clips = 0, uncovered = 14, noneCovered = false, first = MemoryFirst.Offer())
            ),
            actions = ContinueChatActions()
        )
    }
}

@Preview(name = "Continue in a new chat · nothing written", showBackground = true)
@Composable
private fun ContinueChatBlankPreview() {
    TravelingTavernTheme {
        ContinueChatContent(ContinueChatUiState(name = "Mara", card = MemoriesCard.Failed), actions = ContinueChatActions())
    }
}
