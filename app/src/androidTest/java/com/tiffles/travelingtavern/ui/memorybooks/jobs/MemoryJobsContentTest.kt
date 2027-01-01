package com.tiffles.travelingtavern.ui.memorybooks.jobs

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.memorybooks.jobs.components.MemoryJobNoticeBanner
import com.tiffles.travelingtavern.ui.memorybooks.jobs.components.MemoryJobsIcon
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryJobsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()

    private val mara = MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara")
    private val iris = MemoryChat(characterId = "Iris.png", chatFile = "Iris - 1", characterName = "Iris")

    private fun job(id: String, state: MemoryJobState, kind: MemoryJobKind = MemoryJobKind.Memory, title: String = "Memory", error: String? = null) =
        MemoryJob(id, state, kind, title, firstMessage = 14, lastMessage = 15, started = null, error = error, chat = mara)

    private fun showSheet(state: MemoryJobsUiState) = composeRule.setContent {
        TravelingTavernTheme {
            MemoryJobsSheetContent(
                state = state,
                actions = MemoryJobsSheetActions(
                    onCancel = { calls += "cancel $it" },
                    onRetry = { calls += "retry $it" },
                    onDismissFailed = { calls += "dismiss $it" },
                    onOpenReview = { calls += "review $it" },
                    onOpenFullSillyTavern = { calls += "full" }
                )
            )
        }
    }

    @Test
    fun eachStateShowsItsLabelAndButton() {
        showSheet(
            MemoryJobsUiState(
                rows = listOf(
                    MemoryJobRow.Job(job("m", MemoryJobState.Making)),
                    MemoryJobRow.Review(previewId = 3, chat = iris),
                    MemoryJobRow.Job(job("w", MemoryJobState.Waiting, MemoryJobKind.Other, "Arc")),
                    MemoryJobRow.Job(job("f", MemoryJobState.Failed, error = "The model didn't answer"))
                )
            )
        )

        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_state_making)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_state_review)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_state_waiting)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_state_failed)).assertIsDisplayed()
        composeRule.onNodeWithText("Iris").assertIsDisplayed()
        composeRule.onNodeWithText("Arc · Messages 14–15").assertIsDisplayed()
        composeRule.onNodeWithText("The model didn't answer").assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_cancel)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_open_chat)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_retry)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.memory_jobs_more)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_open_full)).performClick()

        assertEquals(listOf("cancel m", "review 3", "retry f", "full"), calls)
    }

    @Test
    fun aFailedJobCanBeDismissed_evenWhenRetryCantHelp() {
        showSheet(MemoryJobsUiState(rows = listOf(MemoryJobRow.Job(job("f", MemoryJobState.Failed, MemoryJobKind.Other, "Arc").copy(sourcesChanged = true)))))

        composeRule.onAllNodesWithText(context.getString(R.string.memory_jobs_retry)).assertCountEquals(0)
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_dismiss)).performClick()
        assertEquals(listOf("dismiss f"), calls)
    }

    @Test
    fun summariesWaitingForReviewShowTheirTierAndOpen() {
        showSheet(MemoryJobsUiState(rows = listOf(MemoryJobRow.Review(previewId = 4, chat = iris, summaryTier = "Chapter"))))

        composeRule.onNodeWithText("Chapter").assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.memory_jobs_cancel)).assertCountEquals(0)
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_open_chat)).performClick()
        assertEquals(listOf("review 4"), calls)
    }

    @Test
    fun aWaitingJobHasNoButton() {
        showSheet(MemoryJobsUiState(rows = listOf(MemoryJobRow.Job(job("w", MemoryJobState.Waiting)))))

        composeRule.onAllNodesWithText(context.getString(R.string.memory_jobs_cancel)).assertCountEquals(0)
        composeRule.onAllNodesWithText(context.getString(R.string.memory_jobs_retry)).assertCountEquals(0)
    }

    @Test
    fun noJobsSaysSo() {
        showSheet(MemoryJobsUiState())

        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_empty)).assertIsDisplayed()
    }

    @Test
    fun aFailedTapSaysSo() {
        showSheet(MemoryJobsUiState(rows = listOf(MemoryJobRow.Job(job("f", MemoryJobState.Failed))), actionFailed = true))

        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_failed)).assertIsDisplayed()
    }

    @Test
    fun theIconShowsItsCountForTalkBackAndNothingAtZero() {
        composeRule.setContent {
            TravelingTavernTheme {
                Column {
                    MemoryJobsIcon(count = 2, failedOnly = false, onClick = { calls += "icon" })
                    MemoryJobsIcon(count = 0, failedOnly = false, onClick = { calls += "hidden" })
                }
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.memory_jobs_icon, 2)).performClick()
        composeRule.onAllNodesWithText("0").assertCountEquals(0)
        assertEquals(listOf("icon"), calls)
    }

    @Test
    fun theNoticeNamesItsChatAndClosesWithX() {
        composeRule.setContent {
            TravelingTavernTheme {
                MemoryJobNoticeBanner(
                    notice = MemoryJobNotice(jobId = "m", isHere = false, characterName = "Iris", firstMessage = 14, lastMessage = 15),
                    onClose = { calls += "close" }
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.memory_job_notice_other, "Iris")).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memory_job_notice_range, 14, 15)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.memory_job_notice_close)).performClick()
        assertEquals(listOf("close"), calls)
    }

    @Test
    fun theNoticeNamesASummaryAndAsksToKeepTheAppOpen() {
        val notice = MemoryJobNotice("a", isHere = true, characterName = "", firstMessage = null, lastMessage = null, summary = SummaryKind.Arc)
        composeRule.setContent { TravelingTavernTheme { MemoryJobNoticeBanner(notice = notice, onClose = {}) } }

        composeRule.onNodeWithText("An Arc is being made for this chat").assertIsDisplayed()
        composeRule.onNodeWithText("You can keep chatting. Keep the app open until it's done.").assertIsDisplayed()
    }

    @Test
    fun aSummaryWhoseMemoriesChangedSaysToStartAgain_withoutRetryOrReview() {
        val changed = job("c", MemoryJobState.Failed, MemoryJobKind.Other, "Arc", error = "Needs review").copy(sourcesChanged = true)
        showSheet(MemoryJobsUiState(rows = listOf(MemoryJobRow.Job(changed))))

        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_changed)).assertIsDisplayed()
        composeRule.onAllNodesWithText("Needs review").assertCountEquals(0)
        composeRule.onAllNodesWithText(context.getString(R.string.memory_jobs_retry)).assertCountEquals(0)
        composeRule.onAllNodesWithText(context.getString(R.string.memory_jobs_open_chat)).assertCountEquals(0)
    }
}
