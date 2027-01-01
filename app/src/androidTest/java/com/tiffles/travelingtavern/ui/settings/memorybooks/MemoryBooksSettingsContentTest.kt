package com.tiffles.travelingtavern.ui.settings.memorybooks

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.memorybooks.AutoMemoryCount
import com.tiffles.travelingtavern.domain.model.memorybooks.HideAfterMemory
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryBooksSettingsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val changes = mutableListOf<MemoryBooksSettingChange>()
    private val pickers = mutableListOf<MemoryBooksPicker>()
    private var retries = 0
    private var pageRetries = 0
    private var fullSillyTavern = 0
    private var promptTaps = 0
    private var sideTaps = 0

    private fun text(id: Int) = context.getString(id)

    private fun show(state: MemoryBooksSettingsUiState) = composeRule.setContent {
        TravelingTavernTheme {
            MemoryBooksSettingsContent(
                uiState = state,
                actions = MemoryBooksSettingsActions(
                    onRetry = { retries++ },
                    onRetryPage = { pageRetries++ },
                    onSet = { changes += it },
                    onOpenPicker = { pickers += it },
                    onOpenPrompts = { promptTaps++ },
                    onOpenSidePrompts = { sideTaps++ },
                    onOpenFullSillyTavern = { fullSillyTavern++ }
                )
            )
        }
    }

    @Test
    fun showsEachGroup_withTheValuesAndTheWarningUnderAutomatic() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup()))

        composeRule.onNodeWithText(text(R.string.mb_settings_review_memories)).assertIsOn()
        composeRule.onNodeWithText(text(R.string.mb_settings_auto)).assertIsOn()
        composeRule.onNodeWithText(text(R.string.mb_model_on_its_own)).assertIsDisplayed()
        composeRule.onNodeWithText(context.resources.getQuantityString(R.plurals.mb_settings_every_messages, 50, "50")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_review_summaries)).assertIsOff()
        composeRule.onNodeWithText(text(R.string.mb_settings_hide_all)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_earlier_none)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_more)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anErrorPageShowsTheServerBanner_RetryReloadsThePage() {
        show(MemoryBooksSettingsUiState.ServerError(PageError.Unreachable))
        composeRule.onNodeWithText(text(R.string.banner_unreachable)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.webview_retry)).performClick()
        assertEquals(1, pageRetries)
        assertEquals(0, retries)
    }

    @Test
    fun howOftenShowsOnlyWhileAutomaticIsOn() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup(previewSettings().copy(autoMemories = false))))
        composeRule.onAllNodesWithText(text(R.string.mb_settings_how_often)).assertCountEquals(0)
    }

    @Test
    fun tapsSaveAtOnce_orOpenTheirChoices() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup()))

        composeRule.onNodeWithText(text(R.string.mb_settings_auto)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_settings_review_summaries)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_settings_how_often)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_settings_hide)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_settings_max_length)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.mb_settings_more)).performScrollTo().performClick()

        assertEquals(listOf(MemoryBooksSettingChange.AutoMemories(false), MemoryBooksSettingChange.ReviewSummaries(true)), changes)
        assertEquals(listOf(MemoryBooksPicker.HowOften, MemoryBooksPicker.Hide, MemoryBooksPicker.MaxLength), pickers)
        assertEquals(1, fullSillyTavern)
    }

    @Test
    fun suggestArcsAndDeletingMemoriesAreSwitches_eachWithItsExplanation() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup()))

        composeRule.onNodeWithText(text(R.string.mb_settings_suggest_summaries)).performScrollTo().assertIsOn().performClick()
        composeRule.onNodeWithText(text(R.string.mb_settings_roll_back)).performScrollTo().assertIsOff().performClick()
        assertEquals(listOf(MemoryBooksSettingChange.SuggestSummaries(false), MemoryBooksSettingChange.RollBack(true)), changes)

        composeRule.onNodeWithContentDescription(text(R.string.mb_settings_roll_back_info)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_settings_roll_back_info_what)).assertExists()
        assertEquals(2, changes.size)
    }

    @Test
    fun aValueThatCantBeRead_isOffWithSetInFullSillyTavern() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup(previewSettings().copy(keepVisible = null, reviewSummaries = null))))

        composeRule.onNodeWithText(text(R.string.mb_settings_keep_visible)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.mb_settings_review_summaries)).assertIsNotEnabled()
        composeRule.onAllNodesWithText(text(R.string.mb_settings_in_full)).assertCountEquals(2)
    }

    @Test
    fun anUncheckedVersion_isReadOnlyWithANotice() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup(previewSettings(writable = false))))

        composeRule.onNodeWithText(text(R.string.mb_settings_unchecked)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_review_memories)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.mb_settings_hide)).assertIsNotEnabled()
    }

    @Test
    fun aChangeThatDidntSave_saysItWasPutBack() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup(), saveFailed = true))
        composeRule.onNodeWithText(text(R.string.mb_settings_save_failed)).assertIsDisplayed()
    }

    @Test
    fun howOftenSheet_switchesTheCountAndPicksAValue() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup(), picker = MemoryBooksPicker.HowOften))

        composeRule.onNodeWithText(text(R.string.mb_settings_count_tokens)).performClick()
        composeRule.onNodeWithText(context.resources.getQuantityString(R.plurals.mb_settings_messages, 100, "100")).performClick()

        assertEquals(
            listOf(MemoryBooksSettingChange.Count(AutoMemoryCount.Tokens), MemoryBooksSettingChange.AutoMessages(100)),
            changes
        )
    }

    @Test
    fun hideSheet_picksAMode() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup(), picker = MemoryBooksPicker.Hide))
        composeRule.onNodeWithText(text(R.string.mb_settings_hide_last)).performClick()
        assertEquals(listOf(MemoryBooksSettingChange.Hide(HideAfterMemory.LastMemoryOnly)), changes)
    }

    @Test
    fun loadFailed_offersRetry() {
        show(MemoryBooksSettingsUiState.LoadFailed)
        composeRule.onNodeWithText(text(R.string.mb_settings_load_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_retry)).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun memoryBooksOff_offersFullSillyTavern() {
        show(MemoryBooksSettingsUiState.Off)
        composeRule.onNodeWithText(text(R.string.mb_settings_off)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_open_full)).performClick()
        assertEquals(1, fullSillyTavern)
    }

    @Test
    fun memoryPromptsRowShowsTheCount_andOpensThePrompts() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup(), promptCount = 11))
        composeRule.onNodeWithText(context.resources.getQuantityString(R.plurals.mb_settings_prompts_status, 11, 11))
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_prompts)).performClick()
        assertEquals(1, promptTaps)
    }

    @Test
    fun sidePromptsRowShowsHowManyAreOn_andOpensTheSidePrompts() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup(), sidePromptsOn = 2))
        composeRule.onNodeWithText(context.resources.getQuantityString(R.plurals.mb_settings_side_prompts_status, 2, 2))
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_side_prompts)).performClick()
        assertEquals(1, sideTaps)
    }

    @Test
    fun sidePromptsRowSaysAllOff() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup(), sidePromptsOn = 0))
        composeRule.onNodeWithText(text(R.string.mb_settings_side_prompts_status_none)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sidePromptsRowHasItsPlainLineBeforeTheRead() {
        show(MemoryBooksSettingsUiState.Ready(previewSetup(), sidePromptsOn = null))
        composeRule.onNodeWithText(text(R.string.mb_settings_side_prompts_status_unknown)).performScrollTo().assertIsDisplayed()
    }
}
