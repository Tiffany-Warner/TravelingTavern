package com.tiffles.travelingtavern.ui.chat.scene.prompts.editor

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakeSceneRepository
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompt
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptChange
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind
import com.tiffles.travelingtavern.domain.scenePrompts
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScenePromptEditorViewModelTest {

    private val scene = FakeSceneRepository()
    private val page = FakePageRepository()
    private var handle = SavedStateHandle(mapOf(Routes.FullScreen.ScenePrompt.ARG_KIND to ScenePromptKind.MindRead.name))
    private val editedPrompt = ScenePrompt(ScenePromptKind.MindRead, "Mine", "M", isEdited = true, howOften = HowOften.EveryThird)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun editor() = ScenePromptEditorViewModel(handle, scene, page)
    private fun ScenePromptEditorViewModel.editing() = uiState.value.content as ScenePromptEditorContentState.Editing

    /** Runs [act] and says how often the editor closed. */
    private fun closes(viewModel: ScenePromptEditorViewModel, act: () -> Unit): Int {
        var closed = 0
        runTest(UnconfinedTestDispatcher()) {
            backgroundScope.launch { viewModel.done.collect { closed++ } }
            act()
        }
        return closed
    }

    @Test
    fun `Save needs a change and a text`() {
        val viewModel = editor()
        assertFalse(viewModel.editing().canSave)
        viewModel.updateText("New")
        assertTrue(viewModel.editing().canSave)
        viewModel.updateText(" \n")
        assertFalse("blank", viewModel.editing().canSave)
        viewModel.updateText("MindRead text")
        assertFalse("typed back", viewModel.editing().canSave)
        viewModel.updateHowOften(HowOften.EveryReply)
        assertTrue("only How often", viewModel.editing().canSave)
        viewModel.updateHowOften(HowOften.EveryOther)
        assertFalse(viewModel.editing().canSave)
    }

    @Test
    fun `Save sends the text as written and closes once it is saved`() {
        val viewModel = editor()
        viewModel.updateText(" \"New\"\n")
        viewModel.updateHowOften(HowOften.EveryThird)
        scene.gate = CompletableDeferred()
        assertEquals(0, closes(viewModel) { viewModel.save() })
        assertTrue(viewModel.editing().isWorking)
        assertFalse(viewModel.editing().canSave)
        viewModel.save()
        viewModel.updateText("typed while it saves")
        assertEquals("Back waits for the answer", 0, closes(viewModel) { viewModel.back() })
        assertEquals(1, closes(viewModel) { scene.gate?.complete(Unit) })
        assertEquals(listOf("MindRead= \"New\"\n/EveryThird"), scene.promptChanges)
    }

    @Test
    fun `a failed save keeps the text and can be tried again`() {
        val viewModel = editor()
        viewModel.updateText("New")
        scene.promptResult = ScenePromptChange.Failed
        assertEquals(0, closes(viewModel) { viewModel.save() })
        assertTrue(viewModel.editing().run { saveFailed && canSave && text == "New" })
        scene.promptResult = ScenePromptChange.Saved
        assertEquals(1, closes(viewModel) { viewModel.save() })
    }

    @Test
    fun `a save answered with newer leaves the text without Save or Reset`() {
        val viewModel = editor()
        viewModel.updateText("New")
        scene.promptResult = ScenePromptChange.Newer
        assertEquals(0, closes(viewModel) { viewModel.save() })
        assertTrue(viewModel.editing().run { isNewer && !canSave && !canReset && text == "New" })
    }

    @Test
    fun `prompts from a newer version can't be changed`() {
        scene.saved = Result.success(scenePrompts(isNewer = true))
        val viewModel = editor()
        viewModel.updateText("New")
        viewModel.askReset()
        assertTrue(viewModel.editing().run { isNewer && !hasChanges && !canSave && !confirmReset })
    }

    @Test
    fun `Reset asks first, saves right away and closes`() {
        val unedited = editor()
        unedited.askReset()
        assertFalse("nothing to reset", unedited.editing().confirmReset)

        scene.saved = Result.success(scenePrompts(editedPrompt))
        val viewModel = editor()
        viewModel.askReset()
        assertTrue(viewModel.editing().confirmReset)
        viewModel.cancelReset()
        assertFalse(viewModel.editing().confirmReset)
        scene.promptResult = ScenePromptChange.Failed
        assertEquals(0, closes(viewModel) { viewModel.reset() })
        assertTrue(viewModel.editing().saveFailed)
        scene.promptResult = ScenePromptChange.Saved
        assertEquals(1, closes(viewModel) { viewModel.reset() })
        assertEquals(listOf("reset MindRead", "reset MindRead"), scene.promptChanges)
    }

    @Test
    fun `Back asks only with changes`() {
        val viewModel = editor()
        assertEquals(1, closes(viewModel) { viewModel.back() })
        viewModel.updateText("New")
        assertEquals(0, closes(viewModel) { viewModel.back() })
        assertTrue(viewModel.uiState.value.showDiscard)
        viewModel.keepEditing()
        assertEquals("New", viewModel.editing().text)
        viewModel.back()
        assertEquals(1, closes(viewModel) { viewModel.discard() })
        assertEquals("the changes are gone", "MindRead text", editor().editing().text)
    }

    @Test
    fun `changes come back after Android closed the app, also when the first load fails`() {
        editor().run {
            updateText("New")
            updateHowOften(HowOften.EveryReply)
        }
        scene.saved = Result.failure(IllegalStateException())
        val viewModel = editor()
        assertEquals(ScenePromptEditorContentState.LoadFailed, viewModel.uiState.value.content)
        assertEquals("Back would lose them", 0, closes(viewModel) { viewModel.back() })
        assertTrue(viewModel.uiState.value.showDiscard)
        viewModel.keepEditing()

        scene.saved = Result.success(scenePrompts())
        viewModel.load()
        assertTrue(viewModel.editing().run { text == "New" && howOften == HowOften.EveryReply && canSave })
    }

    @Test
    fun `a fresh page updates an untouched editor and leaves changes alone`() = runTest {
        val viewModel = editor()
        scene.saved = Result.success(scenePrompts(editedPrompt))
        page.pageReady.emit(Unit)
        assertTrue(viewModel.editing().run { text == "Mine" && howOften == HowOften.EveryThird && canReset && !hasChanges })

        viewModel.updateText("New")
        scene.saved = Result.success(scenePrompts())
        page.pageReady.emit(Unit)
        assertTrue(viewModel.editing().run { text == "New" && prompt.text == "MindRead text" && canSave })
        scene.saved = Result.failure(IllegalStateException())
        page.pageReady.emit(Unit)
        assertEquals("New", viewModel.editing().text)
    }

    @Test
    fun `a change of only How often follows a text changed elsewhere, and a reset with nothing left closes its dialog`() = runTest {
        scene.saved = Result.success(scenePrompts(editedPrompt))
        val viewModel = editor()
        viewModel.updateHowOften(HowOften.EveryReply)
        viewModel.askReset()
        scene.saved = Result.success(scenePrompts(editedPrompt.copy(text = "From the desktop")))
        page.pageReady.emit(Unit)
        assertTrue(viewModel.editing().run { text == "From the desktop" && howOften == HowOften.EveryReply && confirmReset })

        viewModel.updateHowOften(HowOften.EveryOther)
        scene.saved = Result.success(scenePrompts())
        page.pageReady.emit(Unit)
        assertFalse(viewModel.editing().confirmReset)
    }
}
