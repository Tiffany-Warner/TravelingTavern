package com.tiffles.travelingtavern.ui.memorybooks.questions.components

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.components.SheetOutlinedButton
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionActions
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionUiState
import com.tiffles.travelingtavern.ui.memorybooks.summaries.manySourcesNoun
import com.tiffles.travelingtavern.ui.memorybooks.summaries.sourceNoun
import com.tiffles.travelingtavern.ui.memorybooks.summaries.nameRes
import com.tiffles.travelingtavern.ui.memorybooks.summaries.withArticleRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import java.text.NumberFormat

/** Whether to make this memory: a warning when it is a long one. */
@Composable
internal fun ConfirmMemoryContent(question: MemoryQuestion.ConfirmMemory, state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    QuestionSheetContent(
        title = stringResource(if (question.isLong) R.string.memory_question_long_title else R.string.memory_question_make_title),
        text = confirmText(question),
        laterLabel = stringResource(R.string.memory_question_not_now),
        isWorking = state.isWorking,
        error = state.error,
        onLater = actions.onLater,
        note = question.profile?.let { stringResource(R.string.choose_messages_profile, it) }
    ) {
        QuestionButton(
            stringResource(if (question.isLong) R.string.memory_question_make_anyway else R.string.memory_question_make),
            enabled = !state.isWorking
        ) { actions.onAnswer(MemoryAnswer.Make) }
        actions.onChooseMessages?.let {
            SheetOutlinedButton(stringResource(R.string.memory_question_fewer), onClick = it, enabled = !state.isWorking)
        }
    }
}

@Composable
private fun confirmText(question: MemoryQuestion.ConfirmMemory): AnnotatedString {
    if (!question.isLong) {
        val messages = messagesText(question.messages)
        return emphasized(stringResource(R.string.memory_question_make_text, messages), messages)
    }
    val messages = messagesText(question.messages, isStart = true)
    val tokens = question.tokens?.let { stringResource(R.string.memory_question_tokens, NumberFormat.getIntegerInstance().format(it)) }
        ?: return emphasized(stringResource(R.string.memory_question_long_text_unknown, messages), messages)
    return emphasized(stringResource(R.string.memory_question_long_text, messages, tokens), messages, tokens)
}

/** Enough entries for an Arc, a Chapter …: the way to Make a summary. */
@Composable
internal fun SuggestSummaryContent(question: MemoryQuestion.SuggestSummary, state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    val aSummary = stringResource(question.kind.withArticleRes())
    // "an Arc", inside a sentence.
    val inSentence = aSummary.replaceFirstChar { it.lowercase() }
    val count = stringResource(R.string.memory_question_summary_count, question.count, question.kind.sourceNoun(question.count))
    QuestionSheetContent(
        title = stringResource(R.string.memory_question_summary_title, inSentence),
        text = emphasized(stringResource(R.string.memory_question_summary_text, count, inSentence, aSummary), count),
        laterLabel = stringResource(R.string.memory_question_summary_later),
        isWorking = state.isWorking,
        error = state.error,
        onLater = actions.onLater,
        note = stringResource(R.string.memory_question_summary_note)
    ) {
        QuestionButton(stringResource(R.string.memory_question_summary_choose, question.kind.manySourcesNoun()), enabled = !state.isWorking) {
            actions.onMakeSummary(question.kind)
        }
    }
}

/** A memory was saved, but the chat changed meanwhile: where the next one starts. */
@Composable
internal fun ProgressPendingContent(question: MemoryQuestion.ProgressPending, state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    val messages = messagesText(question.messages)
    QuestionSheetContent(
        title = stringResource(R.string.memory_question_progress_title),
        text = emphasized(stringResource(R.string.memory_question_progress_text, messages, question.next), messages),
        laterLabel = stringResource(R.string.memory_question_progress_later),
        isWorking = state.isWorking,
        error = state.error,
        onLater = actions.onLater,
        note = stringResource(R.string.memory_question_progress_note)
    ) {
        QuestionButton(stringResource(R.string.memory_question_progress_move, question.next), enabled = !state.isWorking) {
            actions.onAnswer(MemoryAnswer.MoveOn)
        }
        SheetOutlinedButton(
            stringResource(R.string.memory_question_progress_keep), onClick = { actions.onAnswer(MemoryAnswer.KeepPlace) }, enabled = !state.isWorking
        )
    }
}

/** An Arc, a Chapter … was cut off while it was being saved: whether to save it now. One Memory Books isn't sure of, only the user can look after. */
@Composable
internal fun UnfinishedSummaryContent(question: MemoryQuestion.UnfinishedSummary, state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    val kind = stringResource(question.kind.nameRes())
    val name = question.title.ifBlank { kind }
    val unsure = question.isUnsure
    QuestionSheetContent(
        title = stringResource(if (unsure) R.string.memory_question_unsure_title else R.string.memory_question_unfinished_title, kind),
        text = emphasized(
            stringResource(if (unsure) R.string.memory_question_unsure_text else R.string.memory_question_unfinished_text, name, question.lorebook),
            name, question.lorebook
        ),
        laterLabel = stringResource(if (unsure) R.string.memory_question_unsure_later else R.string.memory_question_not_now),
        isWorking = state.isWorking,
        error = state.error,
        onLater = actions.onLater,
        note = if (unsure) null else stringResource(R.string.memory_question_unfinished_note)
    ) {
        QuestionButton(
            stringResource(if (unsure) R.string.memory_question_unsure_forget else R.string.memory_question_unfinished_save),
            enabled = !state.isWorking
        ) { actions.onAnswer(if (unsure) MemoryAnswer.ForgetSummary else MemoryAnswer.SaveSummary) }
    }
}

private val previewChat = MemoryChat("wren.png", "Wren - 1", "Wren")

@Preview(name = "Long memory · light", showBackground = true)
@Preview(name = "Long memory · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConfirmMemoryPreview() {
    val question = MemoryQuestion.ConfirmMemory(1, previewChat, 51..210, isLong = true, tokens = 42000, profile = "Local model", isWaiting = false)
    TravelingTavernTheme {
        Surface { ConfirmMemoryContent(question, MemoryQuestionUiState(question), MemoryQuestionActions(onChooseMessages = {})) }
    }
}

@Preview(name = "Enough for an Arc", showBackground = true)
@Composable
private fun SuggestSummaryPreview() {
    val question = MemoryQuestion.SuggestSummary(1, previewChat, SummaryKind.Arc, count = 6)
    TravelingTavernTheme { Surface { SuggestSummaryContent(question, MemoryQuestionUiState(question), MemoryQuestionActions()) } }
}

@Preview(name = "Saved, but the chat changed", showBackground = true)
@Composable
private fun ProgressPendingPreview() {
    val question = MemoryQuestion.ProgressPending(1, previewChat, 51..90, next = 91)
    TravelingTavernTheme { Surface { ProgressPendingContent(question, MemoryQuestionUiState(question), MemoryQuestionActions()) } }
}

@Preview(name = "Cut off while saving", showBackground = true)
@Preview(name = "Cut off while saving · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun UnfinishedSummaryPreview() {
    val question = MemoryQuestion.UnfinishedSummary(1, previewChat, SummaryKind.Arc, "The harbor in winter", "Wren memories", isUnsure = false)
    TravelingTavernTheme { Surface { UnfinishedSummaryContent(question, MemoryQuestionUiState(question), MemoryQuestionActions()) } }
}

@Preview(name = "Not sure it was saved", showBackground = true)
@Composable
private fun UnsureSummaryPreview() {
    val question = MemoryQuestion.UnfinishedSummary(1, previewChat, SummaryKind.Arc, "The harbor in winter", "Wren memories", isUnsure = true)
    TravelingTavernTheme { Surface { UnfinishedSummaryContent(question, MemoryQuestionUiState(question), MemoryQuestionActions()) } }
}
