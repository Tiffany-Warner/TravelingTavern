package com.tiffles.travelingtavern.ui.apiconnections

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiActionOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiChoice
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiForm
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiSetup
import com.tiffles.travelingtavern.domain.model.apiconnections.ConnectionProfile
import com.tiffles.travelingtavern.domain.model.apiconnections.KeyRule
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** API connections' profiles (1.11 slice 4) and Test Message's unsaved-changes rule. */
@OptIn(ExperimentalCoroutinesApi::class)
class ApiConnectionsProfilesTest {

    private val repository = FakeApiConnectionRepository()
    private val dispatcher = UnconfinedTestDispatcher()

    private val custom = ApiSetup(
        id = "custom", name = "Custom (OpenAI-compatible)", setUp = true, key = KeyRule.Optional,
        hasAddress = true, address = "http://192.0.2.1:5001/v1", modelKind = ModelKind.Text, model = "mock-model"
    )
    private val mock = ConnectionProfile("p1", "Mock")
    private val other = ConnectionProfile("p2", "Other")

    private fun connection(
        available: Boolean = true,
        profiles: List<ConnectionProfile> = listOf(mock, other),
        selected: String? = "p1"
    ) = ApiConnection(
        api = "openai", chatSource = "custom", textType = "", connected = true, bypassed = false,
        model = "mock-model", autoConnect = false,
        apis = listOf(ApiChoice("openai", "Chat Completion", ApiForm.Chat)),
        chatSources = listOf(custom), textTypes = emptyList(),
        profilesAvailable = available, profiles = profiles, selectedProfileId = selected, noneProfileName = "<None>"
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(state: ApiConnection = connection()): ApiConnectionsViewModel {
        repository.connection.value = state
        val vm = ApiConnectionsViewModel(repository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    private fun TestScope.events(vm: ApiConnectionsViewModel): MutableList<ApiConnectionsEvent> {
        val events = mutableListOf<ApiConnectionsEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.collect { events += it } }
        return events
    }

    private fun ApiConnectionsViewModel.content() = uiState.value as ApiConnectionsUiState.Content

    // ---- Name checks

    @Test
    fun `name checks - empty, taken, the none name, and a rename may keep its own name`() {
        val profiles = listOf(mock, other)
        assertEquals(ProfileNameError.Empty, profileNameError("  ", profiles, "<None>", renamingId = null))
        assertEquals(ProfileNameError.Taken, profileNameError("Mock", profiles, "<None>", renamingId = null))
        assertEquals(ProfileNameError.Reserved, profileNameError("<None>", profiles, "<None>", renamingId = null))
        assertNull(profileNameError("Fresh", profiles, "<None>", renamingId = null))
        assertNull(profileNameError("Mock", profiles, "<None>", renamingId = "p1"))
        assertEquals(ProfileNameError.Taken, profileNameError("Other", profiles, "<None>", renamingId = "p1"))
    }

    // ---- Section

    @Test
    fun `profiles unavailable - the state says so and there is nothing selected`() = runTest(dispatcher) {
        val vm = viewModel(connection(available = false, profiles = emptyList(), selected = null))

        assertFalse(vm.content().connection.profilesAvailable)
        assertNull(vm.content().connection.selectedProfile)
    }

    @Test
    fun `picking a profile applies it through SillyTavern and drops the form's edits`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setAddress("http://192.0.2.2:5001/v1")
        vm.keyField.setTextAndPlaceCursorAtEnd("k")
        vm.onKeyChanged(true)
        vm.openProfiles()
        assertTrue(vm.content().profileSheet)

        vm.pickProfile("p2")
        runCurrent()

        assertEquals(listOf("select:p2"), repository.profileCalls)
        assertFalse(vm.content().profileSheet)
        assertFalse(vm.content().hasChanges)
        assertFalse(vm.content().keyTyped)
        assertEquals("", vm.keyField.text.toString())
    }

    @Test
    fun `picking None clears the profile`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.pickProfile(null)
        runCurrent()

        assertEquals(listOf("select:null"), repository.profileCalls)
    }

    // ---- New and Rename

    @Test
    fun `New fills SillyTavern's suggestion, but never over what was typed`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.newProfile()
        runCurrent()
        assertEquals("custom mock-model - Default", vm.content().nameDialog?.name)

        repository.suggestion = CompletableDeferred()
        vm.dismissNameDialog()
        vm.newProfile()
        vm.setProfileName("Mine")
        repository.suggestion.complete("late suggestion")
        runCurrent()
        assertEquals("Mine", vm.content().nameDialog?.name)
    }

    @Test
    fun `Create waits for a usable name, then creates`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.newProfile()
        vm.setProfileName("Mock")
        assertEquals(ProfileNameError.Taken, vm.content().nameError)
        vm.confirmProfileName()
        assertTrue(repository.profileCalls.isEmpty())

        vm.setProfileName("<None>")
        vm.confirmProfileName()
        assertTrue(repository.profileCalls.isEmpty())

        vm.setProfileName("Fresh")
        vm.confirmProfileName()
        runCurrent()
        assertEquals(listOf("create:Fresh"), repository.profileCalls)
        assertNull(vm.content().nameDialog)
    }

    @Test
    fun `Rename starts from the selected profile's name`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.renameProfile()
        assertEquals(ProfileNameDialog(renamingId = "p1", name = "Mock"), vm.content().nameDialog)

        vm.setProfileName("Renamed")
        vm.confirmProfileName()
        runCurrent()
        assertEquals(listOf("rename:p1:Renamed"), repository.profileCalls)
    }

    // ---- Save, Delete, selection rules

    @Test
    fun `Save current settings overwrites the selected profile and says so`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)

        vm.saveProfile()
        runCurrent()

        assertEquals(listOf("update"), repository.profileCalls)
        assertEquals(listOf(ApiConnectionsEvent.ProfileSaved("Mock")), events)
    }

    @Test
    fun `Save, Rename and Delete need a selected profile`() = runTest(dispatcher) {
        val vm = viewModel(connection(selected = null))

        vm.saveProfile()
        vm.renameProfile()
        vm.askDeleteProfile()

        assertTrue(repository.profileCalls.isEmpty())
        assertNull(vm.content().nameDialog)
        assertFalse(vm.content().confirmDeleteProfile)
    }

    @Test
    fun `Delete always goes through the confirm dialog`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.confirmDeleteProfile()
        assertTrue(repository.profileCalls.isEmpty())

        vm.askDeleteProfile()
        assertTrue(vm.content().confirmDeleteProfile)
        vm.dismissDeleteProfile()
        assertTrue(repository.profileCalls.isEmpty())

        vm.askDeleteProfile()
        vm.confirmDeleteProfile()
        runCurrent()
        assertEquals(listOf("delete:p1"), repository.profileCalls)
        assertFalse(vm.content().confirmDeleteProfile)
    }

    @Test
    fun `a failed profile action shows the inline error, a refused one shows nothing`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.profileAnswer = CompletableDeferred(ApiActionOutcome.Failed)
        vm.saveProfile()
        runCurrent()
        assertEquals(ApiConnectionsError.ProfileFailed, vm.content().error)

        repository.profileAnswer = CompletableDeferred(ApiActionOutcome.Refused)
        vm.askDeleteProfile()
        vm.confirmDeleteProfile()
        runCurrent()
        assertNull(vm.content().error)
        assertFalse(vm.content().confirmDeleteProfile)
    }

    @Test
    fun `profile actions wait while a reply generates, and one at a time`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.generating.value = true
        vm.openProfiles()
        vm.saveProfile()
        vm.newProfile()
        assertFalse(vm.content().profileSheet)
        assertNull(vm.content().nameDialog)
        assertTrue(repository.profileCalls.isEmpty())

        // A sheet or delete dialog left open when a reply starts does nothing either.
        repository.generating.value = false
        vm.openProfiles()
        vm.askDeleteProfile()
        repository.generating.value = true
        vm.pickProfile("p2")
        vm.confirmDeleteProfile()
        assertTrue(repository.profileCalls.isEmpty())

        repository.generating.value = false
        vm.dismissDeleteProfile()
        repository.profileAnswer = CompletableDeferred()
        vm.saveProfile()
        vm.saveProfile()
        assertEquals(listOf("update"), repository.profileCalls)
        assertFalse(vm.content().canConnect)

        // The form doesn't take edits while a profile action runs.
        vm.setAddress("http://192.0.2.3:5001/v1")
        assertFalse(vm.content().hasChanges)
    }

    @Test
    fun `New and Save current settings wait for unsaved changes, Rename and Delete don't`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setModel("other-model")
        assertFalse(vm.content().canSaveToProfile)

        vm.newProfile()
        vm.saveProfile()
        assertNull(vm.content().nameDialog)
        assertTrue(repository.profileCalls.isEmpty())

        vm.renameProfile()
        assertEquals("Mock", vm.content().nameDialog?.name)
        vm.dismissNameDialog()
        vm.askDeleteProfile()
        assertTrue(vm.content().confirmDeleteProfile)
    }

    // ---- Test Message and unsaved changes (user, 2026-11-29)

    @Test
    fun `Test Message waits for unsaved changes to be connected`() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(vm.content().canTestMessage)

        vm.setModel("other-model")
        assertTrue(vm.content().hasUnsavedChanges)
        assertFalse(vm.content().canTestMessage)
        vm.testMessage()
        assertEquals(0, repository.testCalls)

        vm.setModel("mock-model")
        assertTrue(vm.content().canTestMessage)

        vm.setAddress("http://192.0.2.2:5001/v1")
        assertFalse(vm.content().canTestMessage)
        vm.setAddress("http://192.0.2.1:5001/v1")

        vm.keyField.setTextAndPlaceCursorAtEnd("k")
        vm.onKeyChanged(true)
        assertFalse(vm.content().canTestMessage)
    }
}
