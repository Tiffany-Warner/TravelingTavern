package com.tiffles.travelingtavern.ui.memorybooks.questions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.usecase.lorebooks.CreateLorebookUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.LorebookNameCheck
import com.tiffles.travelingtavern.domain.usecase.memorybooks.AnswerMemoryQuestionUseCase
import com.tiffles.travelingtavern.ui.lorebooks.CreateLorebookState
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Which part of the lorebook question shows. */
enum class LorebookStep { Question, New, Choose }

/** Why an answer didn't get through; the question is still open. */
enum class MemoryQuestionError { Busy, ChatLoading, Failed }

/**
 * The open [question]. [step], [create] and [lorebooks] (null until they are read) only matter for
 * [MemoryQuestion.NeedsLorebook]. [isWorking]: an answer is on its way.
 */
data class MemoryQuestionUiState(
    val question: MemoryQuestion,
    val step: LorebookStep = LorebookStep.Question,
    val create: CreateLorebookState = CreateLorebookState(),
    val lorebooks: List<LorebookCard>? = null,
    val isWorking: Boolean = false,
    val error: MemoryQuestionError? = null
)

/** What Memory Books asks about this screen's chat, and the user's answer to it. */
@HiltViewModel
class MemoryQuestionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val memoryBooks: MemoryBooksRepository,
    getLorebooks: GetLorebooksUseCase,
    private val answerQuestion: AnswerMemoryQuestionUseCase,
    private val createLorebook: CreateLorebookUseCase
) : ViewModel() {

    private val characterId: String? = savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID]

    /** What the user did with question [questionId]. [isPutAway]: its sheet is closed while an answer is on its way. */
    private data class Local(
        val questionId: Long? = null,
        val step: LorebookStep = LorebookStep.Question,
        val create: CreateLorebookState = CreateLorebookState(),
        val isWorking: Boolean = false,
        val isPutAway: Boolean = false,
        val error: MemoryQuestionError? = null
    )

    private val local = MutableStateFlow(Local())
    private val cards: StateFlow<List<LorebookCard>?> = getLorebooks().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Null while there is nothing to ask. */
    val uiState: StateFlow<MemoryQuestionUiState?> = combine(memoryBooks.question, local, cards) { question, local, cards ->
        val own = if (local.questionId == question?.id) local else Local()
        if (question == null || question.chat.characterId != characterId || own.isPutAway) return@combine null
        MemoryQuestionUiState(question, own.step, own.create, cards, own.isWorking, own.error)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _failures = Channel<MemoryQuestionError>(Channel.BUFFERED)

    /** Answers that didn't get through after their question had closed. */
    val failures: Flow<MemoryQuestionError> = _failures.receiveAsFlow()

    /** The lorebook question's New lorebook, with [suggestedName] filled in. */
    fun startNewLorebook(suggestedName: String) = change { it.copy(step = LorebookStep.New, create = checked(suggestedName)) }

    fun setLorebookName(name: String) = change { it.copy(create = checked(name)) }

    fun startChoosing() = change { it.copy(step = LorebookStep.Choose) }

    fun backToQuestion() = change { it.copy(step = LorebookStep.Question) }

    /** Not now: also closing the sheet, which goes at once. While another answer is on its way that is all it does. */
    fun later() {
        answer(MemoryAnswer.Later)
        change(whileWorking = true) { it.copy(isPutAway = true) }
    }

    /** The user's own tap. */
    fun answer(answer: MemoryAnswer) = work { question -> answerQuestion(question, answer).onFailure { fail(question, it) } }

    /** Creates the named lorebook, then keeps this chat's memories in it. */
    fun create() {
        val name = uiState.value?.create?.takeIf { it.canCreate }?.name ?: return
        work { question ->
            createLorebook(name)
                .onSuccess { saved -> answerQuestion(question, MemoryAnswer.Lorebook(saved)).onFailure { useCreated(question, it) } }
                .onFailure { onNotCreated(question, it) }
        }
    }

    /** The lorebook exists now, so a new try picks it instead of making a second one. */
    private suspend fun useCreated(question: MemoryQuestion, error: Throwable) {
        update(question) { it.copy(step = LorebookStep.Choose) }
        fail(question, error)
    }

    private fun onNotCreated(question: MemoryQuestion, error: Throwable) = update(question) {
        when ((error as? LorebookException)?.failure) {
            LorebookFailure.NameTaken -> it.copy(create = it.create.copy(check = LorebookNameCheck.Taken))
            LorebookFailure.MaybeSaved -> it.copy(create = it.create.copy(maybeSaved = true))
            else -> it.copy(create = it.create.copy(failed = true))
        }
    }

    private fun work(block: suspend (MemoryQuestion) -> Unit) {
        val state = uiState.value?.takeUnless { it.isWorking || isWorkingOn(it.question) } ?: return
        change { it.copy(isWorking = true, error = null) }
        viewModelScope.launch {
            block(state.question)
            update(state.question) { it.copy(isWorking = false, isPutAway = false) }
        }
    }

    private fun isWorkingOn(question: MemoryQuestion): Boolean = local.value.let { it.questionId == question.id && it.isWorking }

    private suspend fun fail(question: MemoryQuestion, error: Throwable) {
        val reason = when {
            (error as? MemoryBooksException)?.failure == MemoryBooksFailure.Gone -> return
            (error as? MemoryBooksException)?.failure == MemoryBooksFailure.Busy -> MemoryQuestionError.Busy
            (error as? MemoryBooksException)?.failure == MemoryBooksFailure.ChatLoading -> MemoryQuestionError.ChatLoading
            (error as? LorebookException)?.failure == LorebookFailure.Busy -> MemoryQuestionError.Busy
            (error as? LorebookException)?.failure == LorebookFailure.ChatLoading -> MemoryQuestionError.ChatLoading
            else -> MemoryQuestionError.Failed
        }
        if (memoryBooks.question.value?.id == question.id) {
            update(question) { it.copy(error = reason, isPutAway = false) }
        } else {
            _failures.send(reason)
        }
    }

    private fun checked(name: String) = CreateLorebookState(name = name, check = createLorebook.check(name, cards.value.orEmpty().map { it.lorebook.name }))

    /** Changes what is known of the open question. */
    private fun change(whileWorking: Boolean = false, block: (Local) -> Local) {
        val state = uiState.value ?: return
        if (state.isWorking && !whileWorking) return
        local.update { block(if (it.questionId == state.question.id) it else Local(state.question.id)) }
    }

    private fun update(question: MemoryQuestion, block: (Local) -> Local) =
        local.update { if (it.questionId == question.id) block(it) else it }
}
