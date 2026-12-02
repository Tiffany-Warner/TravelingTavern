package com.tiffles.travelingtavern.ui.apiconnections

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.apiconnections.ConnectionProfile
import com.tiffles.travelingtavern.ui.apiconnections.components.ProfileActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * API connections' profiles (1.11 slice 4) in stateless content: the section only with the
 * Connection Manager, the ⋮ menu, the sheet, the name dialog, the delete confirm, and Test
 * Message waiting for unsaved changes.
 */
@RunWith(AndroidJUnit4::class)
class ApiProfilesContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private val calls = mutableListOf<String>()

    private fun withProfiles(selected: String? = "p1") = previewContent(
        previewConnection().copy(
            profilesAvailable = true,
            profiles = listOf(ConnectionProfile("p1", "Mock"), ConnectionProfile("p2", "Other")),
            selectedProfileId = selected,
            noneProfileName = "<None>"
        )
    )

    private fun show(state: ApiConnectionsUiState) {
        composeRule.setContent {
            TravelingTavernTheme {
                ApiConnectionsContent(
                    uiState = state,
                    keyField = TextFieldState(),
                    actions = ApiConnectionsActions(
                        profile = ProfileActions(
                            onOpen = { calls += "open" },
                            onNew = { calls += "new" },
                            onSave = { calls += "save" },
                            onRename = { calls += "rename" },
                            onDelete = { calls += "delete" }
                        ),
                        onPickProfile = { calls += "pick:$it" },
                        onConfirmProfileName = { calls += "confirmName" },
                        onConfirmDeleteProfile = { calls += "confirmDelete" },
                        onDismissDeleteProfile = { calls += "dismissDelete" }
                    )
                )
            }
        }
    }

    @Test
    fun noSectionWithoutTheConnectionManager() {
        show(previewContent())

        composeRule.onNodeWithText(string(R.string.api_profile)).assertDoesNotExist()
    }

    @Test
    fun sectionShowsTheSelectedProfileAndOpensTheList() {
        show(withProfiles())

        composeRule.onNodeWithText(string(R.string.api_profile_hint)).assertIsDisplayed()
        composeRule.onNodeWithText("Mock").performClick()
        assertEquals(listOf("open"), calls)
    }

    @Test
    fun noProfileSelectedShowsNoneAndOnlyNewInTheMenu() {
        show(withProfiles(selected = null))

        composeRule.onNodeWithText(string(R.string.api_profile_none)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.api_profile_more)).performClick()
        composeRule.onNodeWithText(string(R.string.api_profile_new)).assertIsEnabled()
        composeRule.onNodeWithText(string(R.string.api_profile_save)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.api_profile_rename)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.api_profile_delete)).assertIsNotEnabled()
    }

    @Test
    fun menuItemsCallTheirActions() {
        show(withProfiles())

        listOf(R.string.api_profile_save, R.string.api_profile_rename, R.string.api_profile_delete).forEach {
            composeRule.onNodeWithContentDescription(string(R.string.api_profile_more)).performClick()
            composeRule.onNodeWithText(string(it)).performClick()
        }
        assertEquals(listOf("save", "rename", "delete"), calls)
    }

    @Test
    fun sectionDisabledWhileGenerating() {
        show(withProfiles().copy(generating = true))

        composeRule.onNodeWithContentDescription(string(R.string.api_profile_more)).assertIsNotEnabled()
        composeRule.onNodeWithText("Mock").performClick()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun sheetListsNoneThenProfilesAndPicks() {
        show(withProfiles().copy(profileSheet = true))

        composeRule.onNodeWithText("Other").performClick()
        assertEquals(listOf("pick:p2"), calls)
    }

    @Test
    fun nameDialogWaitsForAUsableName() {
        show(withProfiles().copy(nameDialog = ProfileNameDialog(name = "Mock")))

        composeRule.onNodeWithText(string(R.string.api_profile_name_taken)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_profile_create)).assertIsNotEnabled()
    }

    @Test
    fun nameDialogCreatesAFreshName() {
        show(withProfiles().copy(nameDialog = ProfileNameDialog(name = "Fresh")))

        composeRule.onNodeWithText(string(R.string.api_profile_create)).performClick()
        assertEquals(listOf("confirmName"), calls)
    }

    @Test
    fun deleteConfirmNamesTheProfileAndAsks() {
        show(withProfiles().copy(confirmDeleteProfile = true))

        composeRule.onNodeWithText(string(R.string.api_profile_delete_title, "Mock")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_profile_delete_warning)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_profile_cancel)).performClick()
        composeRule.onNodeWithText(string(R.string.api_profile_delete)).performClick()
        assertEquals(listOf("dismissDelete", "confirmDelete"), calls)
    }

    @Test
    fun deleteDialogWhileGeneratingCanStillBeCancelled() {
        show(withProfiles().copy(confirmDeleteProfile = true, generating = true))

        composeRule.onNodeWithText(string(R.string.api_profile_delete)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.api_profile_cancel)).assertIsEnabled().performClick()
        assertEquals(listOf("dismissDelete"), calls)
    }

    @Test
    fun testMessageWaitsForUnsavedChanges() {
        show(previewContent().copy(hasChanges = true))

        composeRule.onNodeWithText(string(R.string.api_test_message)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.api_test_connect_first)).assertIsDisplayed()
    }

    @Test
    fun newAndSaveWaitForUnsavedChanges() {
        show(withProfiles().copy(hasChanges = true))

        composeRule.onNodeWithContentDescription(string(R.string.api_profile_more)).performClick()
        composeRule.onNodeWithText(string(R.string.api_profile_new)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.api_profile_save)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.api_profile_rename)).assertIsEnabled()
        composeRule.onNodeWithText(string(R.string.api_profile_delete)).assertIsEnabled()
    }

    @Test
    fun notConnectedWithProfilesSaysUseYourChanges() {
        show(withProfiles().let { it.copy(connection = it.connection.copy(connected = false), hasChanges = true) })

        composeRule.onNodeWithText(string(R.string.api_use_connect_first)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_test_connect_first)).assertDoesNotExist()
    }

    @Test
    fun noConnectFirstLineWithoutChanges() {
        show(previewContent())

        composeRule.onNodeWithText(string(R.string.api_test_connect_first)).assertDoesNotExist()
    }
}
