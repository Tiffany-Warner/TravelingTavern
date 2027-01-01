package com.tiffles.travelingtavern.ui.fullsillytavern

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Full SillyTavern's own chrome: the title, Back and the first-visit banner. The page itself is the shared WebView. */
@RunWith(AndroidJUnit4::class)
class FullSillyTavernContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private var backs = 0
    private var dismisses = 0
    private var refreshes = 0
    private var fileDismisses = 0

    private fun show(showBanner: Boolean, stuckPage: StuckPage? = null, isFileNotSaved: Boolean = false) {
        composeRule.setContent {
            TravelingTavernTheme {
                FullSillyTavernContent(
                    uiState = FullSillyTavernUiState(showBanner = showBanner, stuckPage = stuckPage, isFileNotSaved = isFileNotSaved),
                    onBack = { backs++ },
                    onDismissBanner = { dismisses++ },
                    onRefreshStuckPage = { refreshes++ },
                    onDismissFileNotSaved = { fileDismisses++ }
                )
            }
        }
    }

    @Test
    fun laterVisitsShowTheTitleWithoutABanner_andBackLeaves() {
        show(showBanner = false)

        composeRule.onNodeWithText(string(R.string.full_sillytavern_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.full_sillytavern_banner)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.banner_reply_save_stuck)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.full_sillytavern_back)).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun firstVisitShowsTheBannerAndItCanBeDismissed() {
        show(showBanner = true)

        composeRule.onNodeWithText(string(R.string.full_sillytavern_banner)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.full_sillytavern_banner_dismiss)).performClick()
        assertEquals(1, dismisses)
    }

    @Test
    fun aFileThatWasNotSavedIsToldAndCanBeDismissed() {
        show(showBanner = false, isFileNotSaved = true)

        composeRule.onNodeWithText(string(R.string.full_sillytavern_file_not_saved)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.full_sillytavern_banner_dismiss)).performClick()
        assertEquals(1, fileDismisses)
    }

    @Test
    fun stuckBannerShowsAndRefreshCallsBack() {
        show(showBanner = false, stuckPage = StuckPage.ReplySave)

        composeRule.onNodeWithText(string(R.string.banner_reply_save_stuck)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.lease_refresh)).performClick()
        assertEquals(1, refreshes)
    }
}
