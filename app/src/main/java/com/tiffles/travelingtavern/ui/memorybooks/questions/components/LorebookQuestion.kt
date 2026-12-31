package com.tiffles.travelingtavern.ui.memorybooks.questions.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.model.lorebooks.isSameLorebookName
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.ui.components.LorebookRow
import com.tiffles.travelingtavern.ui.components.SheetErrorLine
import com.tiffles.travelingtavern.ui.components.SheetMessage
import com.tiffles.travelingtavern.ui.components.SheetSearchField
import com.tiffles.travelingtavern.ui.components.entryCountLabel
import com.tiffles.travelingtavern.ui.lorebooks.components.CreateLorebookForm
import com.tiffles.travelingtavern.ui.memorybooks.questions.LorebookStep
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionActions
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The step that shows: the question, a new lorebook's name, or the lorebooks to choose from. */
@Composable
internal fun LorebookQuestionContent(question: MemoryQuestion.NeedsLorebook, state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    when (state.step) {
        LorebookStep.Question -> LorebookQuestion(question, state, actions)
        LorebookStep.New -> Column {
            BackRow(title = null, onBack = actions.onBackToQuestion, enabled = !state.isWorking)
            state.error?.let { SheetErrorLine(stringResource(it.textRes())) }
            CreateLorebookForm(
                state = state.create.copy(isCreating = state.isWorking),
                onNameChange = actions.onLorebookNameChange,
                onCreate = actions.onCreateLorebook
            )
        }
        LorebookStep.Choose -> ChooseLorebook(state, actions)
    }
}

@Composable
private fun LorebookQuestion(question: MemoryQuestion.NeedsLorebook, state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    val newName = newLorebookName(question.chat.characterName, state.lorebooks.orEmpty().map { it.lorebook.name })
    val missing = question.missingBook
    QuestionSheetContent(
        title = lorebookTitle(question),
        text = lorebookText(question),
        laterLabel = stringResource(R.string.memory_question_not_now),
        isWorking = state.isWorking,
        error = state.error,
        onLater = actions.onLater,
        note = question.messages?.let { stringResource(R.string.memory_question_lorebook_note) }
    ) {
        if (missing != null) {
            QuestionButton(stringResource(R.string.memory_question_try_again), enabled = !state.isWorking) { actions.onAnswer(MemoryAnswer.LookAgain) }
        }
        QuestionCard(
            icon = R.drawable.ic_book_add,
            label = stringResource(R.string.memory_question_new),
            line = if (missing == null) stringResource(R.string.memory_question_new_line, newName) else stringResource(R.string.memory_question_new_line_missing),
            enabled = !state.isWorking,
            onClick = { actions.onNewLorebook(newName) }
        )
        QuestionCard(
            icon = R.drawable.ic_book_outline,
            label = stringResource(R.string.memory_question_choose),
            line = stringResource(R.string.memory_question_choose_line),
            enabled = !state.isWorking,
            onClick = actions.onChooseLorebook
        )
    }
}

@Composable
private fun lorebookTitle(question: MemoryQuestion.NeedsLorebook): String {
    val name = question.chat.characterName
    return when {
        question.missingBook != null -> stringResource(R.string.memory_question_missing_title, question.missingBook)
        name.isBlank() -> stringResource(R.string.memory_question_lorebook_title_unnamed)
        else -> stringResource(R.string.memory_question_lorebook_title, name)
    }
}

@Composable
private fun lorebookText(question: MemoryQuestion.NeedsLorebook): AnnotatedString {
    val messages = question.messages?.let { messagesText(it) }
    return when {
        question.missingBook != null -> AnnotatedString(stringResource(R.string.memory_question_missing_text))
        messages != null -> emphasized(stringResource(R.string.memory_question_lorebook_text, messages), messages)
        else -> AnnotatedString(stringResource(R.string.memory_question_lorebook_text_other))
    }
}

/** "Wren memories", with the first number that makes it a name no lorebook in [taken] has. */
@Composable
private fun newLorebookName(characterName: String, taken: List<String>): String {
    val name = if (characterName.isBlank()) {
        stringResource(R.string.memory_question_new_name_unnamed)
    } else {
        stringResource(R.string.memory_question_new_name, characterName)
    }
    if (taken.none { isSameLorebookName(it, name) }) return name
    val numbered = stringResource(R.string.memory_question_new_name_numbered)
    return generateSequence(2) { it + 1 }.map { numbered.format(name, it) }.first { new -> taken.none { isSameLorebookName(it, new) } }
}

/** Every lorebook; a tap keeps this chat's memories in it. */
@Composable
private fun ChooseLorebook(state: MemoryQuestionUiState, actions: MemoryQuestionActions) {
    var query by rememberSaveable { mutableStateOf("") }
    val lorebooks = state.lorebooks.orEmpty()
    val shown = lorebooks.filter { query.isBlank() || it.lorebook.name.contains(query.trim(), ignoreCase = true) }
    Column(modifier = Modifier.padding(bottom = 16.dp).imePadding()) {
        BackRow(stringResource(R.string.memory_question_choose), actions.onBackToQuestion, enabled = !state.isWorking)
        state.error?.let { SheetErrorLine(stringResource(it.textRes())) }
        if (state.isWorking) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        SheetSearchField(query = query, onQueryChange = { query = it }, placeholder = stringResource(R.string.lorebooks_search))
        when {
            lorebooks.isEmpty() -> SheetMessage(stringResource(R.string.character_lorebooks_none), Modifier.padding(16.dp))
            shown.isEmpty() -> SheetMessage(stringResource(R.string.character_lorebooks_no_match), Modifier.padding(16.dp))
            else -> LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                items(shown, key = { it.lorebook.name }) { card ->
                    LorebookRow(
                        card = card,
                        supportingText = entryCountLabel(card.lorebook.entryCount),
                        coverWidth = 48.dp,
                        modifier = Modifier.clickable(enabled = !state.isWorking, role = Role.Button) {
                            actions.onAnswer(MemoryAnswer.Lorebook(card.lorebook.name))
                        }
                    )
                }
            }
        }
    }
}

/** Back to the question, with the step's [title] unless what follows has its own. */
@Composable
private fun BackRow(title: String?, onBack: () -> Unit, enabled: Boolean) {
    Row(modifier = Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, enabled = enabled) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
        }
        title?.let { Text(it, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() }) }
    }
}

private val previewQuestion = MemoryQuestion.NeedsLorebook(1, MemoryChat("wren.png", "Wren - 1", "Wren"), missingBook = null, messages = 1..50, isManual = false)

private fun previewCards() = listOf("Harbor City", "Old Docks").map { LorebookCard(Lorebook(it, 6, false, emptyList(), emptyList()), emptyList()) }

@Preview(name = "No lorebook · light", showBackground = true)
@Preview(name = "No lorebook · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LorebookQuestionPreview() = PreviewStep(previewQuestion, LorebookStep.Question)

@Preview(name = "Lorebook gone", showBackground = true)
@Composable
private fun LorebookGonePreview() = PreviewStep(previewQuestion.copy(missingBook = "Harbor memories"), LorebookStep.Question)

@Preview(name = "Choose a lorebook", showBackground = true)
@Composable
private fun ChooseLorebookPreview() = PreviewStep(previewQuestion, LorebookStep.Choose)

@Composable
private fun PreviewStep(question: MemoryQuestion.NeedsLorebook, step: LorebookStep) {
    TravelingTavernTheme {
        Surface { LorebookQuestionContent(question, MemoryQuestionUiState(question, step, lorebooks = previewCards()), MemoryQuestionActions()) }
    }
}
