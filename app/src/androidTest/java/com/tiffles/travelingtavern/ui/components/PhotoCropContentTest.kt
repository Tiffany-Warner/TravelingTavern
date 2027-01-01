package com.tiffles.travelingtavern.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoCropContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun show(image: CropImage?, loadFailed: Boolean = false) {
        composeRule.setContent {
            TravelingTavernTheme {
                PhotoCropContent(
                    image = image,
                    loadFailed = loadFailed,
                    frameAspect = 4f / 3f,
                    frame = CropFrame(),
                    onFrameUpdate = {},
                    onUse = { calls += "use" },
                    onCancel = { calls += "cancel" }
                )
            }
        }
    }

    @Test
    fun useIsDisabledWhileThePictureLoads() {
        show(image = null)

        composeRule.onNodeWithText(string(R.string.crop_use)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.crop_cancel)).assertIsEnabled()
    }

    @Test
    fun aPictureThatWontOpenSaysSoAndCanOnlyBeCancelled() {
        show(image = null, loadFailed = true)

        composeRule.onNodeWithText(string(R.string.crop_load_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.crop_use)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.crop_cancel)).performClick()
        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun aLoadedPictureShowsTheCropAreaAndUseReportsIt() {
        show(image = CropImage(ColorPainter(Color.Gray), aspectRatio = 3f / 4f))

        composeRule.onNodeWithContentDescription(string(R.string.crop_area_description)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.crop_use)).assertIsEnabled().performClick()
        assertEquals(listOf("use"), calls)
    }
}
