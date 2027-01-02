package com.tiffles.travelingtavern.ui.settings.pictures

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeAppPromptRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.chats.AppPrompt
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.chats.AppPrompts
import com.tiffles.travelingtavern.domain.model.pictures.MomentDescriber
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.PictureShape
import com.tiffles.travelingtavern.ui.navigation.Routes
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileDialog
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileDraft
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileProblem
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileUiState
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileViewModel
import com.tiffles.travelingtavern.ui.settings.pictures.models.PictureModelsUiState
import com.tiffles.travelingtavern.ui.settings.pictures.models.PictureModelsViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The Image generation page, the profile editor and the model page, on one fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class PictureViewModelsTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val page = FakePageRepository()
    private val pictures = FakePictureRepository()
    private val prompts = FakeAppPromptRepository()
    private val model = PictureModel("v/m", "Model M", takesPortrait = true)
    private val fast = PictureProfile("a", "Fast", PictureService.OpenRouter, model, PictureShape.Wide, "ink")
    private val good = PictureProfile("b", "Good", PictureService.Google, model.copy(id = "g"))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun <T> TestScope.watch(flow: Flow<T>): List<T> =
        mutableListOf<T>().also { seen -> backgroundScope.launch(dispatcher) { flow.collect { seen += it } } }

    private fun have(vararg profiles: PictureProfile, default: String? = profiles.firstOrNull()?.id) {
        pictures.settings.value = PictureSettings(profiles = profiles.toList(), defaultId = default, keys = setOf(PictureService.OpenRouter))
    }

    private fun editor(id: String? = null, handle: SavedStateHandle = SavedStateHandle(mapOf(Routes.FullScreen.PictureProfile.ARG_ID to id))) =
        PictureProfileViewModel(handle, pictures, page)

    private val PictureProfileViewModel.content get() = uiState.value as PictureProfileUiState.Content

    @Test
    fun `the picture settings show loading, then the content, then an error when the page fails`() = runTest(dispatcher) {
        pictures.settings.value = null
        val vm = PictureSettingsViewModel(pictures, prompts, page)
        watch(vm.uiState)
        assertEquals(PictureSettingsUiState.Loading, vm.uiState.value)
        have(fast)
        assertEquals(PictureSettingsUiState.Content(pictures.settings.value!!), vm.uiState.value)
        page.pageState.value = PageState.Error(PageError.AuthFailed)
        assertEquals(PictureSettingsUiState.Error(PageError.AuthFailed), vm.uiState.value)
    }

    @Test
    fun `the page marks the prompts that are edited, and reads them again for a fresh page`() = runTest(dispatcher) {
        have(fast)
        prompts.saved = Result.success(
            AppPrompts(listOf(AppPrompt(AppPromptKind.Selfie, "Mine", "Text", isEdited = true), AppPrompt(AppPromptKind.Moment, "Text", "Text")))
        )
        val vm = PictureSettingsViewModel(pictures, prompts, page)
        watch(vm.uiState)
        fun edited() = (vm.uiState.value as PictureSettingsUiState.Content).editedPrompts
        assertNull(edited())
        vm.loadPrompts()
        assertEquals(setOf(AppPromptKind.Selfie), edited())
        prompts.saved = Result.failure(IllegalStateException())
        vm.loadPrompts()
        assertEquals("what was known stays", setOf(AppPromptKind.Selfie), edited())
        prompts.saved = Result.success(AppPrompts(emptyList()))
        page.pageReady.emit(Unit)
        assertEquals(emptySet<AppPromptKind>(), edited())
        assertEquals(setOf(AppPromptSet.Pictures), prompts.setsRead.toSet())
    }

    @Test
    fun `a profile for full SillyTavern's own setup needs only a name, and keeps who describes the picture`() = runTest(dispatcher) {
        have(fast)
        pictures.settings.update { it?.copy(describers = listOf(MomentDescriber("d1", "Cheap one"))) }
        val vm = editor()
        vm.pickService(PictureService.FullSillyTavern)
        assertEquals("Set up in full SillyTavern", vm.content.draft.name)
        assertTrue(vm.content.canSave(hasTypedKey = false))
        vm.setDescriber("d1")
        assertFalse(vm.content.isDescriberGone)
        vm.save()
        val saved = pictures.saves.single().first
        assertEquals(PictureProfile(saved.id, "Set up in full SillyTavern", PictureService.FullSillyTavern, PictureModel.None, describer = "d1"), saved)
    }

    @Test
    fun `a describer that no longer exists is marked as gone, and kept until the user picks another`() = runTest(dispatcher) {
        have(fast.copy(describer = "d1"))
        val vm = editor("a")
        assertTrue(vm.content.isDescriberGone)
        vm.setName("Faster")
        vm.save()
        assertEquals("d1", pictures.saves.single().first.describer)
        vm.setDescriber(null)
        assertFalse(vm.content.isDescriberGone)
        vm.save()
        assertNull(pictures.saves.last().first.describer)
    }

    @Test
    fun `the picked describer comes back after Android closed the app, and follows a change made elsewhere`() = runTest(dispatcher) {
        have(fast)
        val handle = SavedStateHandle(mapOf(Routes.FullScreen.PictureProfile.ARG_ID to "a"))
        editor(handle = handle).setDescriber("d1")
        val again = editor(handle = handle)
        assertEquals("d1", again.content.draft.describer)
        again.setDescriber(null)
        have(fast.copy(describer = "d2"))
        assertEquals("d2", again.content.draft.describer)
    }

    @Test
    fun `a new profile needs a name, a service, a key and a model`() = runTest(dispatcher) {
        val vm = editor()
        assertEquals(PictureProfileUiState.Content(), vm.content)
        vm.pickService(PictureService.OpenRouter)
        assertEquals("OpenRouter", vm.content.draft.name)
        assertFalse(vm.content.canSave(hasTypedKey = true))
        vm.pickModel(PictureService.OpenRouter, model)
        assertFalse(vm.content.canSave(hasTypedKey = false))
        assertTrue(vm.content.canSave(hasTypedKey = true))
        vm.setName(" ")
        assertFalse(vm.content.canSave(hasTypedKey = true))
        vm.keyField.setTextAndPlaceCursorAtEnd("made-up")
        vm.save()
        assertTrue(pictures.saves.isEmpty())
    }

    @Test
    fun `Save hands over the typed key once, empties the field and closes, and the first profile is the default`() = runTest(dispatcher) {
        val vm = editor()
        val closes = watch(vm.closed)
        vm.pickService(PictureService.Google)
        vm.pickModel(PictureService.Google, model)
        vm.setName(" Mine ")
        vm.setShape(PictureShape.Square)
        vm.setStyle(" ink ")
        vm.keyField.setTextAndPlaceCursorAtEnd(" made-up ")
        pictures.gate = CompletableDeferred()
        vm.save()
        vm.save()
        vm.setName("Other")
        vm.back()
        assertEquals("", vm.keyField.text.toString())
        assertTrue(vm.content.isWorking)
        assertTrue(closes.isEmpty())
        pictures.gate?.complete(Unit)
        val (saved, key) = pictures.saves.single()
        assertEquals(PictureProfile(saved.id, "Mine", PictureService.Google, model, PictureShape.Square, "ink"), saved)
        assertEquals("made-up", key)
        assertEquals(1, closes.size)
        assertEquals(saved.id, pictures.settings.value?.defaultId)
    }

    @Test
    fun `a failed save keeps the editor open, and trying again saves the same profile, not a second one`() = runTest(dispatcher) {
        have(good)
        val vm = editor()
        vm.pickService(PictureService.OpenRouter)
        vm.pickModel(PictureService.OpenRouter, model)
        pictures.change = PictureChange.Failed
        vm.save()
        assertEquals(PictureProfileProblem.Failed, vm.content.problem)
        pictures.change = PictureChange.Newer
        vm.save()
        assertEquals(PictureProfileProblem.Newer, vm.content.problem)
        vm.setStyle("ink")
        assertNull(vm.content.problem)
        assertEquals(1, pictures.saves.map { it.first.id }.distinct().size)
    }

    @Test
    fun `a key whose save failed is back in the field and goes along with the next try`() = runTest(dispatcher) {
        have(fast)
        val vm = editor("a")
        vm.keyField.setTextAndPlaceCursorAtEnd("made-up")
        pictures.change = PictureChange.Failed
        vm.save()
        assertEquals("made-up", vm.keyField.text.toString())
        pictures.change = PictureChange.Saved
        vm.save()
        assertEquals(listOf("made-up", "made-up"), pictures.saves.map { it.second })
        assertEquals("", vm.keyField.text.toString())
    }

    @Test
    fun `a profile changed elsewhere is taken over, except what was changed here`() = runTest(dispatcher) {
        have(fast)
        val handle = SavedStateHandle(mapOf(Routes.FullScreen.PictureProfile.ARG_ID to "a"))
        val vm = editor(handle = handle)
        val closes = watch(vm.closed)
        val elsewhere = fast.copy(name = "Quick", service = PictureService.Google, model = good.model, style = "oil")
        have(elsewhere)
        assertEquals(PictureProfileDraft("Quick", PictureService.Google, good.model, PictureShape.Wide, "oil"), vm.content.draft)
        vm.setShape(PictureShape.Square)
        val restored = editor(handle = handle)
        have(fast)
        listOf(vm, restored).forEach {
            assertEquals(PictureProfileDraft("Fast", PictureService.OpenRouter, model, PictureShape.Square, "ink"), it.content.draft)
        }
        vm.setShape(PictureShape.Wide)
        vm.back()
        assertEquals(1, closes.size)
    }

    @Test
    fun `a picked model or a typed key keeps its service when the profile changed elsewhere`() = runTest(dispatcher) {
        have(fast)
        val picked = editor("a")
        val typed = editor("a")
        typed.keyField.setTextAndPlaceCursorAtEnd("made-up")
        val untouched = editor("a")
        have(fast.copy(service = PictureService.Google, model = good.model))
        assertEquals(PictureService.OpenRouter to model, typed.content.draft.let { it.service to it.model })
        assertEquals(PictureService.Google to good.model, untouched.content.draft.let { it.service to it.model })
        picked.pickModel(PictureService.OpenRouter, model)
        assertEquals(PictureService.OpenRouter to model, picked.content.draft.let { it.service to it.model })
    }

    @Test
    fun `when a profile was deleted elsewhere its editor closes, or keeps unsaved changes as a new profile`() = runTest(dispatcher) {
        have(fast, good)
        val untouched = editor("a")
        val edited = editor("a")
        val closes = watch(untouched.closed)
        val stays = watch(edited.closed)
        edited.setStyle("oil")
        pictures.settings.value = PictureSettings(isNewer = true)
        assertTrue(closes.isEmpty())
        have(good)
        assertEquals(1, closes.size)
        assertTrue(stays.isEmpty())
        assertFalse(edited.content.isSaved)
        edited.back()
        assertEquals(PictureProfileDialog.Discard, edited.content.dialog)
        edited.closeDialog()
        assertNull(edited.content.dialog)
        edited.save()
        assertTrue(pictures.saves.single().first.id != "a")
    }

    @Test
    fun `values reported during a save that then fails don't count as saved`() = runTest(dispatcher) {
        have(fast)
        val vm = editor("a")
        vm.setStyle("oil")
        pictures.change = PictureChange.Failed
        pictures.gate = CompletableDeferred()
        vm.save()
        have(fast.copy(style = "oil"))
        have(fast)
        pictures.gate?.complete(Unit)
        assertEquals("oil", vm.content.draft.style)
        assertEquals(PictureProfileProblem.Failed, vm.content.problem)
        have(fast.copy(shape = PictureShape.Square))
        assertEquals("oil" to PictureShape.Square, vm.content.draft.let { it.style to it.shape })
    }

    @Test
    fun `a name that another profile has can't be saved`() = runTest(dispatcher) {
        have(fast, good)
        val vm = editor("a")
        vm.setName("good")
        vm.save()
        assertEquals(PictureProfileProblem.NameTaken, vm.content.problem)
        assertTrue(pictures.saves.isEmpty())
        vm.setName("Fast")
        vm.save()
        assertEquals(listOf(fast to ""), pictures.saves)
    }

    @Test
    fun `picking another service clears the model and the typed key`() = runTest(dispatcher) {
        have(fast)
        val vm = editor("a")
        vm.keyField.setTextAndPlaceCursorAtEnd("made-up")
        vm.pickService(PictureService.OpenRouter)
        assertEquals(model, vm.content.draft.model)
        assertEquals("made-up", vm.keyField.text.toString())
        vm.pickService(PictureService.Google)
        assertEquals(PictureProfileDraft("Fast", PictureService.Google, null, PictureShape.Wide, "ink"), vm.content.draft)
        assertEquals("", vm.keyField.text.toString())
        assertFalse(vm.content.hasSavedKey)
    }

    @Test
    fun `a new profile is named after its service, with a number when that name is taken`() = runTest(dispatcher) {
        have(fast.copy(name = "OpenRouter"))
        val vm = editor()
        vm.pickService(PictureService.OpenRouter)
        assertEquals("OpenRouter 2", vm.content.draft.name)
    }

    @Test
    fun `Use by default is saved at once, and unsaved changes stay in the editor`() = runTest(dispatcher) {
        have(fast, good)
        val vm = editor("b")
        val closes = watch(vm.closed)
        vm.setStyle("oil")
        vm.useByDefault()
        assertEquals("b", pictures.settings.value?.defaultId)
        assertTrue(vm.content.isDefault)
        assertEquals("oil", vm.content.draft.style)
        assertTrue(pictures.saves.isEmpty() && closes.isEmpty())
    }

    @Test
    fun `Duplicate opens a copy that is added only on Save`() = runTest(dispatcher) {
        have(fast)
        val vm = editor("a")
        assertTrue(vm.content.canDuplicate)
        vm.duplicate()
        assertEquals("Fast 2", vm.content.draft.name)
        assertFalse(vm.content.isSaved)
        assertEquals(1, pictures.settings.value?.profiles?.size)
        vm.back()
        assertEquals(PictureProfileDialog.Discard, vm.content.dialog)
        vm.closeDialog()
        vm.save()
        assertEquals(listOf("Fast", "Fast 2"), pictures.settings.value?.profiles?.map { it.name })
        assertEquals("a", pictures.settings.value?.defaultId)
    }

    @Test
    fun `with twenty profiles there is no duplicate`() = runTest(dispatcher) {
        have(*Array(20) { fast.copy(id = "p$it", name = "P$it") })
        val vm = editor("p3")
        assertFalse(vm.content.canDuplicate)
        vm.duplicate()
        assertEquals("P3", vm.content.draft.name)
    }

    @Test
    fun `Delete asks first, then the next one is the default`() = runTest(dispatcher) {
        have(fast, good)
        val vm = editor("a")
        val closes = watch(vm.closed)
        vm.delete()
        assertEquals(2, pictures.settings.value?.profiles?.size)
        vm.setName("Unsaved")
        vm.askToDelete()
        assertEquals(PictureProfileDialog.Delete, vm.content.dialog)
        assertEquals("Fast", vm.content.savedName)
        vm.delete()
        assertEquals(listOf(good), pictures.settings.value?.profiles)
        assertEquals("b", pictures.settings.value?.defaultId)
        assertEquals(1, closes.size)
    }

    @Test
    fun `a failed Delete says so, a failed Use by default couldn't save`() = runTest(dispatcher) {
        have(good, fast)
        val vm = editor("a")
        pictures.change = PictureChange.Failed

        vm.askToDelete()
        vm.delete()
        assertEquals(PictureProfileProblem.NotDeleted, vm.content.problem)
        assertNull(vm.content.dialog)

        vm.useByDefault()
        assertEquals(PictureProfileProblem.Failed, vm.content.problem)
        assertEquals(listOf(good, fast), pictures.settings.value?.profiles)
    }

    @Test
    fun `Back asks only when something would be lost, also a typed key`() = runTest(dispatcher) {
        have(fast)
        val vm = editor("a")
        val closes = watch(vm.closed)
        vm.keyField.setTextAndPlaceCursorAtEnd("made-up")
        vm.back()
        assertEquals(PictureProfileDialog.Discard, vm.content.dialog)
        vm.discard()
        assertEquals(1, closes.size)
        val untouched = editor("a")
        val closesToo = watch(untouched.closed)
        untouched.back()
        assertEquals(1, closesToo.size)
    }

    @Test
    fun `what is filled in outlives Android closing the app, the key doesn't`() = runTest(dispatcher) {
        have(fast)
        val handle = SavedStateHandle()
        val before = editor(handle = handle)
        before.pickService(PictureService.Google)
        before.pickModel(PictureService.Google, model.copy(takesPortrait = false))
        before.setStyle("ink")
        before.keyField.setTextAndPlaceCursorAtEnd("made-up")
        assertTrue(handle.keys().none { "made-up" in handle.get<Any>(it).toString() })
        val after = editor(handle = handle)
        assertEquals(before.content.draft, after.content.draft)
        assertEquals("", after.keyField.text.toString())
        after.keyField.setTextAndPlaceCursorAtEnd("made-up")
        before.save()
        after.save()
        assertEquals(1, pictures.saves.map { it.first.id }.distinct().size)
    }

    @Test
    fun `the editor waits for SillyTavern, and an error later keeps what was typed`() = runTest(dispatcher) {
        pictures.settings.value = null
        val vm = editor("a")
        assertEquals(PictureProfileUiState.Loading, vm.uiState.value)
        page.pageState.value = PageState.Error(PageError.AuthFailed)
        assertEquals(PictureProfileUiState.Error(PageError.AuthFailed), vm.uiState.value)
        have(fast)
        assertEquals("Fast", vm.content.draft.name)
    }

    @Test
    fun `the models show in two groups, can be searched, and the profile's model starts picked`() = runTest(dispatcher) {
        val words = PictureModel("x/words", "Words", takesPortrait = false)
        pictures.models = listOf(model, words)
        val handle = SavedStateHandle(mapOf(Routes.FullScreen.PictureModels.ARG_SERVICE to PictureService.Google.name))
        val vm = PictureModelsViewModel(handle, pictures)
        fun content() = vm.uiState.value as PictureModelsUiState.Content
        assertEquals(listOf(PictureService.Google), pictures.loads)
        assertEquals(listOf(model) to listOf(words), content().takingPortrait to content().onlyWords)
        assertEquals(model, content().selected("v/m"))
        assertNull(content().selected("gone"))
        vm.search(" X/W ")
        assertEquals(emptyList<PictureModel>() to listOf(words), content().takingPortrait to content().onlyWords)
        vm.pick("x/words")
        vm.search("nothing")
        assertEquals(words, content().selected("v/m"))
        assertEquals(words, (PictureModelsViewModel(handle, pictures).uiState.value as PictureModelsUiState.Content).selected("v/m"))
    }

    @Test
    fun `models that can't be loaded are asked for again only by Retry`() = runTest(dispatcher) {
        pictures.models = null
        val vm = PictureModelsViewModel(SavedStateHandle(mapOf(Routes.FullScreen.PictureModels.ARG_SERVICE to "OpenRouter")), pictures)
        assertEquals(PictureModelsUiState.Failed, vm.uiState.value)
        assertEquals(1, pictures.loads.size)
        pictures.models = listOf(model)
        pictures.gate = CompletableDeferred()
        vm.load()
        assertEquals(PictureModelsUiState.Loading, vm.uiState.value)
        pictures.gate?.complete(Unit)
        assertEquals(PictureModelsUiState.Content(listOf(model)), vm.uiState.value)
    }
}
