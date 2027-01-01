package com.tiffles.travelingtavern.ui.chat.pictures.large

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Base64
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.ShownPicture
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** A picture shown large: its arrows, its menu and the dialog. */
@RunWith(AndroidJUnit4::class)
class LargePictureContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any?>()

    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))
    private fun icon(id: Int) = composeRule.onNodeWithContentDescription(string(id))
    private fun show(content: @Composable () -> Unit) = composeRule.setContent { TravelingTavernTheme { content() } }

    private fun showPicture(index: Int, count: Int, change: LargePictureUiState.() -> LargePictureUiState = { this }) {
        val picture = OpenPicture(ChatRef("Ivy.png", "Ivy - 1"), "d1", "Ivy", index, List(count) { ShownPicture("p$it", "", "A red boat $it") }, messageId = 4, isHidden = false)
        show {
            LargePictureContent(
                state = LargePictureUiState(picture).change(),
                actions = LargePictureActions(
                    onBack = { calls += "back" },
                    onPrevious = { calls += "previous" },
                    onNext = { calls += "next" },
                    onSave = { calls += "save" },
                    onCopy = { calls += "copy" },
                    onToggleHidden = { calls += "hide" },
                    onChange = { calls += "change" },
                    onAskToDelete = { calls += "ask" },
                    onDelete = { calls += "delete" },
                    onKeep = { calls += "keep" }
                )
            )
        }
    }

    @Test
    fun onePicture_hasNoArrows_andEveryButtonWorks() {
        showPicture(index = 0, count = 1)
        icon(R.string.large_picture_next).assertDoesNotExist()
        composeRule.onNodeWithText("A red boat 0").performScrollTo().assertIsDisplayed()
        icon(R.string.large_picture_save).performClick()
        icon(R.string.chat_action_hide).performClick()
        icon(R.string.chat_more).performClick()
        text(R.string.large_picture_copy).performClick()
        icon(R.string.chat_more).performClick()
        text(R.string.large_picture_delete).performClick()
        text(R.string.large_picture_change).performScrollTo().performClick()
        icon(R.string.chat_back).performClick()
        assertEquals(listOf<Any?>("save", "hide", "copy", "ask", "change", "back"), calls)
    }

    @Test
    fun aDeletedPicture_saysSo_withoutRetry() {
        show { NotLoaded(isGone = true, onRetry = { calls += "retry" }) }
        text(R.string.large_picture_gone).assertIsDisplayed()
        text(R.string.large_picture_retry).assertDoesNotExist()
    }

    @Test
    fun aPictureThatDidNotLoad_canBeTriedAgain() {
        show { NotLoaded(isGone = false, onRetry = { calls += "retry" }) }
        text(R.string.large_picture_not_loaded).assertIsDisplayed()
        text(R.string.large_picture_retry).performClick()
        assertEquals(listOf<Any?>("retry"), calls)
    }

    @Test
    fun threePictures_sayWhichOneShows() {
        showPicture(index = 1, count = 3)
        text(R.string.large_picture_number, 2, 3).assertIsDisplayed()
        text(R.string.large_picture_shows).assertIsDisplayed()
        icon(R.string.large_picture_previous).performClick()
        icon(R.string.large_picture_next).performClick()
        assertEquals(listOf<Any?>("previous", "next"), calls)
    }

    @Test
    fun theLastPicture_hasNoNext() {
        showPicture(index = 2, count = 3)
        icon(R.string.large_picture_next).assertIsNotEnabled()
        icon(R.string.large_picture_previous).assertIsEnabled()
    }

    @Test
    fun turnedSideways_thePictureLeavesRoomForTheRest() {
        composeRule.setContent {
            TravelingTavernTheme {
                LargePictureContent(
                    state = LargePictureUiState(OpenPicture(ChatRef("Ivy.png", "Ivy - 1"), "d1", "Ivy", 1, List(3) { ShownPicture("p$it", "", "A red boat $it") }, messageId = 4, isHidden = false)),
                    actions = LargePictureActions(),
                    modifier = Modifier.requiredSize(width = 400.dp, height = 320.dp)
                )
            }
        }
        icon(R.string.large_picture_next).assertIsDisplayed()
        composeRule.onNodeWithText("A red boat 1").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aHiddenPicture_saysSo_andCanBeShownAgain() {
        showPicture(index = 0, count = 1) { copy(picture = picture.copy(isHidden = true)) }
        icon(R.string.chat_action_hide).assertDoesNotExist()
        text(R.string.large_picture_read).assertDoesNotExist()
        text(R.string.large_picture_hidden).performScrollTo().assertIsDisplayed()
        icon(R.string.chat_action_show).performClick()
        assertEquals(listOf<Any?>("hide"), calls)
    }

    @Test
    fun whileHiding_theButtonIsOff() {
        showPicture(index = 0, count = 1) { copy(isHiding = true) }
        icon(R.string.chat_action_hide).assertIsNotEnabled()
    }

    @Test
    fun whileSaving_saveIsOff() {
        showPicture(index = 0, count = 1) { copy(isTaking = true) }
        icon(R.string.large_picture_save).assertIsNotEnabled()
    }

    @Test
    fun theDialog_deletesOnlyWithDelete() {
        showPicture(index = 0, count = 1) { copy(asksToDelete = true) }
        text(R.string.large_picture_delete_title).assertIsDisplayed()
        text(R.string.large_picture_delete_message).assertIsDisplayed()
        text(R.string.large_picture_delete).performClick()
        assertEquals(listOf<Any?>("delete"), calls)
    }

    /** A red picture with a green edge: the edge at the left of the screen says how much of it shows. */
    @Test
    fun twoFingersZoom_andOneFingerThenMovesItToItsEdge() {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "zoom-test.png")
        val bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.GREEN)
            drawRect(40f, 40f, 360f, 360f, Paint().apply { color = Color.RED })
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        try {
            showPicture(index = 0, count = 1) { copy(picture = picture.copy(pictures = listOf(ShownPicture("p0", dataUri(file), "A red boat")))) }
            val picture = composeRule.onNodeWithContentDescription(string(R.string.large_picture_from, "Ivy", "A red boat"))
            composeRule.waitUntil(5_000) { isLeftEdge(green = true) }
            picture.performTouchInput {
                pinch(center - Offset(40f, 0f), center - Offset(width / 3f, 0f), center + Offset(40f, 0f), center + Offset(width / 3f, 0f))
            }
            composeRule.waitUntil(5_000) { isLeftEdge(green = false) }
            repeat(4) { picture.performTouchInput { swipeRight() } }
            composeRule.waitUntil(5_000) { isLeftEdge(green = true) }
        } finally {
            file.delete()
        }
    }

    /** Whether the left end of the picture's middle row is [green]; the picture is square and starts under the top bar (portrait). */
    private fun isLeftEdge(green: Boolean): Boolean {
        val map = composeRule.onRoot().captureToImage().toPixelMap()
        val pixel = map[3, map.width / 2 + 200]
        return if (green) pixel.green > 0.8f && pixel.red < 0.2f else pixel.red > 0.8f && pixel.green < 0.2f
    }

    /** The picture as text: Coil can't open a file: address on Windows. */
    private fun dataUri(file: File): String = "data:image/png;base64," + Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
}
