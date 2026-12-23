package com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReloadWait
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptList
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class SidePromptsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private val opened = mutableListOf<String>()
    private val switched = mutableListOf<Pair<String, Boolean>>()
    private var retries = 0
    private var fullTaps = 0
    private var restoreTaps = 0
    private var dismissTaps = 0
    private var confirmedRestores = 0
    private var pageRetries = 0

    private fun show(state: SidePromptsUiState, reload: PromptReload = PromptReload.Idle) = composeRule.setContent {
        TravelingTavernTheme {
            SidePromptsContent(
                uiState = state,
                reload = reload,
                actions = SidePromptsActions(
                    onRetry = { retries++ },
                    onRetryPage = { pageRetries++ },
                    onOpen = { opened += it.key },
                    onSwitch = { prompt: SidePrompt, on: Boolean -> switched += prompt.key to on },
                    onOpenFullSillyTavern = { fullTaps++ },
                    onRestore = { restoreTaps++ },
                    onDismissReset = { dismissTaps++ },
                    onConfirmRestore = { confirmedRestores++ }
                )
            )
        }
    }

    @Test
    fun eachRowSaysWhenItRuns_andOnlyOnesThatRunByThemselvesHaveASwitchAndTheModelLine() {
        show(SidePromptsUiState.Ready(previewSidePrompts()))

        composeRule.onNodeWithText(text(R.string.mb_side_runs_after_memory)).assertIsDisplayed()
        composeRule.onNodeWithText(context.resources.getQuantityString(R.plurals.mb_side_runs_every, 25, 25)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_side_runs_by_hand)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_side_assistance)).assertIsDisplayed()
        assertEquals(2, composeRule.onAllNodesWithText(text(R.string.mb_model_on_its_own)).fetchSemanticsNodes().size)
        composeRule.onNodeWithContentDescription(text(R.string.mb_side_switch, "Plotpoints")).assertIsOn()
        composeRule.onNodeWithContentDescription(text(R.string.mb_side_switch, "Weather")).assertIsOff()
        composeRule.onNodeWithContentDescription(text(R.string.mb_side_switch, "Notes")).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(text(R.string.mb_side_switch, "Memory Assistance")).assertDoesNotExist()
    }

    @Test
    fun theSwitchAndARowTapCallBack_butMemoryAssistanceDoesntOpen() {
        show(SidePromptsUiState.Ready(previewSidePrompts()))

        composeRule.onNodeWithContentDescription(text(R.string.mb_side_switch, "Weather")).performClick()
        composeRule.onNodeWithText("Notes").performClick()
        composeRule.onNodeWithText("Memory Assistance").performClick()

        assertEquals(listOf("weather" to true), switched)
        assertEquals(listOf("notes"), opened)
    }

    @Test
    fun aSwitchSavingShowsTheStateAskedFor_andEverySwitchWaits() {
        show(SidePromptsUiState.Ready(previewSidePrompts(), switching = "weather" to true, working = true))

        composeRule.onNodeWithContentDescription(text(R.string.mb_side_switch, "Weather")).assertIsOn().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(text(R.string.mb_side_switch, "Plotpoints")).assertIsNotEnabled()
    }

    @Test
    fun theSetsLineShowsOnlyWhenTheFileHasSets() {
        show(SidePromptsUiState.Ready(previewSidePrompts(hasSets = true)))
        composeRule.onNodeWithText(text(R.string.mb_side_sets_note)).assertIsDisplayed()
    }

    @Test
    fun noSetsLineWithoutSets() {
        show(SidePromptsUiState.Ready(previewSidePrompts()))
        composeRule.onNodeWithText(text(R.string.mb_side_sets_note)).assertDoesNotExist()
    }

    @Test
    fun anUncheckedVersionSaysSo_andItsSwitchesWait() {
        show(SidePromptsUiState.Ready(previewSidePrompts(writable = false)))
        composeRule.onNodeWithText(text(R.string.mb_side_unchecked)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.mb_side_switch, "Plotpoints")).assertIsNotEnabled()
    }

    @Test
    fun theResetBannerRestoresAfterAConfirm_andDismisses() {
        val notice = PromptResetNotice(Instant.parse("2026-12-20T15:30:00Z"))
        show(SidePromptsUiState.Ready(previewSidePrompts(), reset = notice, confirmRestore = true))

        composeRule.onNodeWithText(text(R.string.mb_side_restore_title)).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.mb_prompts_restore)) and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, confirmedRestores)
    }

    @Test
    fun theResetBannerButtonsCallBack() {
        val notice = PromptResetNotice(Instant.parse("2026-12-20T15:30:00Z"))
        show(SidePromptsUiState.Ready(previewSidePrompts(), reset = notice))

        composeRule.onNodeWithText(text(R.string.mb_prompts_restore)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_prompts_reset_dismiss)).performClick()
        assertEquals(listOf(1, 1), listOf(restoreTaps, dismissTaps))
    }

    @Test
    fun anErrorPageShowsTheServerBanner_RetryReloadsThePage() {
        show(SidePromptsUiState.ServerError(PageError.Unreachable))
        composeRule.onNodeWithText(text(R.string.banner_unreachable)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.webview_retry)).performClick()
        assertEquals(1, pageRetries)
        assertEquals(0, retries)
    }

    @Test
    fun theReloadLineShowsWhileItWaits() {
        show(SidePromptsUiState.Ready(previewSidePrompts()), reload = PromptReload.Waiting(PromptReloadWait.Reply))
        composeRule.onNodeWithText(text(R.string.mb_prompt_reload_reply)).assertIsDisplayed()
    }

    @Test
    fun unreadableAndOffOpenFullSillyTavern_andAFailedReadRetries() {
        show(SidePromptsUiState.Unreadable)
        composeRule.onNodeWithText(text(R.string.mb_side_unreadable)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_open_full)).performClick()
        assertEquals(1, fullTaps)
    }

    @Test
    fun aFailedReadOffersRetry() {
        show(SidePromptsUiState.LoadFailed)
        composeRule.onNodeWithText(text(R.string.mb_side_load_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_retry)).performClick()
        assertEquals(1, retries)
    }

    private fun named(key: String, name: String, writable: Boolean = true, hasSets: Boolean = false) = SidePromptList(
        listOf(SidePrompt(key, name, enabled = false, prompt = "Text", responseFormat = "")),
        writable = writable,
        hasSets = hasSets
    )

    @Test
    fun aPromptNamedLikeTheSetsNoteShowsWithIt() {
        show(SidePromptsUiState.Ready(named("sets", "Sets", hasSets = true)))

        composeRule.onNodeWithText(text(R.string.mb_side_sets_note)).assertIsDisplayed()
        composeRule.onNodeWithText("Sets").assertIsDisplayed()
    }

    @Test
    fun aPromptNamedLikeTheRestoreNoticeShowsWithIt() {
        val notice = PromptResetNotice(Instant.parse("2026-12-20T15:30:00Z"))
        show(SidePromptsUiState.Ready(named("reset", "Reset"), reset = notice))

        composeRule.onNodeWithText(text(R.string.mb_prompts_restore)).assertIsDisplayed()
        composeRule.onNodeWithText("Reset").assertIsDisplayed()
    }

    @Test
    fun aPromptNamedLikeTheUncheckedNoticeShowsWithIt() {
        show(SidePromptsUiState.Ready(named("unchecked", "Unchecked", writable = false)))

        composeRule.onNodeWithText(text(R.string.mb_side_unchecked)).assertIsDisplayed()
        composeRule.onNodeWithText("Unchecked").assertIsDisplayed()
    }
}
