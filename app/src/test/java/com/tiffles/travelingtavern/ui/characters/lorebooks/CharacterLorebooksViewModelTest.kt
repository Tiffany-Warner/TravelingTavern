package com.tiffles.travelingtavern.ui.characters.lorebooks

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.lorebook
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterLorebooksViewModelTest {

    private val lorebooks = FakeLorebookRepository()
    private val characters = FakeCharacterRepository()
    private val mara = character("Mara")
    private val elias = character("Elias")

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        characters.characters.value = listOf(mara, elias)
        lorebooks.lorebooks.value = listOf(
            lorebook("Harbor City", characterIds = listOf(mara.id), primaryCharacterIds = listOf(mara.id)),
            lorebook("Quinn Family", characterIds = listOf(mara.id, elias.id)),
            lorebook("Smugglers", global = true, characterIds = listOf(mara.id)),
            lorebook("Weather Lore"),
            lorebook("Old Docks", characterIds = listOf(elias.id), primaryCharacterIds = listOf(elias.id))
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(id: String = mara.id) = CharacterLorebooksViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.CharacterLorebooks.ARG_CHARACTER_ID to id)),
        GetLorebooksUseCase(lorebooks, characters),
        characters,
        lorebooks
    )

    private fun TestScope.collected(vm: CharacterLorebooksViewModel) = vm.also {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
    }

    private fun TestScope.events(vm: CharacterLorebooksViewModel) = mutableListOf<CharacterLorebooksEvent>().also { list ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.collect { list += it } }
    }

    private val CharacterLorebooksViewModel.success get() = uiState.value as CharacterLorebooksUiState.Success

    @Test
    fun `shows the Primary and the Additional lorebooks, Global ones marked`() = runTest {
        val vm = collected(viewModel())

        assertEquals("Harbor City", vm.success.primary?.lorebook?.name)
        assertEquals(listOf("Quinn Family", "Smugglers"), vm.success.additional.map { it.lorebook.name })
        assertTrue(vm.success.additional.single { it.lorebook.name == "Smugglers" }.lorebook.isGlobal)
    }

    @Test
    fun `a character without a Primary has none`() = runTest {
        lorebooks.lorebooks.value = listOf(lorebook("Quinn Family", characterIds = listOf(mara.id)))

        val vm = collected(viewModel())

        assertNull(vm.success.primary)
        assertEquals(listOf("Quinn Family"), vm.success.additional.map { it.lorebook.name })
    }

    @Test
    fun `the Add sheet lists tied lorebooks first, the Primary marked`() = runTest {
        val vm = collected(viewModel())

        val options = vm.success.addOptions
        assertEquals(listOf("Harbor City", "Quinn Family", "Smugglers", "Old Docks", "Weather Lore"), options.map { it.card.lorebook.name })
        assertTrue(options.first().isPrimary && options.first().isTied)
        assertEquals(listOf(true, true, true, false, false), options.map { it.isTied })
    }

    @Test
    fun `a character that is gone shows NotFound, a page error shows the error`() = runTest {
        assertEquals(CharacterLorebooksUiState.NotFound, collected(viewModel("gone.png")).uiState.value)

        lorebooks.pageState.value = PageState.Error(PageError.Unreachable)
        assertEquals(CharacterLorebooksUiState.Error(PageError.Unreachable), collected(viewModel()).uiState.value)
    }

    @Test
    fun `Add ties every picked lorebook as an Additional one, then closes the sheet`() = runTest {
        val vm = collected(viewModel())
        val events = events(vm)

        vm.add(setOf("Weather Lore", "Old Docks"))
        lorebooks.lorebooks.value = lorebooks.lorebooks.value!!.map {
            if (it.name in setOf("Weather Lore", "Old Docks")) it.copy(characterIds = it.characterIds + mara.id) else it
        }

        assertEquals(
            setOf(Triple("Weather Lore", mara.id, true), Triple("Old Docks", mara.id, true)),
            lorebooks.tieChanges.toSet()
        )
        assertTrue("no Primary is ever set", lorebooks.primaryUnties.isEmpty())
        assertEquals(listOf(CharacterLorebooksEvent.Added), events)
    }

    @Test
    fun `a failed Add says so and keeps the sheet`() = runTest {
        val vm = collected(viewModel())
        val events = events(vm)
        lorebooks.failure = LorebookFailure.Failed

        vm.add(setOf("Weather Lore"))

        assertEquals(listOf(CharacterLorebooksEvent.AddFailed), events)
        assertTrue(!vm.success.isAdding)
    }

    @Test
    fun `untying an Additional lorebook asks first, and Cancel sends nothing`() = runTest {
        val vm = collected(viewModel())

        vm.requestUntie("Quinn Family")
        assertEquals(UntieRequest("Quinn Family", isPrimary = false), vm.success.untie)
        vm.cancelUntie()

        assertNull(vm.success.untie)
        assertTrue(lorebooks.tieChanges.isEmpty())
    }

    @Test
    fun `a confirmed Additional untie removes it from SillyTavern's settings`() = runTest {
        val vm = collected(viewModel())

        vm.requestUntie("Quinn Family")
        vm.confirmUntie()

        assertEquals(listOf(Triple("Quinn Family", mara.id, false)), lorebooks.tieChanges)
        assertTrue(lorebooks.primaryUnties.isEmpty())
    }

    @Test
    fun `a confirmed Primary untie goes through the card write`() = runTest {
        val vm = collected(viewModel())

        vm.requestUntie("Harbor City")
        assertEquals(UntieRequest("Harbor City", isPrimary = true), vm.success.untie)
        vm.confirmUntie()

        assertEquals(listOf("Harbor City" to mara.id), lorebooks.primaryUnties)
        assertTrue(lorebooks.tieChanges.isEmpty())
    }

    @Test
    fun `a failed Primary untie names the lorebook and keeps it`() = runTest {
        val vm = collected(viewModel())
        val events = events(vm)
        lorebooks.failure = LorebookFailure.Failed

        vm.requestUntie("Harbor City")
        vm.confirmUntie()

        assertEquals(listOf(CharacterLorebooksEvent.UntieFailed("Harbor City")), events)
        assertEquals("Harbor City", vm.success.primary?.lorebook?.name)
        assertTrue(vm.success.saving.isEmpty())
    }

    @Test
    fun `a lorebook still saving can't be untied again`() = runTest {
        val vm = collected(viewModel())
        lorebooks.actionGate = CompletableDeferred()

        vm.requestUntie("Quinn Family")
        vm.confirmUntie()
        assertTrue("Quinn Family" in vm.success.saving)
        vm.requestUntie("Quinn Family")

        assertNull(vm.success.untie)
        lorebooks.actionGate!!.complete(Unit)
    }

    @Test
    fun `an untie stops saving once the list confirms it`() = runTest {
        val vm = collected(viewModel())

        vm.requestUntie("Quinn Family")
        vm.confirmUntie()
        assertTrue("Quinn Family" in vm.success.saving)

        lorebooks.lorebooks.value = lorebooks.lorebooks.value!!.map {
            if (it.name == "Quinn Family") it.copy(characterIds = it.characterIds - mara.id) else it
        }

        assertTrue(vm.success.saving.isEmpty())
    }

    @Test
    fun `a Primary untie is confirmed by the Primary list, even if the book stays Additional`() = runTest {
        val vm = collected(viewModel())

        vm.requestUntie("Harbor City")
        vm.confirmUntie()
        lorebooks.lorebooks.value = lorebooks.lorebooks.value!!.map {
            if (it.name == "Harbor City") it.copy(primaryCharacterIds = emptyList()) else it
        }

        assertTrue(vm.success.saving.isEmpty())
    }

    @Test
    fun `an untie the list never shows stops saving after the wait`() = runTest {
        val vm = collected(viewModel())

        vm.requestUntie("Quinn Family")
        vm.confirmUntie()
        advanceTimeBy(4.seconds)
        assertTrue("still waiting", "Quinn Family" in vm.success.saving)
        advanceTimeBy(2.seconds)

        assertTrue(vm.success.saving.isEmpty())
    }

    @Test
    fun `untying a lorebook the character doesn't have asks nothing`() = runTest {
        val vm = collected(viewModel())

        vm.requestUntie("Weather Lore")

        assertNull(vm.success.untie)
    }

    @Test
    fun `a second tap on Add while it saves ties nothing twice`() = runTest {
        val vm = collected(viewModel())
        lorebooks.actionGate = CompletableDeferred()

        vm.add(setOf("Weather Lore"))
        vm.add(setOf("Weather Lore", "Old Docks"))
        lorebooks.actionGate!!.complete(Unit)

        assertEquals(listOf(Triple("Weather Lore", mara.id, true)), lorebooks.tieChanges)
    }
}
