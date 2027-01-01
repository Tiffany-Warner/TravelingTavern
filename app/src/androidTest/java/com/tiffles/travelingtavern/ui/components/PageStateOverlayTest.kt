package com.tiffles.travelingtavern.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageStateOverlayTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun signInPageOffersOnlyFullSillyTavern() {
        var opened = false
        composeRule.setContent {
            TravelingTavernTheme {
                PageStateOverlay(
                    pageState = PageState.Error(PageError.SignInRequired),
                    onRetry = {},
                    onOpenServerSettings = {},
                    onOpenFullSillyTavern = { opened = true }
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.webview_error_sign_in)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.webview_retry)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.webview_server_settings)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.webview_open_full)).performClick()
        assertEquals(true, opened)
    }

    @Test
    fun aSlowPageOffersRetryAndServerSettings() {
        val tapped = mutableListOf<String>()
        composeRule.setContent {
            TravelingTavernTheme {
                PageStateOverlay(
                    pageState = PageState.Error(PageError.Slow),
                    onRetry = { tapped += "retry" },
                    onOpenServerSettings = { tapped += "settings" },
                    onOpenFullSillyTavern = {}
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.page_slow)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.webview_retry)).performClick()
        composeRule.onNodeWithText(string(R.string.webview_server_settings)).performClick()
        assertEquals(listOf("retry", "settings"), tapped)
    }

    @Test
    fun setupNeededOffersOnlyFullSillyTavern() {
        var opened = false
        composeRule.setContent {
            TravelingTavernTheme {
                PageStateOverlay(
                    pageState = PageState.Error(PageError.SetupNeeded),
                    onRetry = {},
                    onOpenServerSettings = {},
                    onOpenFullSillyTavern = { opened = true }
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.setup_needed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.webview_retry)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.webview_server_settings)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.webview_open_full)).performClick()
        assertEquals(true, opened)
    }

    @Test
    fun notStartedOffersRetryAndFullSillyTavern() {
        var retried = false
        var opened = false
        composeRule.setContent {
            TravelingTavernTheme {
                PageStateOverlay(
                    pageState = PageState.Error(PageError.NotStarted),
                    onRetry = { retried = true },
                    onOpenServerSettings = {},
                    onOpenFullSillyTavern = { opened = true }
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.webview_error_not_started)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.webview_server_settings)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.webview_retry)).performClick()
        composeRule.onNodeWithText(string(R.string.webview_open_full)).performClick()
        assertEquals(true, retried)
        assertEquals(true, opened)
    }

    @Test
    fun unreachableOffersRetryAndServerSettings() =
        offersRetryAndServerSettings(PageError.Unreachable, string(R.string.connect_result_unreachable))

    @Test
    fun aRefusedLoginOffersRetryAndServerSettings() =
        offersRetryAndServerSettings(PageError.AuthFailed, string(R.string.webview_error_auth_failed))

    private fun offersRetryAndServerSettings(error: PageError, message: String) {
        val calls = mutableListOf<String>()
        composeRule.setContent {
            TravelingTavernTheme {
                PageStateOverlay(
                    pageState = PageState.Error(error),
                    onRetry = { calls += "retry" },
                    onOpenServerSettings = { calls += "server" },
                    onOpenFullSillyTavern = {}
                )
            }
        }

        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.webview_open_full)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.webview_retry)).performClick()
        composeRule.onNodeWithText(string(R.string.webview_server_settings)).performClick()
        assertEquals(listOf("retry", "server"), calls)
    }
}
