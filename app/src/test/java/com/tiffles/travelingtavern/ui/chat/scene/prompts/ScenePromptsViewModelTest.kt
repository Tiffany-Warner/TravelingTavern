package com.tiffles.travelingtavern.ui.chat.scene.prompts

import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakeSceneRepository
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompt
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind
import com.tiffles.travelingtavern.domain.scenePrompts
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
class ScenePromptsViewModelTest {

    private val scene = FakeSceneRepository()
    private val page = FakePageRepository()
    private val viewModel by lazy { ScenePromptsViewModel(scene, page) }
    private val edited = scenePrompts(ScenePrompt(ScenePromptKind.MindRead, "Mine", "M", isEdited = true))

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `loads, fails, and Retry loads again`() = runTest {
        assertEquals(ScenePromptsUiState.Loading, viewModel.uiState.value)
        scene.saved = Result.failure(IllegalStateException())
        viewModel.load()
        assertEquals(ScenePromptsUiState.LoadFailed, viewModel.uiState.value)

        scene.saved = Result.success(scenePrompts())
        scene.promptsGate = CompletableDeferred()
        viewModel.load()
        assertEquals(ScenePromptsUiState.Loading, viewModel.uiState.value)
        scene.promptsGate?.complete(Unit)
        assertEquals(ScenePromptsUiState.Ready(scenePrompts().prompts), viewModel.uiState.value)
    }

    @Test
    fun `coming back and a fresh page read again, with the list in place meanwhile`() = runTest {
        viewModel.load()
        scene.saved = Result.success(edited)
        scene.promptsGate = CompletableDeferred()
        page.pageReady.emit(Unit)
        assertEquals(ScenePromptsUiState.Ready(scenePrompts().prompts), viewModel.uiState.value)
        scene.promptsGate?.complete(Unit)
        assertEquals(ScenePromptsUiState.Ready(edited.prompts), viewModel.uiState.value)

        scene.saved = Result.failure(IllegalStateException())
        viewModel.load()
        assertEquals("a list that is there stays", ScenePromptsUiState.Ready(edited.prompts), viewModel.uiState.value)
    }
}
