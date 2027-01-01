package com.tiffles.travelingtavern.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
class EditorConnectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()

    @Test
    fun whileThePageCouldntBeLoaded_theBannerShowsAboveTheEditor_andItsButtonsWork() {
        var error by mutableStateOf<PageError?>(PageError.Unreachable)
        composeRule.setContent {
            TravelingTavernTheme {
                EditorConnectionContent(
                    error = error,
                    onRetry = { calls += "retry" },
                    onOpenServerSettings = { calls += "settings" },
                    onOpenFullSillyTavern = {}
                ) { Text("What was typed") }
            }
        }

        composeRule.onNodeWithText("What was typed").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.banner_unreachable)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.webview_retry)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.webview_server_settings)).performClick()
        assertEquals(listOf("retry", "settings"), calls)

        error = null
        composeRule.onNodeWithText(context.getString(R.string.banner_unreachable)).assertDoesNotExist()
        composeRule.onNodeWithText("What was typed").assertIsDisplayed()
    }
}
