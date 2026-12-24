package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import java.time.Instant
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPromptList
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReloadWait
import com.tiffles.travelingtavern.ui.settings.memorybooks.previewSetup
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryPromptsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private val list = previewPrompts()
    private val archivist = list.prompts[0]
    private val opened = mutableListOf<MemoryPrompt>()
    private val picked = mutableListOf<Pair<MemoryPrompt, PromptAction>>()
    private var newTaps = 0
    private var confirmed = 0
    private var retries = 0
    private var fullTaps = 0
    private var restoreTaps = 0
    private var dismissTaps = 0
    private var confirmedRestores = 0
    private var pageRetries = 0
    private var serverTaps = 0

    private fun show(state: PromptsUiState, reload: PromptReload = PromptReload.Idle) = composeRule.setContent {
        TravelingTavernTheme {
            MemoryPromptsContent(
                uiState = state,
                reload = reload,
                actions = PromptsActions(
                    onRetry = { retries++ },
                    onRetryPage = { pageRetries++ },
                    onOpenServerSettings = { serverTaps++ },
                    onOpen = { opened += it },
                    onAction = { prompt, action -> picked += prompt to action },
                    onNew = { newTaps++ },
                    onConfirm = { confirmed++ },
                    onOpenFullSillyTavern = { fullTaps++ },
                    onRestore = { restoreTaps++ },
                    onDismissReset = { dismissTaps++ },
                    onConfirmRestore = { confirmedRestores++ }
                )
            )
        }
    }

    private fun ready() = PromptsUiState.Ready(list, previewSetup().profiles)

    @Test
    fun anErrorPageShowsTheServerBanner_RetryReloadsThePage() {
        show(PromptsUiState.ServerError(PageError.Unreachable))
        composeRule.onNodeWithText(context.getString(R.string.banner_unreachable)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.webview_retry)).performClick()
        assertEquals(1, pageRetries)
        assertEquals(0, retries)
    }

    @Test
    fun eachRowShowsItsFirstLineAndUsers_aBuiltinWithoutTextSaysSo() {
        show(ready())
        composeRule.onNodeWithText("Archivist").assertIsDisplayed()
        composeRule.onNodeWithText("You are a careful archivist.").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompts_used_by_one, "Main")).assertIsDisplayed()
        composeRule.onNodeWithText(context.resources.getQuantityString(R.plurals.mb_prompts_used_by_many, 2, 2)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompts_builtin_unchanged)).assertIsDisplayed()
    }

    @Test
    fun aTapOpensThePrompt_aBuiltinWithoutTextDoesNotOpen() {
        show(ready())
        composeRule.onNodeWithText("Archivist").performClick()
        composeRule.onNodeWithText("Minimal").performClick()
        assertEquals(listOf(archivist), opened)
    }

    @Test
    fun theMenuOffersDuplicateUseAndDelete() {
        show(ready())
        composeRule.onNodeWithContentDescription(text(R.string.mb_prompts_more, "Archivist")).performClick()
        composeRule.onNodeWithText(text(R.string.mb_prompts_use_in_profile)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompts_duplicate)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompts_delete)).performClick()
        assertEquals(listOf(archivist to PromptAction.Delete), picked)
    }

    @Test
    fun anEditedBuiltinOffersResetToOriginal() {
        show(ready())
        composeRule.onNodeWithContentDescription(text(R.string.mb_prompts_more, "Summary")).performClick()
        composeRule.onNodeWithText(text(R.string.mb_prompts_reset)).performClick()
        assertEquals(listOf(list.prompts[1] to PromptAction.Reset), picked)
    }

    @Test
    fun newPromptIsTheOneFilledButton() {
        show(ready())
        composeRule.onNodeWithText(text(R.string.mb_prompts_new)).performClick()
        assertEquals(1, newTaps)
    }

    @Test
    fun anUncheckedVersionSaysSo_withoutNewPrompt() {
        show(PromptsUiState.Ready(previewPrompts(writable = false)))
        composeRule.onNodeWithText(text(R.string.mb_prompts_unchecked)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompts_new)).assertDoesNotExist()
    }

    @Test
    fun deletingAUsedPromptNamesTheProfileThatFallsBack() {
        show(ready().copy(confirm = PromptConfirm.Delete(archivist)))
        composeRule.onNodeWithText(text(R.string.mb_prompts_delete_used_one, "Main")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompts_delete_confirm)).performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun deletingAnUnusedPromptSaysNoProfileUsesIt() {
        show(ready().copy(confirm = PromptConfirm.Delete(archivist.copy(usedBy = emptyList()))))
        composeRule.onNodeWithText(text(R.string.mb_prompts_delete_unused)).assertIsDisplayed()
    }

    @Test
    fun resetAsksWithAPlainConfirm() {
        show(ready().copy(confirm = PromptConfirm.Reset(list.prompts[1])))
        composeRule.onNodeWithText(text(R.string.mb_prompts_reset_message)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompts_reset_confirm)).performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun whileWorkingTheMenusAreOff() {
        show(ready().copy(working = true))
        composeRule.onNodeWithContentDescription(text(R.string.mb_prompts_more, "Archivist")).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.mb_prompts_new)).assertIsNotEnabled()
    }

    @Test
    fun unreadableOffersFullSillyTavern() {
        show(PromptsUiState.Unreadable)
        composeRule.onNodeWithText(text(R.string.mb_prompts_unreadable)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_settings_open_full)).performClick()
        assertEquals(1, fullTaps)
    }

    @Test
    fun loadFailedOffersRetry() {
        show(PromptsUiState.LoadFailed)
        composeRule.onNodeWithText(text(R.string.mb_settings_retry)).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun aWaitingReloadShowsAboveNewPrompt() {
        show(ready(), PromptReload.Waiting(PromptReloadWait.Edit))
        composeRule.onNodeWithText(text(R.string.mb_prompt_reload_edit)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompts_new)).assertIsDisplayed()
    }

    @Test
    fun aParkedPageSaysTheTextIsUsedAtItsNextLoad() {
        show(ready(), PromptReload.NextLoad)
        composeRule.onNodeWithText(text(R.string.mb_prompt_reload_next_load)).assertIsDisplayed()
    }

    private val notice = PromptResetNotice(Instant.parse("2026-12-19T09:00:00Z"))

    @Test
    fun aResetShowsTheBanner_RestoreAndDismissReachTheirCallbacks() {
        show(ready().copy(reset = notice))
        composeRule.onNodeWithText("Memory Books reset its prompts.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.mb_prompts_restore)).performClick()
        composeRule.onNodeWithText(text(R.string.mb_prompts_reset_dismiss)).performClick()
        assertEquals(1, restoreTaps)
        assertEquals(1, dismissTaps)
    }

    @Test
    fun aVersionTheAppMayNotWriteKeepsRestoreOff() {
        show(PromptsUiState.Ready(previewPrompts(writable = false), reset = notice))
        composeRule.onNodeWithText(text(R.string.mb_prompts_restore)).assertIsNotEnabled()
    }

    @Test
    fun theRestoreConfirmSaysWhatHappens_itsRestoreConfirms() {
        show(ready().copy(reset = notice, confirmRestore = true))
        composeRule.onNodeWithText(text(R.string.mb_prompts_restore_message)).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.mb_prompts_restore)) and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, confirmedRestores)
    }

    @Test
    fun aPromptNamedLikeTheRestoreNoticeShowsWithIt() {
        val prompts = MemoryPromptList(listOf(MemoryPrompt("reset", "Reset", "Text")), writable = true)
        show(PromptsUiState.Ready(prompts, reset = PromptResetNotice(Instant.parse("2026-12-20T15:30:00Z"))))

        composeRule.onNodeWithText(text(R.string.mb_prompts_restore)).assertIsDisplayed()
        composeRule.onNodeWithText("Reset").assertIsDisplayed()
    }

    @Test
    fun aPromptNamedLikeTheUncheckedNoticeShowsWithIt() {
        show(PromptsUiState.Ready(MemoryPromptList(listOf(MemoryPrompt("unchecked", "Unchecked", "Text")), writable = false)))

        composeRule.onNodeWithText(text(R.string.mb_prompts_unchecked)).assertIsDisplayed()
        composeRule.onNodeWithText("Unchecked").assertIsDisplayed()
    }
}
