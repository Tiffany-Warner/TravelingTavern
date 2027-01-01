package com.tiffles.travelingtavern.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectionBannerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun setupNeededOffersOnlyFullSillyTavern() {
        var opened = false
        composeRule.setContent {
            TravelingTavernTheme {
                ConnectionBanner(
                    error = PageError.SetupNeeded,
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
    fun blockedLocalNetworkOffersToAllowItAndServerSettings() {
        var opened = false
        composeRule.setContent {
            TravelingTavernTheme {
                ConnectionBanner(
                    error = PageError.LocalNetworkBlocked,
                    onRetry = {},
                    onOpenServerSettings = { opened = true },
                    onOpenFullSillyTavern = {}
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.banner_local_network_blocked)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.local_network_allow)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.webview_server_settings)).performClick()
        assertEquals(true, opened)
    }
}
