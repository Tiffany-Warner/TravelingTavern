package com.tiffles.travelingtavern.ui.settings.memorybooks.profiles

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileRef
import com.tiffles.travelingtavern.ui.settings.memorybooks.previewSetup
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryBooksProfilesContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private val setup = previewSetup()
    private val opened = mutableListOf<ProfileRef>()
    private val newFrom = mutableListOf<ProfileRef>()
    private val duplicated = mutableListOf<ProfileRef>()
    private val madeDefault = mutableListOf<MemoryBooksProfile>()
    private val deleteAsked = mutableListOf<MemoryBooksProfile>()
    private var confirmed = 0
    private var retries = 0
    private var pageRetries = 0

    private fun show(state: ProfilesUiState) = composeRule.setContent {
        TravelingTavernTheme {
            MemoryBooksProfilesContent(
                uiState = state,
                actions = ProfilesActions(
                    onRetry = { retries++ },
                    onRetryPage = { pageRetries++ },
                    onOpen = { opened += it },
                    onNew = { newFrom += it },
                    onDuplicate = { duplicated += it },
                    onMakeDefault = { madeDefault += it },
                    onDelete = { deleteAsked += it },
                    onConfirmDelete = { confirmed++ }
                )
            )
        }
    }

    @Test
    fun listsEachProfile_theDefaultLabelled_andTheFooter() {
        show(ProfilesUiState.Ready(setup))
        setup.profiles.forEach { composeRule.onNodeWithText(it.name).assertIsDisplayed() }
        composeRule.onAllNodesWithText(text(R.string.mb_profiles_default)).assertCountEquals(1)
        composeRule.onNodeWithText(text(R.string.mb_profiles_footer)).assertIsDisplayed()
    }

    @Test
    fun aTapOpensTheProfile_andNewProfileCopiesTheDefault() {
        show(ProfilesUiState.Ready(setup))
        composeRule.onNodeWithText(setup.profiles[0].name).performClick()
        composeRule.onNodeWithText(text(R.string.mb_profiles_new)).performClick()
        assertEquals(listOf(setup.profiles[0].ref), opened)
        assertEquals(listOf(setup.defaultProfile!!.ref), newFrom)
    }

    @Test
    fun theBuiltInProfilesMenu_hasNoDelete() {
        val builtin = setup.profiles.first { it.builtin }
        show(ProfilesUiState.Ready(setup))
        composeRule.onNodeWithContentDescription(text(R.string.mb_profiles_more, builtin.name)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_profiles_duplicate)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.mb_profiles_delete)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.mb_profiles_duplicate)).performClick()
        assertEquals(listOf(builtin.ref), duplicated)
    }

    @Test
    fun anotherProfilesMenu_makesDefaultOrDeletes() {
        val other = setup.profiles.first { !it.builtin && !setup.isDefault(it) }
        show(ProfilesUiState.Ready(setup))
        composeRule.onNodeWithContentDescription(text(R.string.mb_profiles_more, other.name)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_profiles_make_default)).performClick()
        composeRule.onNodeWithContentDescription(text(R.string.mb_profiles_more, other.name)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_profiles_delete)).performClick()
        assertEquals(listOf(other), madeDefault)
        assertEquals(listOf(other), deleteAsked)
    }

    @Test
    fun theDeleteDialog_namesTheProfileAndConfirms() {
        val other = setup.profiles.first { !it.builtin }
        show(ProfilesUiState.Ready(setup, confirmDelete = other))
        composeRule.onNodeWithText(text(R.string.mb_profiles_delete_warning, other.name)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_profiles_delete_message)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_profiles_delete_confirm)).performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun anErrorPageShowsTheServerBanner_RetryReloadsThePage() {
        show(ProfilesUiState.ServerError(PageError.Unreachable))
        composeRule.onNodeWithText(text(R.string.banner_unreachable)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.webview_retry)).performClick()
        assertEquals(1, pageRetries)
        assertEquals(0, retries)
    }

    @Test
    fun loadFailed_offersRetry() {
        show(ProfilesUiState.LoadFailed)
        composeRule.onNodeWithText(text(R.string.mb_profiles_load_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_retry)).performClick()
        assertEquals(1, retries)
    }
}
