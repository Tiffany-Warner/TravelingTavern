package com.tiffles.travelingtavern.ui.characters.pictures

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.ui.settings.pictures.PictureSettingsActions
import com.tiffles.travelingtavern.ui.settings.pictures.PictureSettingsContent
import com.tiffles.travelingtavern.ui.settings.pictures.PictureSettingsUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The choices about pictures that are saved at the tap: a character's switch, and who sets up a selfie. */
@RunWith(AndroidJUnit4::class)
class CharacterPicturesContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any?>()

    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))
    private fun show(content: @Composable () -> Unit) = composeRule.setContent { TravelingTavernTheme { content() } }

    private val ivy = CharacterPicturesUiState(name = "Ivy", isLoading = false)
    private val actions = CharacterPicturesActions(onSendsWhenAsked = { calls += it }, onOpenLooks = { calls += "looks" })

    private fun showPictures(state: CharacterPicturesUiState) = show { CharacterPicturesContent(state, actions) }

    @Test
    fun theSwitchAndLooks_reportTheirTaps() {
        showPictures(ivy.copy(looks = "Curly red hair"))
        text(R.string.character_picture_settings).assertIsDisplayed()
        text(R.string.character_pictures_send_detail, "Ivy").assertIsDisplayed()
        text(R.string.character_pictures_send).assertIsOff().performClick()
        composeRule.onNodeWithText("Curly red hair").performScrollTo().performClick()
        assertEquals(listOf<Any?>(true, "looks"), calls)
    }

    @Test
    fun emptyLooks_isOptional() {
        showPictures(ivy)
        text(R.string.looks_optional).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aSwitchThatWasNotSaved_saysSo() {
        showPictures(ivy.copy(problem = PictureChange.Failed))
        text(R.string.voice_save_failed).assertIsDisplayed()
    }

    @Test
    fun whoSetsUpASelfie_isOneOfThree_andOffWhileItSaves() {
        show {
            PictureSettingsContent(
                PictureSettingsUiState.Content(PictureSettings(selfieSetup = SelfieSetup.ChatAiChecked)),
                PictureSettingsActions(onSelfieSetup = { calls += it })
            )
        }
        text(R.string.pictures_setup_check).performScrollTo().assertIsSelected()
        text(R.string.pictures_setup_me).performScrollTo().performClick()
        assertEquals(listOf<Any?>(SelfieSetup.Myself), calls)
    }

    @Test
    fun whileSaving_theTapShows_andNothingElseCanBePicked() {
        show { PictureSettingsContent(PictureSettingsUiState.Content(PictureSettings(), savingSetup = SelfieSetup.Myself), PictureSettingsActions()) }
        text(R.string.pictures_setup_me).performScrollTo().assertIsSelected()
        text(R.string.pictures_setup_ai).performScrollTo().assertIsNotEnabled()
    }
}
