package com.tiffles.travelingtavern.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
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

@RunWith(AndroidJUnit4::class)
class StuckPageBannerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun saysItIsStuckAndRefreshCallsBack() {
        var refreshes = 0
        composeRule.setContent { TravelingTavernTheme { StuckPageBanner(StuckPage.ReplySave, onRefresh = { refreshes++ }) } }

        composeRule.onNodeWithText(string(R.string.banner_reply_save_stuck)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.banner_reply_save_stuck_detail)).assertIsDisplayed()
        assertEquals(0, refreshes)
        composeRule.onNodeWithText(string(R.string.lease_refresh)).performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun aChatThatDidNotLoad_saysSo() {
        composeRule.setContent { TravelingTavernTheme { StuckPageBanner(StuckPage.ChatNotLoaded, onRefresh = {}) } }

        composeRule.onNodeWithText(string(R.string.banner_chat_not_loaded)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.banner_chat_not_loaded_detail)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.banner_reply_save_stuck)).assertDoesNotExist()
    }
}
