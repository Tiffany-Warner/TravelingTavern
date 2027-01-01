package com.tiffles.travelingtavern.ui.memorybooks.questions

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.memorybooks.questions.components.ConfirmMemoryContent
import com.tiffles.travelingtavern.ui.memorybooks.questions.components.LorebookQuestionContent
import com.tiffles.travelingtavern.ui.memorybooks.questions.components.ProgressPendingContent
import com.tiffles.travelingtavern.ui.memorybooks.questions.components.RollBackMemoriesDialog
import com.tiffles.travelingtavern.ui.memorybooks.questions.components.RollBackSummariesDialog
import com.tiffles.travelingtavern.ui.memorybooks.questions.components.SuggestSummaryContent
import com.tiffles.travelingtavern.ui.memorybooks.questions.components.UnfinishedSummaryContent
import com.tiffles.travelingtavern.ui.memorybooks.questions.components.textRes

/** The taps on a question, grouped so previews and tests stay readable. [onChooseMessages] null: this screen can't open that. */
data class MemoryQuestionActions(
    val onAnswer: (MemoryAnswer) -> Unit = {},
    val onLater: () -> Unit = {},
    val onNewLorebook: (suggestedName: String) -> Unit = {},
    val onLorebookNameChange: (String) -> Unit = {},
    val onCreateLorebook: () -> Unit = {},
    val onChooseLorebook: () -> Unit = {},
    val onBackToQuestion: () -> Unit = {},
    val onChooseMessages: (() -> Unit)? = null,
    val onMakeSummary: (SummaryKind) -> Unit = {}
)

/**
 * Asks what Memory Books asks about this screen's chat, in a sheet, or in a red dialog when a yes deletes something.
 * Only while the screen is in front ([isShown] too: its chat is open), so it never opens over a screen being left.
 */
@Composable
fun MemoryQuestionHost(
    isShown: Boolean,
    snackbar: SnackbarHostState,
    onChooseMessages: (() -> Unit)?,
    onMakeSummary: (characterId: String, chatFile: String, kind: SummaryKind) -> Unit,
    viewModel: MemoryQuestionViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resources = LocalResources.current
    LaunchedEffect(viewModel) { viewModel.failures.collect { snackbar.showSnackbar(resources.getString(it.textRes())) } }
    val current = state?.takeIf { isShown && lifecycle.isAtLeast(Lifecycle.State.RESUMED) } ?: return
    val actions = MemoryQuestionActions(
        onAnswer = viewModel::answer,
        onLater = viewModel::later,
        onNewLorebook = viewModel::startNewLorebook,
        onLorebookNameChange = viewModel::setLorebookName,
        onCreateLorebook = viewModel::create,
        onChooseLorebook = viewModel::startChoosing,
        onBackToQuestion = viewModel::backToQuestion,
        onChooseMessages = onChooseMessages?.let { choose ->
            {
                viewModel.answer(MemoryAnswer.FewerMessages)
                choose()
            }
        },
        onMakeSummary = { kind ->
            viewModel.answer(MemoryAnswer.ChooseSources)
            onMakeSummary(current.question.chat.characterId, current.question.chat.chatFile, kind)
        }
    )
    // A sheet of its own for each question: one that was swiped away stays closed.
    key(current.question.id) { MemoryQuestionView(current, actions) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemoryQuestionView(state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    when (val question = state.question) {
        is MemoryQuestion.RollBackMemories -> RollBackMemoriesDialog(question, state, actions)
        is MemoryQuestion.RollBackSummaries -> RollBackSummariesDialog(question, state, actions)
        else -> ModalBottomSheet(onDismissRequest = actions.onLater, sheetState = rememberExpandedSheetState()) {
            MemoryQuestionSheetContent(state, actions)
        }
    }
}

/** What the sheet of a question holds; nothing for one that is a dialog. */
@Composable
fun MemoryQuestionSheetContent(state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    when (val question = state.question) {
        is MemoryQuestion.NeedsLorebook -> LorebookQuestionContent(question, state, actions)
        is MemoryQuestion.ConfirmMemory -> ConfirmMemoryContent(question, state, actions)
        is MemoryQuestion.SuggestSummary -> SuggestSummaryContent(question, state, actions)
        is MemoryQuestion.ProgressPending -> ProgressPendingContent(question, state, actions)
        is MemoryQuestion.UnfinishedSummary -> UnfinishedSummaryContent(question, state, actions)
        is MemoryQuestion.RollBackMemories, is MemoryQuestion.RollBackSummaries -> Unit
    }
}
