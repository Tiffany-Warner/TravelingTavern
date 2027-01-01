package com.tiffles.travelingtavern.ui.memorybooks.review

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryScene
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A memory's review must open however the user comes back to Chat: a preview is claimed only once. */
@RunWith(AndroidJUnit4::class)
class MemoryReviewEffectTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var navController: NavHostController
    private lateinit var back: OnBackPressedDispatcher
    private val preview = MutableStateFlow<PendingReview?>(null)
    private val previews = preview.filterNotNull()
    private val claimed = mutableSetOf<Long>()

    private val route: String? get() = navController.currentDestination?.route

    @Before
    fun setUp() {
        composeRule.setContent {
            navController = rememberNavController()
            back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            NavHost(navController = navController, startDestination = LIST) {
                composable(LIST) {}
                composable(CHAT) {
                    MemoryReviewEffect(previews, claim = claimed::add, onOpenReview = { navController.navigate(REVIEW) })
                }
                composable(PICTURE) {}
                composable(REVIEW) {}
            }
        }
        onMain { navController.navigate(CHAT) }
    }

    private fun onMain(block: () -> Unit) {
        composeRule.runOnUiThread(block)
        composeRule.waitForIdle()
    }

    private fun startBackGesture() {
        onMain { back.dispatchOnBackStarted(backEvent(0f)) }
        onMain { back.dispatchOnBackProgressed(backEvent(0.5f)) }
    }

    private fun backEvent(progress: Float) = BackEventCompat(touchX = 0f, touchY = 0f, progress = progress, swipeEdge = BackEventCompat.EDGE_LEFT)

    @Test
    fun aPreviewOpensItsReviewWhileChatShows() {
        onMain { preview.value = memory() }

        assertEquals(REVIEW, route)
    }

    @Test
    fun aPreviewFromWhileAPictureShowedOpensAfterTheBackGesture() {
        onMain { navController.navigate(PICTURE) }
        onMain { preview.value = memory() }
        assertEquals(PICTURE, route)

        startBackGesture()
        assertEquals(PICTURE, route)
        onMain { back.onBackPressed() }

        assertEquals(REVIEW, route)
    }

    @Test
    fun aPreviewThatArrivesDuringTheBackGestureOpensAfterIt() {
        onMain { navController.navigate(PICTURE) }
        startBackGesture()

        onMain { preview.value = memory() }
        onMain { back.onBackPressed() }

        assertEquals(REVIEW, route)
    }

    @Test
    fun aPreviewOpensAfterABackGestureOnChatThatIsLetGo() {
        startBackGesture()
        onMain { preview.value = memory() }

        onMain { back.dispatchOnBackCancelled() }

        assertEquals(REVIEW, route)
    }

    private fun memory() = MemoryPreview(
        id = 1,
        title = "The keeper",
        content = "Mara met the keeper.",
        keywords = listOf("keeper"),
        titleLocked = false,
        scene = MemoryScene(),
        chat = MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara")
    )

    private companion object {
        const val LIST = "list"
        const val CHAT = "chat"
        const val PICTURE = "picture"
        const val REVIEW = "review"
    }
}
