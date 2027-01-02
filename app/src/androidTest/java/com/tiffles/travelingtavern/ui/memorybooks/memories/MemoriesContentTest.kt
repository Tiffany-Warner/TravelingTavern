package com.tiffles.travelingtavern.ui.memorybooks.memories

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoriesContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<String>()

    private val keeper = MemoryEntry(
        uid = 4, kind = MemoryKind.Memory, title = MemoryTitle("[004] - ", "The keeper's warning", "", 4),
        content = "Mara reached the lighthouse.", keywords = listOf("lighthouse", "Tomas"), enabled = false,
        firstMessage = 120, lastMessage = 160
    )

    private fun book(manual: Boolean = false) =
        MemoryBook("Harbor", manual, 160, 199, processing = false, previews = false, overlapAllowed = false, profile = "Main", entries = listOf(keeper))

    private fun show(state: MemoriesUiState) = composeRule.setContent {
        TravelingTavernTheme {
            MemoriesContent(
                uiState = state,
                actions = MemoriesActions(
                    onRetry = { calls += "retry" },
                    onSelectKind = { calls += "kind $it" },
                    onOpenMemory = { book, uid -> calls += "open $book $uid" },
                    onChooseLorebook = { calls += "choose" },
                    onOpenFullSillyTavern = { calls += "full" },
                    onMakeMemory = { calls += "make" },
                    onMakeSummary = { calls += "summary" },
                    onOpenChat = { calls += "chat" },
                    onDismissSummaryRun = { calls += "dismiss" }
                )
            )
        }
    }

    @Test
    fun memoriesFromOtherChatsComeUnderTheirHeader_andOpenToo() {
        val other = keeper.copy(uid = 7, title = MemoryTitle("[007] - ", "The other shore", "", 7), firstMessage = null, lastMessage = null)
        var state by mutableStateOf(MemoriesUiState.Ready(book(), listOf(MemoryKind.Memory), MemoryKind.Memory, listOf(keeper), MemoryCoverage(1, 160, 38)))
        composeRule.setContent {
            TravelingTavernTheme { MemoriesContent(uiState = state, actions = MemoriesActions(onOpenMemory = { book, uid -> calls += "open $book $uid" })) }
        }
        composeRule.onNodeWithText("From other chats").assertDoesNotExist()

        state = state.copy(fromOtherChats = listOf(other))
        composeRule.onNodeWithText("From other chats").assertIsDisplayed()
        composeRule.onNodeWithText("The other shore").performClick()

        state = state.copy(cards = emptyList(), coverage = null)
        composeRule.onNodeWithText("From other chats").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memories_empty)).assertDoesNotExist()
        assertEquals(listOf("open Harbor 7"), calls)
    }

    @Test
    fun aCardShowsNumberTitleRangeKeywordsAndOff_andOpens() {
        show(MemoriesUiState.Ready(book(), listOf(MemoryKind.Memory), MemoryKind.Memory, listOf(keeper), MemoryCoverage(1, 160, 38)))

        composeRule.onNodeWithText("#4").assertIsDisplayed()
        composeRule.onNodeWithText("Messages 120–160").assertIsDisplayed()
        composeRule.onNodeWithText("lighthouse · Tomas · Off").assertIsDisplayed()
        composeRule.onNodeWithText("Memories cover messages 1–160 · 38 new since").assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.memories_kind_summaries)).assertCountEquals(0)

        composeRule.onNodeWithText("The keeper's warning").performClick()
        assertEquals(listOf("open Harbor 4"), calls)
    }

    @Test
    fun chipsShowWithMoreThanOneKind() {
        show(MemoriesUiState.Ready(book(), listOf(MemoryKind.Memory, MemoryKind.Summary), MemoryKind.Memory, listOf(keeper), null))

        composeRule.onNodeWithText(context.getString(R.string.memories_none_yet)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memories_kind_summaries)).performClick()
        assertEquals(listOf("kind Summary"), calls)
    }

    private fun lorebook(name: String) = LorebookCard(Lorebook(name, 24, false, emptyList(), emptyList()), emptyList())

    @Test
    fun theChatsLorebookIsOnTop_andChangeOpensTheList() {
        show(MemoriesUiState.Ready(book(), listOf(MemoryKind.Memory), MemoryKind.Memory, listOf(keeper), null, lorebook = lorebook("Harbor")))

        composeRule.onNodeWithText("Harbor").assertIsDisplayed()
        composeRule.onNodeWithText("24 entries").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memories_saved_in)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.memories_lorebook_change_description)).performClick()
        assertEquals(listOf("choose"), calls)
    }

    @Test
    fun manualModeWithoutAMemoryBookStillShowsTheChatsLorebook() {
        show(MemoriesUiState.NoBook(manual = true, lorebook = lorebook("Harbor City")))

        composeRule.onNodeWithText(context.getString(R.string.memories_no_book_manual)).assertIsDisplayed()
        composeRule.onNodeWithText("Harbor City").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.memories_lorebook_change_description)).performClick()
        assertEquals(listOf("choose"), calls)
    }

    @Test
    fun manualModeShowsBothBooks_andAChatWithoutOneCanChoose() {
        show(MemoriesUiState.Ready(book(manual = true), listOf(MemoryKind.Memory), MemoryKind.Memory, emptyList(), null, separateBook = lorebook("Harbor")))

        composeRule.onNodeWithText(context.getString(R.string.memories_saved_in)).assertIsDisplayed()
        composeRule.onNodeWithText("Harbor").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.chat_lorebook_none)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.memories_lorebook_choose_description)).performClick()
        assertEquals(listOf("choose"), calls)
        composeRule.onNodeWithText(context.getString(R.string.memories_empty)).assertIsDisplayed()
    }

    @Test
    fun noBookOffersChooseALorebook() {
        show(MemoriesUiState.NoBook(manual = false))
        composeRule.onNodeWithText(context.getString(R.string.memories_choose_lorebook)).performClick()
        assertEquals(listOf("choose"), calls)
    }

    @Test
    fun noBookInManualModeOffersFullSillyTavern() {
        show(MemoriesUiState.NoBook(manual = true))
        composeRule.onNodeWithText(context.getString(R.string.memories_no_book_manual)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_open_full)).performClick()
        assertEquals(listOf("full"), calls)
    }

    @Test
    fun noBookInManualModeOpensFullSillyTavern() {
        show(MemoriesUiState.NoBook(manual = true))
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_open_full)).performClick()
        assertEquals(listOf("full"), calls)
    }

    @Test
    fun aFailedReadOffersRetry() {
        show(MemoriesUiState.Failed)
        composeRule.onNodeWithText(context.getString(R.string.memories_load_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.lorebook_retry)).performClick()
        assertEquals(listOf("retry"), calls)
    }

    private fun ready(make: MakeMemoryState) =
        MemoriesUiState.Ready(book(), listOf(MemoryKind.Memory), MemoryKind.Memory, listOf(keeper), MemoryCoverage(1, 160, 38), make)

    @Test
    fun makeAMemorySaysWhatItCovers_andTaps() {
        show(ready(MakeMemoryState(block = null, from = 161, profile = "Main")))

        composeRule.onNodeWithText(context.getString(R.string.memories_make_from_profile, 161, "Main")).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memories_make)).performClick()
        assertEquals(listOf("make"), calls)
    }

    @Test
    fun makeAMemoryIsOffWithItsReason() {
        show(ready(MakeMemoryState(block = MakeMemoryBlock.MemoryRunning, from = 161, profile = "Main")))

        composeRule.onNodeWithText(context.getString(R.string.memories_make)).assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.memories_make_memory_running)).assertIsDisplayed()
    }

    @Test
    fun makeAMemoryWithNothingNewSaysSo() {
        show(ready(MakeMemoryState(block = MakeMemoryBlock.NothingNew, from = 161, profile = null)))
        composeRule.onNodeWithText(context.getString(R.string.memories_make_nothing_new)).assertIsDisplayed()
    }

    @Test
    fun makeAMemoryWaitsForARunningReply() {
        show(ready(MakeMemoryState(block = MakeMemoryBlock.ReplyRunning, from = 161, profile = null)))
        composeRule.onNodeWithText(context.getString(R.string.memories_make_reply_running)).assertIsDisplayed()
    }

    @Test
    fun makeASummaryOpens_andIsMissingWhereItCantStart() {
        var canMake by mutableStateOf(true)
        composeRule.setContent {
            TravelingTavernTheme {
                MemoriesContent(
                    uiState = MemoriesUiState.Ready(book().copy(canMakeSummary = canMake), listOf(MemoryKind.Memory), MemoryKind.Memory, listOf(keeper), null),
                    actions = MemoriesActions(onMakeSummary = { calls += "summary" })
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.memories_make_summary)).performClick()
        assertEquals(listOf("summary"), calls)

        canMake = false
        composeRule.onAllNodesWithText(context.getString(R.string.memories_make_summary)).assertCountEquals(0)
        composeRule.onNodeWithText(context.getString(R.string.choose_messages_button)).assertIsDisplayed()
    }

    @Test
    fun aWaitingPopUpOffersOpenChat() {
        show(
            MemoriesUiState.Ready(
                book(), listOf(MemoryKind.Memory), MemoryKind.Memory, listOf(keeper), null,
                make = MakeMemoryState(MakeMemoryBlock.PopupWaiting, from = 0, profile = null)
            )
        )
        composeRule.onNodeWithText(context.getString(R.string.memories_make_popup_waiting)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memories_make)).assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_open_chat)).performClick()
        assertEquals(listOf("chat"), calls)
    }

    @Test
    fun aSummaryThatCantBeTold_offersFullSillyTavern_andDismiss() {
        var run by mutableStateOf<SummaryRun?>(null)
        composeRule.setContent {
            TravelingTavernTheme {
                MemoriesContent(
                    uiState = MemoriesUiState.Ready(book(), listOf(MemoryKind.Memory), MemoryKind.Memory, listOf(keeper), null, summaryRun = run),
                    actions = MemoriesActions(onOpenFullSillyTavern = { calls += "full" }, onDismissSummaryRun = { calls += "dismiss" })
                )
            }
        }
        composeRule.onNodeWithText("The keeper's warning").assertIsDisplayed()
        run = SummaryRun("Mara.png", "Mara - 1", SummaryKind.Arc, SummaryRunState.Unknown)
        composeRule.onNodeWithText(context.getString(R.string.memories_summary_unknown, "Arc")).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memory_jobs_open_full)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.memories_summary_dismiss)).performClick()
        assertEquals(listOf("full", "dismiss"), calls)
    }

    @Test
    fun aMemoryThatFailedIsToldAndCanBeDismissed() {
        var dismisses = 0
        composeRule.setContent {
            TravelingTavernTheme {
                MemoriesContent(
                    uiState = MemoriesUiState.Ready(book(), listOf(MemoryKind.Memory), MemoryKind.Memory, listOf(keeper), null, memoryFailed = true),
                    actions = MemoriesActions(onDismissMemoryFailure = { dismisses++ })
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.memories_not_made)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.memories_summary_dismiss)).performClick()
        assertEquals(1, dismisses)
    }
}
