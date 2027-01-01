package com.tiffles.travelingtavern.ui.gallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.pictures.GalleryPicture
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureActions
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureStatus
import com.tiffles.travelingtavern.ui.components.PicturesProblem
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** A character's gallery: the page in each of its states, and a picture shown large. */
@RunWith(AndroidJUnit4::class)
class GalleryContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any?>()
    private var state by mutableStateOf(GalleryUiState("Ivy"))
    private var isRestarting = false

    private fun pictures(count: Int) = List(count) { GalleryPicture("p$it", "/p$it", "") }
    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))
    private fun icon(id: Int, vararg args: Any) = composeRule.onNodeWithContentDescription(string(id, *args))

    private val content: @Composable () -> Unit = {
        var isKnown by remember { mutableStateOf(!isRestarting) }
        TravelingTavernTheme {
            GalleryContent(
                state = if (isKnown) state else state.copy(open = null),
                actions = GalleryActions(
                    onBack = { calls += "back" },
                    onOpen = {
                        if (state.open != it) calls += it.file
                        state = state.copy(open = it)
                        isKnown = true
                    },
                    onMakePicture = { calls += "make" },
                    onOpenPictureSettings = { calls += "settings" },
                    onRetry = { calls += "retry" }
                ),
                largeActions = LargePictureActions(
                    onBack = { state = state.copy(open = null) },
                    onSave = { calls += "save" },
                    onCopy = { calls += "copy" },
                    onAskToDelete = { calls += "ask" },
                    onDelete = { calls += "delete" },
                    onKeep = { calls += "keep" }
                )
            )
        }
    }

    private fun show(now: GalleryUiState) {
        state = now
        composeRule.setContent(content)
    }

    @Test
    fun beforeTheFirstList_nothingSaysEmptyOrFailed() {
        show(GalleryUiState("Ivy"))
        text(R.string.gallery_title_of, "Ivy").assertIsDisplayed()
        text(R.string.gallery_empty, "Ivy").assertDoesNotExist()
        text(R.string.gallery_failed).assertDoesNotExist()
    }

    @Test
    fun aTap_opensThatPicture() {
        show(GalleryUiState("Ivy", pictures(5)))
        icon(R.string.gallery_picture, 4, 5).performClick()
        text(R.string.large_picture_number, 4, 5).assertIsDisplayed()
        assertEquals(listOf<Any?>("p3"), calls)
    }

    @Test
    fun empty_fromAChat_offersToMakeOne() {
        show(GalleryUiState("Ivy", emptyList(), canMakePicture = true))
        text(R.string.gallery_empty, "Ivy").assertIsDisplayed()
        text(R.string.gallery_make).performClick()
        assertEquals(listOf<Any?>("make"), calls)
    }

    @Test
    fun withPictures_fromAChat_offersToMakeAnother_andTheSettings() {
        show(GalleryUiState("Ivy", pictures(40), canMakePicture = true, hasPictureSettings = true))
        text(R.string.gallery_make).assertIsDisplayed().performClick()
        icon(R.string.character_picture_settings).assertIsDisplayed().performClick()
        assertEquals(listOf<Any?>("make", "settings"), calls)
    }

    @Test
    fun beforePicturesAreSetUp_theSettingsAreMissing() {
        show(GalleryUiState("Ivy", pictures(3), canMakePicture = true))
        icon(R.string.character_picture_settings).assertDoesNotExist()
    }

    @Test
    fun failed_withoutPictures_onlyOffersRetry() {
        show(GalleryUiState("Ivy", problem = PicturesProblem.NotLoaded, canMakePicture = true))
        text(R.string.webview_retry).assertIsDisplayed()
        text(R.string.gallery_make).assertDoesNotExist()
    }

    @Test
    fun empty_fromEditCharacter_onlySaysSo() {
        show(GalleryUiState("Ivy", emptyList()))
        text(R.string.gallery_empty, "Ivy").assertIsDisplayed()
        text(R.string.gallery_make).assertDoesNotExist()
    }

    @Test
    fun failed_withoutPictures_canBeTriedAgain() {
        show(GalleryUiState("Ivy", problem = PicturesProblem.NotLoaded))
        composeRule.onAllNodesWithText(string(R.string.gallery_failed)).assertCountEquals(1)
        text(R.string.webview_retry).performClick()
        assertEquals(listOf<Any?>("retry"), calls)
    }

    @Test
    fun failed_withPictures_keepsThem() {
        show(GalleryUiState("Ivy", pictures(3), problem = PicturesProblem.NotLoaded))
        text(R.string.gallery_failed).assertIsDisplayed()
        icon(R.string.gallery_picture, 1, 3).assertIsDisplayed()
        composeRule.runOnIdle { state = state.copy(problem = PicturesProblem.NotConnected(PageError.Unreachable)) }
        text(R.string.webview_retry).performClick()
        icon(R.string.gallery_picture, 1, 3).assertIsDisplayed()
        assertEquals(listOf<Any?>("retry"), calls)
    }

    @Test
    fun connecting_takesThePlaceOfTheBanner() {
        show(GalleryUiState("Ivy", pictures(3), isConnecting = true))
        text(R.string.banner_connecting).assertIsDisplayed()
        icon(R.string.gallery_picture, 1, 3).assertIsDisplayed()
        text(R.string.webview_retry).assertDoesNotExist()
        composeRule.runOnIdle { state = state.copy(pictures = emptyList()) }
        text(R.string.gallery_empty, "Ivy").assertDoesNotExist()
    }

    @Test
    fun notConnected_andNothingRead_isNotEmpty() {
        show(GalleryUiState("Ivy", emptyList(), problem = PicturesProblem.NotConnected(PageError.Unreachable)))
        text(R.string.webview_retry).assertIsDisplayed()
        text(R.string.gallery_empty, "Ivy").assertDoesNotExist()
    }

    @Test
    fun large_hasSaveCopyAndDelete_andNothingAboutWhatItShows() {
        show(pictures(3).let { GalleryUiState("Ivy", it, open = it[1]) })
        text(R.string.large_picture_shows).assertDoesNotExist()
        text(R.string.large_picture_change).assertDoesNotExist()
        icon(R.string.chat_action_hide).assertDoesNotExist()
        icon(R.string.large_picture_save).performClick()
        icon(R.string.chat_more).performClick()
        text(R.string.large_picture_copy).performClick()
        icon(R.string.chat_more).performClick()
        text(R.string.large_picture_delete).performClick()
        assertEquals(listOf<Any?>("save", "copy", "ask"), calls)
    }

    @Test
    fun large_arrowsAndSwipesGoOn_andStopAtTheEnd() {
        show(pictures(3).let { GalleryUiState("Ivy", it, open = it[0]) })
        icon(R.string.large_picture_previous).assertIsNotEnabled()
        icon(R.string.large_picture_next).performClick()
        text(R.string.large_picture_number, 2, 3).assertIsDisplayed()
        composeRule.onRoot().performTouchInput { swipeLeft() }
        text(R.string.large_picture_number, 3, 3).assertIsDisplayed()
        icon(R.string.large_picture_next).assertIsNotEnabled()
        icon(R.string.large_picture_previous).assertIsEnabled()
        assertEquals(listOf<Any?>("p1", "p2"), calls)
    }

    /** Red pictures with a green edge: the edge at the left of the screen says whether the one that shows is zoomed. */
    @Test
    fun large_twoFingersZoom_andASwipeThenMovesThePicture() {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "gallery-zoom-test.png")
        val bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.GREEN)
            drawRect(40f, 40f, 360f, 360f, Paint().apply { color = Color.RED })
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        try {
            val url = dataUri(file)
            show(pictures(3).map { it.copy(url = url) }.let { GalleryUiState("Ivy", it, open = it[1]) })
            composeRule.waitUntil(5_000) { isLeftEdgeGreen() }
            icon(R.string.gallery_picture, 2, 3).performTouchInput {
                pinch(center - Offset(40f, 0f), center - Offset(width / 3f, 0f), center + Offset(40f, 0f), center + Offset(width / 3f, 0f))
            }
            composeRule.waitUntil(5_000) { !isLeftEdgeGreen() }
            repeat(4) { icon(R.string.gallery_picture, 2, 3).performTouchInput { swipeRight() } }
            composeRule.waitUntil(5_000) { isLeftEdgeGreen() }
            text(R.string.large_picture_number, 2, 3).assertIsDisplayed()
            icon(R.string.large_picture_next).performClick()
            composeRule.onRoot().performTouchInput { swipeRight() }
            text(R.string.large_picture_number, 2, 3).assertIsDisplayed()
        } finally {
            file.delete()
        }
    }

    private fun isLeftEdgeGreen(): Boolean {
        val map = composeRule.onRoot().captureToImage().toPixelMap()
        val pixel = map[3, map.height / 2]
        return pixel.green > 0.8f && pixel.red < 0.2f
    }

    @Test
    fun large_oneThatIsDeleted_makesWayForTheNext() {
        show(pictures(3).let { GalleryUiState("Ivy", it, open = it[1]) })
        text(R.string.large_picture_number, 2, 3).assertIsDisplayed()
        composeRule.runOnIdle { state = state.copy(pictures = listOf(pictures(3)[0], pictures(3)[2]), open = pictures(3)[2]) }
        text(R.string.large_picture_number, 2, 2).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals("p2", state.open?.file) }
    }

    @Test
    fun large_stays_whenNewPicturesComeIn() {
        show(pictures(3).let { GalleryUiState("Ivy", it, open = it[1]) })
        text(R.string.large_picture_number, 2, 3).assertIsDisplayed()
        val more = listOf(GalleryPicture("new", "/new", "")) + pictures(3)
        composeRule.runOnIdle { state = state.copy(pictures = more) }
        text(R.string.large_picture_number, 3, 4).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals("p1", state.open?.file) }
        composeRule.runOnIdle { state = state.copy(pictures = more + GalleryPicture("last", "/last", "")) }
        text(R.string.large_picture_number, 3, 5).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals("p1", state.open?.file) }
    }

    @Test
    fun theDialog_saysWhatHappensToTheChat_andDeletesOnlyWithDelete() {
        show(pictures(1).let { GalleryUiState("Ivy", it, open = it[0], large = LargePictureStatus(asksToDelete = true)) })
        text(R.string.gallery_delete_message).assertIsDisplayed()
        text(R.string.large_picture_delete).performClick()
        assertEquals(listOf<Any?>("delete"), calls)
    }

    @Test
    fun back_showsTheLastSeenPicture() {
        show(GalleryUiState("Ivy", pictures(90)))
        icon(R.string.gallery_picture, 1, 90).performClick()
        composeRule.runOnIdle { state = state.copy(open = null) }
        composeRule.runOnIdle { state = state.copy(open = pictures(90)[80]) }
        icon(R.string.chat_back).performClick()
        icon(R.string.gallery_picture, 81, 90).assertIsDisplayed()
    }

    @Test
    fun aNewPicture_showsWhenThePageIsAtItsTop() {
        show(GalleryUiState("Ivy", pictures(90).drop(3)))
        icon(R.string.gallery_picture, 1, 87).assertIsDisplayed()
        composeRule.runOnIdle { state = state.copy(pictures = pictures(90)) }
        icon(R.string.gallery_picture, 1, 90).assertIsDisplayed()
    }

    @Test
    fun aSecondFingerDuringASwipe_leavesAWholePicture() {
        show(pictures(3).let { GalleryUiState("Ivy", it, open = it[1]) })
        composeRule.onRoot().performTouchInput {
            down(0, center)
            repeat(6) { moveBy(0, Offset(-width / 18f, 0f)) }
            down(1, center + Offset(0f, 200f))
            repeat(3) { moveBy(1, Offset(5f, 0f)) }
            up(0)
            up(1)
        }
        composeRule.waitForIdle()
        val number = (2..3).first { composeRule.onAllNodesWithText(string(R.string.large_picture_number, it, 3)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0f, icon(R.string.gallery_picture, number, 3).fetchSemanticsNode().positionInRoot.x, 1f)
    }

    @Test
    fun afterARestart_aTapOpensThatPicture() {
        val tester = StateRestorationTester(composeRule)
        state = pictures(3).let { GalleryUiState("Ivy", it, open = it[2]) }
        tester.setContent(content)
        text(R.string.large_picture_number, 3, 3).assertIsDisplayed()
        // The restart loses which one was open; what the page saved comes back.
        isRestarting = true
        tester.emulateSavedInstanceStateRestore()
        icon(R.string.gallery_picture, 1, 3).performClick()
        text(R.string.large_picture_number, 1, 3).assertIsDisplayed()
    }

    @Test
    fun aRotation_keepsTheLargePicture() {
        val tester = StateRestorationTester(composeRule)
        state = pictures(3).let { GalleryUiState("Ivy", it, open = it[2]) }
        tester.setContent(content)
        tester.emulateSavedInstanceStateRestore()
        text(R.string.large_picture_number, 3, 3).assertIsDisplayed()
    }

    /** The picture as text: Coil can't open a file: address on Windows. */
    private fun dataUri(file: File): String = "data:image/png;base64," + Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
}
