package com.tiffles.travelingtavern.ui.characters.create.picture

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.OwnPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureFailure
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import com.tiffles.travelingtavern.ui.components.PictureOptions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class GeneratePictureContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any>()
    private val profile = PictureProfile("a", "Portraits", PictureService.OpenRouter, PictureModel("m", "M", takesPortrait = true))
    private val filledIn = GeneratePictureUiState(isOpen = true, shows = "A baker", style = "Ink", profiles = listOf(profile), profile = profile)

    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))

    private fun jpeg() = ByteArrayOutputStream().also {
        Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it)
    }.toByteArray()

    private fun show(state: GeneratePictureUiState, hasDescription: Boolean = true, fontScale: Float = 1f) = composeRule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            TravelingTavernTheme {
                GeneratePictureContent(
                    state,
                    hasDescription,
                    GeneratePictureActions(
                        onBack = { calls += "back" },
                        onShows = { calls += it },
                        onStyle = { calls += it },
                        onWrite = { calls += "write" },
                        onReplace = { calls += "replace" },
                        onStopWriting = { calls += "stop writing" },
                        onMake = { calls += "make" },
                        onStop = { calls += "stop" },
                        onPrevious = { calls += "previous" },
                        onNext = { calls += "next" },
                        onShowPictures = { calls += "pictures" },
                        onUse = { calls += "use" },
                        onLeave = { calls += "leave" },
                        onCloseDialog = { calls += "close" }
                    )
                )
            }
        }
    }

    private fun showOptions(onGenerate: (() -> Unit)?) = composeRule.setContent {
        TravelingTavernTheme { PictureOptions(isWorking = false, onChoosePhoto = {}, onBrowseFiles = {}, onGenerate = onGenerate) }
    }

    @Test
    fun pictureSheet_withPicturesSetUp_hasTheRow() {
        showOptions { calls += "generate" }
        text(R.string.own_picture_title).assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("generate"), calls) }
    }

    @Test
    fun pictureSheet_withoutAProfile_hasNoRow() {
        showOptions(null)
        text(R.string.own_picture_title).assertDoesNotExist()
    }

    @Test
    fun fields_canBeFilledIn_andOneTapMakesAPicture() {
        show(filledIn)
        composeRule.onNode(hasSetTextAction() and hasText("A baker")).performTextReplacement("A sailor")
        composeRule.onNode(hasSetTextAction() and hasText("Ink")).performScrollTo().performTextReplacement("Oil")
        text(R.string.looks_write).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Portraits", substring = true).performScrollTo().assertIsDisplayed()
        text(R.string.own_picture_show_made).assertDoesNotExist()
        text(R.string.make_picture_cost_service).assertIsDisplayed()
        text(R.string.make_picture_make).assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("A sailor", "Oil", "write", "make"), calls) }
    }

    @Test
    fun withoutAText_nothingCanBeMade_andWithoutADescription_nothingWritten() {
        show(filledIn.copy(shows = ""), hasDescription = false)
        text(R.string.make_picture_make).assertIsNotEnabled()
        text(R.string.looks_write).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun whileTheChatMakesAPicture_orWithoutAModel_itSaysSo() {
        show(filledIn.copy(isBusy = true, blocker = DraftBlocker.NotConnected))
        text(R.string.make_picture_busy).assertIsDisplayed()
        text(R.string.make_picture_make).assertIsNotEnabled()
        text(R.string.looks_write).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun aRefusal_showsTheServicesWords_atTheLargestFont() {
        show(filledIn.copy(failure = OwnPictureFailure.Refused("<b>No credit</b>", isMute = false)), fontScale = 2f)
        text(R.string.own_picture_refused).assertIsDisplayed()
        text(R.string.own_picture_service_said, "<b>No credit</b>").performScrollTo().assertIsDisplayed()
        text(R.string.own_picture_may_charge).performScrollTo().assertIsDisplayed()
        text(R.string.own_picture_try_again).assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("make"), calls) }
    }

    @Test
    fun aLostPicture_mayHaveCostSomething() {
        show(filledIn.copy(failure = OwnPictureFailure.Unknown(isLate = false)))
        text(R.string.own_picture_lost).assertIsDisplayed()
        text(R.string.own_picture_unknown).assertIsDisplayed()
    }

    @Test
    fun whileItIsMade_onlyStopShows() {
        show(filledIn.copy(making = PictureInMaking("a", isSlow = true)))
        text(R.string.own_picture_slow).assertIsDisplayed()
        text(R.string.make_picture_make).assertDoesNotExist()
        text(R.string.own_picture_stop).performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("stop"), calls) }
    }

    @Test
    fun theQuestionBeforeStopping() {
        show(filledIn.copy(making = PictureInMaking("a"), dialog = GeneratePictureDialog.StopMaking))
        text(R.string.own_picture_stop_message).assertIsDisplayed()
        text(R.string.own_picture_keep_going).performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("close"), calls) }
    }

    @Test
    fun theQuestionBeforeLeavingThePictures() {
        show(filledIn.copy(pictures = listOf(OwnPicture(jpeg())), dialog = GeneratePictureDialog.LeavePictures))
        text(R.string.own_picture_leave_title).assertIsDisplayed()
        text(R.string.own_picture_leave_message).assertIsDisplayed()
        text(R.string.own_picture_keep_them).performClick()
        text(R.string.own_picture_leave).performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("close", "leave"), calls) }
    }

    @Test
    fun onePicture_hasNoArrows() {
        show(filledIn.copy(pictures = listOf(OwnPicture(jpeg())), index = 0))
        composeRule.onNodeWithContentDescription(string(R.string.own_picture_made)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.large_picture_next)).assertDoesNotExist()
        text(R.string.own_picture_try_again_cost).performScrollTo().assertIsDisplayed()
        text(R.string.own_picture_try_again).performScrollTo().performClick()
        text(R.string.own_picture_use).performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("make", "use"), calls) }
    }

    @Test
    fun threePictures_haveArrows() {
        show(filledIn.copy(pictures = List(3) { OwnPicture(jpeg()) }, index = 1))
        text(R.string.large_picture_number, 2, 3).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.large_picture_previous)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.large_picture_next)).performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("previous", "next"), calls) }
    }

    @Test
    fun backAtTheFields_theMadePicturesCanBeOpened() {
        show(filledIn.copy(pictures = listOf(OwnPicture(jpeg()))))
        text(R.string.own_picture_show_made).performClick()
        composeRule.runOnIdle { assertEquals(listOf<Any>("pictures"), calls) }
    }
}
