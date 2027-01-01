package com.tiffles.travelingtavern.ui.memorybooks.review

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The screen under a review says why nothing was saved, and only then. */
@RunWith(AndroidJUnit4::class)
class MemoryReviewEndNoticeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun aReviewThatWasLostIsToldOnce_andOneThatWasAnsweredIsNot() {
        val snackbar = SnackbarHostState()
        var end by mutableStateOf<ReviewMemoryEnd?>(ReviewMemoryEnd.Done)
        var shown = 0
        composeRule.setContent {
            TravelingTavernTheme {
                SnackbarHost(snackbar)
                MemoryReviewEndNotice(end, snackbar, onShown = {
                    shown++
                    end = null
                })
            }
        }
        composeRule.runOnIdle { assertEquals(1, shown) }
        composeRule.onNodeWithText(context.getString(R.string.memory_review_not_saved)).assertDoesNotExist()

        end = ReviewMemoryEnd.NotSaved
        composeRule.onNodeWithText(context.getString(R.string.memory_review_not_saved)).assertIsDisplayed()
        composeRule.runOnIdle { snackbar.currentSnackbarData?.dismiss() }
        composeRule.runOnIdle { assertEquals(2, shown) }
        composeRule.onNodeWithText(context.getString(R.string.memory_review_not_saved)).assertDoesNotExist()
    }
}
