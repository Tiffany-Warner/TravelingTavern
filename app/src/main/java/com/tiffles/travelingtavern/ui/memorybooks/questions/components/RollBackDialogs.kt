package com.tiffles.travelingtavern.ui.memorybooks.questions.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionActions
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionError
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The deleted messages were part of memories: which of those go too. Only the affected ones are picked at first. */
@Composable
internal fun RollBackMemoriesDialog(question: MemoryQuestion.RollBackMemories, state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    var allNewer by rememberSaveable(question.id) { mutableStateOf(false) }
    ConfirmDeleteDialog(
        title = stringResource(R.string.memory_question_delete_title),
        warning = stringResource(R.string.memory_question_delete_warning),
        message = pluralStringResource(R.plurals.memory_question_delete_text, question.count, question.count),
        confirmLabel = stringResource(R.string.memory_question_delete_confirm),
        onConfirm = { actions.onAnswer(if (allNewer) MemoryAnswer.DeleteAllNewer else MemoryAnswer.DeleteAffected) },
        onDismiss = actions.onLater,
        isWorking = state.isWorking,
        dismissLabel = stringResource(R.string.memory_question_delete_keep)
    ) {
        Column(modifier = Modifier.selectableGroup()) {
            Scope(
                label = pluralStringResource(R.plurals.memory_question_delete_affected, question.count, question.count),
                line = stringResource(R.string.memory_question_delete_affected_line),
                isSelected = !allNewer,
                isEnabled = !state.isWorking
            ) { allNewer = false }
            Scope(
                label = pluralStringResource(R.plurals.memory_question_delete_newer, question.count),
                line = stringResource(R.string.memory_question_delete_newer_line),
                isSelected = allNewer,
                isEnabled = !state.isWorking
            ) { allNewer = true }
        }
        ErrorLine(state.error)
    }
}

/** Summaries were made from those memories: they only go together. */
@Composable
internal fun RollBackSummariesDialog(question: MemoryQuestion.RollBackSummaries, state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    ConfirmDeleteDialog(
        title = stringResource(R.string.memory_question_delete_summaries_title),
        warning = stringResource(R.string.memory_question_delete_summaries_warning),
        message = stringResource(R.string.memory_question_delete_summaries_text),
        confirmLabel = stringResource(R.string.memory_question_delete_confirm),
        onConfirm = { actions.onAnswer(MemoryAnswer.DeleteSummaries) },
        onDismiss = actions.onLater,
        isWorking = state.isWorking,
        dismissLabel = stringResource(R.string.memory_question_delete_keep)
    ) {
        question.titles.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) }
        ErrorLine(state.error)
    }
}

@Composable
private fun ErrorLine(error: MemoryQuestionError?) {
    error?.let { Text(stringResource(it.textRes()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun Scope(label: String, line: String, isSelected: Boolean, isEnabled: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = isSelected, enabled = isEnabled, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 48.dp)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = isSelected, onClick = null, enabled = isEnabled)
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(line, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private val previewChat = MemoryChat("wren.png", "Wren - 1", "Wren")

@Preview(name = "Delete memories too", showBackground = true)
@Composable
private fun RollBackMemoriesPreview() {
    val question = MemoryQuestion.RollBackMemories(1, previewChat, count = 2)
    TravelingTavernTheme { RollBackMemoriesDialog(question, MemoryQuestionUiState(question), MemoryQuestionActions()) }
}

@Preview(name = "Delete summaries too", showBackground = true)
@Composable
private fun RollBackSummariesPreview() {
    val question = MemoryQuestion.RollBackSummaries(1, previewChat, titles = listOf("The harbor in winter", "Two lanterns"))
    TravelingTavernTheme { RollBackSummariesDialog(question, MemoryQuestionUiState(question), MemoryQuestionActions()) }
}
