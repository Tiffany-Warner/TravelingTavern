package com.tiffles.travelingtavern.ui.chat.prompts

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeAppPromptRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.appPrompts
import com.tiffles.travelingtavern.domain.model.chats.AppPrompt
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.timePrompts
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppPromptsViewModelTest {

    private val prompts = FakeAppPromptRepository()
    private val page = FakePageRepository()
    private var handle = SavedStateHandle(mapOf(Routes.FullScreen.AppPrompts.ARG_SET to AppPromptSet.Scene.name))
    private val viewModel by lazy { AppPromptsViewModel(handle, prompts, page) }
    private val edited = appPrompts(AppPrompt(AppPromptKind.MindRead, "Mine", "M", isEdited = true))

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the prompts load, and after a failure Retry loads them again`() = runTest {
        assertEquals(AppPromptsUiState.Loading, viewModel.uiState.value)
        prompts.saved = Result.failure(IllegalStateException())
        viewModel.load()
        assertEquals(AppPromptsUiState.LoadFailed, viewModel.uiState.value)

        prompts.saved = Result.success(appPrompts())
        prompts.promptsGate = CompletableDeferred()
        viewModel.load()
        assertEquals(AppPromptsUiState.Loading, viewModel.uiState.value)
        prompts.promptsGate?.complete(Unit)
        assertEquals(AppPromptsUiState.Ready(appPrompts().prompts), viewModel.uiState.value)
    }

    @Test
    fun `coming back or a fresh page reads the prompts again, and the old list shows meanwhile`() = runTest {
        viewModel.load()
        prompts.saved = Result.success(edited)
        prompts.promptsGate = CompletableDeferred()
        page.pageReady.emit(Unit)
        assertEquals(AppPromptsUiState.Ready(appPrompts().prompts), viewModel.uiState.value)
        prompts.promptsGate?.complete(Unit)
        assertEquals(AppPromptsUiState.Ready(edited.prompts), viewModel.uiState.value)

        prompts.saved = Result.failure(IllegalStateException())
        viewModel.load()
        assertEquals("a list that is there stays", AppPromptsUiState.Ready(edited.prompts), viewModel.uiState.value)
    }

    @Test
    fun `Time prompts lists only the two prompts of Real time`() = runTest {
        handle = SavedStateHandle(mapOf(Routes.FullScreen.AppPrompts.ARG_SET to AppPromptSet.RealTime.name))
        prompts.saved = Result.success(timePrompts())
        viewModel.load()
        assertEquals(AppPromptsUiState.Ready(timePrompts().prompts), viewModel.uiState.value)
        assertEquals(listOf(AppPromptSet.RealTime), prompts.setsRead)
    }
}
