package com.tiffles.travelingtavern.ui.settings.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Appearance sheet: the marked choice, a tap on each row and the line below them. */
@RunWith(AndroidJUnit4::class)
class AppearanceSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val picked = mutableListOf<Appearance>()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun show(selected: Appearance?) = composeRule.setContent {
        TravelingTavernTheme { AppearanceSheet(selected = selected, onPick = { picked += it }, onDismiss = {}) }
    }

    @Test
    fun marksOnlyTheCurrentChoice_andSaysWhatItCovers() {
        show(Appearance.Light)

        composeRule.onNodeWithText(string(R.string.settings_appearance)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_appearance_light)).assertIsSelected()
        composeRule.onNodeWithText(string(R.string.settings_appearance_same_as_phone)).assertIsNotSelected()
        composeRule.onNodeWithText(string(R.string.settings_appearance_dark)).assertIsNotSelected()
        composeRule.onNodeWithText(string(R.string.settings_appearance_note)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aTapOnEachRowReportsIt() {
        show(selected = null)

        listOf(R.string.settings_appearance_same_as_phone, R.string.settings_appearance_light, R.string.settings_appearance_dark)
            .forEach { composeRule.onNodeWithText(string(it)).performScrollTo().performClick() }
        assertEquals(Appearance.entries, picked)
    }
}
