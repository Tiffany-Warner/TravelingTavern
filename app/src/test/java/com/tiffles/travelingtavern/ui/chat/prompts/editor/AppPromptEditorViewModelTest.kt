package com.tiffles.travelingtavern.ui.chat.prompts.editor

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeAppPromptRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.appPrompts
import com.tiffles.travelingtavern.domain.model.chats.AppPrompt
import com.tiffles.travelingtavern.domain.model.chats.AppPromptChange
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.timePrompts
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
class AppPromptEditorViewModelTest {

    private val prompts = FakeAppPromptRepository()
    private val page = FakePageRepository()
    private var handle = SavedStateHandle(mapOf(Routes.FullScreen.AppPrompt.ARG_KIND to AppPromptKind.MindRead.name))
    private val editedPrompt = AppPrompt(AppPromptKind.MindRead, "Mine", "M", isEdited = true, howOften = HowOften.EveryThird)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun editor() = AppPromptEditorViewModel(handle, prompts, page)
    private fun AppPromptEditorViewModel.editing() = uiState.value.content as AppPromptEditorContentState.Editing

    /** Runs [act] and says how often the editor closed. */
    private fun closes(viewModel: AppPromptEditorViewModel, act: () -> Unit): Int {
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
        prompts.gate = CompletableDeferred()
        assertEquals(0, closes(viewModel) { viewModel.save() })
        assertTrue(viewModel.editing().isWorking)
        assertFalse(viewModel.editing().canSave)
        viewModel.save()
        viewModel.updateText("typed while it saves")
        assertEquals("Back waits for the answer", 0, closes(viewModel) { viewModel.back() })
        assertEquals(1, closes(viewModel) { prompts.gate?.complete(Unit) })
        assertEquals(listOf("MindRead= \"New\"\n/EveryThird"), prompts.promptChanges)
    }

    @Test
    fun `a failed save keeps the text and can be tried again`() {
        val viewModel = editor()
        viewModel.updateText("New")
        prompts.promptResult = AppPromptChange.Failed
        assertEquals(0, closes(viewModel) { viewModel.save() })
        assertTrue(viewModel.editing().run { saveFailed && canSave && text == "New" })
        prompts.promptResult = AppPromptChange.Saved
        assertEquals(1, closes(viewModel) { viewModel.save() })
    }

    @Test
    fun `a save answered with newer leaves the text without Save or Reset`() {
        val viewModel = editor()
        viewModel.updateText("New")
        prompts.promptResult = AppPromptChange.Newer
        assertEquals(0, closes(viewModel) { viewModel.save() })
        assertTrue(viewModel.editing().run { isNewer && !canSave && !canReset && text == "New" })
    }

    @Test
    fun `prompts from a newer version can't be changed`() {
        prompts.saved = Result.success(appPrompts(isNewer = true))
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

        prompts.saved = Result.success(appPrompts(editedPrompt))
        val viewModel = editor()
        viewModel.askReset()
        assertTrue(viewModel.editing().confirmReset)
        viewModel.cancelReset()
        assertFalse(viewModel.editing().confirmReset)
        prompts.promptResult = AppPromptChange.Failed
        assertEquals(0, closes(viewModel) { viewModel.reset() })
        assertTrue(viewModel.editing().saveFailed)
        prompts.promptResult = AppPromptChange.Saved
        assertEquals(1, closes(viewModel) { viewModel.reset() })
        assertEquals(listOf("reset MindRead", "reset MindRead"), prompts.promptChanges)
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
        prompts.saved = Result.failure(IllegalStateException())
        val viewModel = editor()
        assertEquals(AppPromptEditorContentState.LoadFailed, viewModel.uiState.value.content)
        assertEquals("Back would lose them", 0, closes(viewModel) { viewModel.back() })
        assertTrue(viewModel.uiState.value.showDiscard)
        viewModel.keepEditing()

        prompts.saved = Result.success(appPrompts())
        viewModel.load()
        assertTrue(viewModel.editing().run { text == "New" && howOften == HowOften.EveryReply && canSave })
    }

    @Test
    fun `a fresh page updates an untouched editor and leaves changes alone`() = runTest {
        val viewModel = editor()
        prompts.saved = Result.success(appPrompts(editedPrompt))
        page.pageReady.emit(Unit)
        assertTrue(viewModel.editing().run { text == "Mine" && howOften == HowOften.EveryThird && canReset && !hasChanges })

        viewModel.updateText("New")
        prompts.saved = Result.success(appPrompts())
        page.pageReady.emit(Unit)
        assertTrue(viewModel.editing().run { text == "New" && prompt.text == "MindRead text" && canSave })
        prompts.saved = Result.failure(IllegalStateException())
        page.pageReady.emit(Unit)
        assertEquals("New", viewModel.editing().text)
    }

    @Test
    fun `a change of only How often follows a text changed elsewhere, and a reset with nothing left closes its dialog`() = runTest {
        prompts.saved = Result.success(appPrompts(editedPrompt))
        val viewModel = editor()
        viewModel.updateHowOften(HowOften.EveryReply)
        viewModel.askReset()
        prompts.saved = Result.success(appPrompts(editedPrompt.copy(text = "From the desktop")))
        page.pageReady.emit(Unit)
        assertTrue(viewModel.editing().run { text == "From the desktop" && howOften == HowOften.EveryReply && confirmReset })

        viewModel.updateHowOften(HowOften.EveryOther)
        prompts.saved = Result.success(appPrompts())
        page.pageReady.emit(Unit)
        assertFalse(viewModel.editing().confirmReset)
    }

    @Test
    fun `a time prompt has no How often, is saved and reset as its own, and its draft comes back`() {
        handle = SavedStateHandle(mapOf(Routes.FullScreen.AppPrompt.ARG_KIND to AppPromptKind.NoticesAway.name))
        prompts.saved = Result.success(timePrompts(AppPrompt(AppPromptKind.NoticesAway, "Mine", "Away text", isEdited = true)))
        val first = editor()
        assertTrue(first.editing().run { text == "Mine" && howOften == null && canReset && !canSave })
        first.updateText("New")

        val again = editor()
        assertTrue(again.editing().run { text == "New" && canSave })
        assertEquals(1, closes(again) { again.save() })
        editor().let { assertEquals(1, closes(it) { it.reset() }) }
        assertEquals(listOf("NoticesAway=New/null", "reset NoticesAway"), prompts.promptChanges)
        assertEquals(setOf(AppPromptSet.RealTime), prompts.setsRead.toSet())
    }
}
