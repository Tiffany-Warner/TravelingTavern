package com.tiffles.travelingtavern.ui.chat.realtime.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RealTimeInfoSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun assertShown(id: Int, vararg args: Any) =
        composeRule.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)).assertIsDisplayed()

    @Test
    fun saysWhatItDoes_withTheTimeAway_andWhenToTurnItOff() {
        composeRule.setContent { TravelingTavernTheme { RealTimeInfoSheet(characterName = "Haru", onDismiss = {}) } }
        assertShown(R.string.real_time_on)
        assertShown(R.string.real_time_on_info_1)
        assertShown(R.string.real_time_on_info_2, "Haru")
        assertShown(R.string.real_time_on_info_3, "Haru")
        assertShown(R.string.real_time_on_info_4)
    }
}
