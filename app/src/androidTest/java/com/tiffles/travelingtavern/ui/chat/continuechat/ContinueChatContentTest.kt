package com.tiffles.travelingtavern.ui.chat.continuechat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.NewChatFailure
import com.tiffles.travelingtavern.domain.model.chats.NewChatResult
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContinueChatContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(ContinueChatUiState(name = "Mara", text = "Hello.", card = book(memories = 25)))

    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun book(memories: Int = 0, summaries: Int = 0, trackers: Int = 0, clips: Int = 0, uncovered: Int = 0, noneCovered: Boolean = false) =
        MemoriesCard.Book(memories, summaries, trackers, clips, uncovered, noneCovered)

    private fun show() = composeRule.setContent {
        TravelingTavernTheme {
            ContinueChatContent(
                uiState = state,
                actions = ContinueChatActions(
                    onBack = { calls += "back" },
                    onTextChange = { calls += "text $it" },
                    onPickGreeting = { calls += "pick $it" },
                    onRetry = { calls += "retry" },
                    onStart = { calls += "start" },
                    onConfirm = { calls += "yes" },
                    onCancelQuestion = { calls += "no" }
                )
            )
        }
    }

    private fun shows(card: MemoriesCard, vararg lines: String) {
        state = state.copy(card = card)
        lines.forEach { composeRule.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
    }

    private fun hides(vararg lines: String) = lines.forEach { composeRule.onNodeWithText(it).assertDoesNotExist() }

    @Test
    fun whatComesAlongInEveryCase() {
        show()
        shows(
            book(memories = 25, summaries = 2, trackers = 1),
            "Start a fresh chat. Mara keeps the memories from this one.", "25 memories come along", "With 2 summaries and 1 tracker", "Every message is in a memory."
        )
        shows(book(memories = 1, clips = 3, uncovered = 1), "1 memory comes along", "With 3 clips", "The last message isn't in a memory, so Mara won't remember it.")
        shows(book(memories = 2, summaries = 1, trackers = 2, clips = 1, uncovered = 14), "With 1 summary, 2 trackers and 1 clip", "The last 14 messages aren't in a memory, so Mara won't remember them.")
        shows(book(summaries = 2, trackers = 1), "2 summaries and 1 tracker come along")
        shows(book(summaries = 1), "1 summary comes along")
    }

    @Test
    fun nothingToBringInEveryCase() {
        show()
        shows(
            book(uncovered = 14, noneCovered = true),
            "Start a fresh chat with a first message you write.", "No memories to bring yet", "This chat's 14 messages aren't in a memory, so Mara won't remember them."
        )
        shows(MemoriesCard.NoBook(manual = false), "No memories to bring", "This chat has no Memory Book yet, so Mara starts fresh.")
        hides("Memory Books picks it in full SillyTavern.")
        shows(MemoriesCard.NoBook(manual = true), "Memory Books picks it in full SillyTavern.")
        shows(MemoriesCard.Off(lorebook = null), "Mara starts fresh. Memories come from Memory Books, a SillyTavern extension.")
        shows(MemoriesCard.Off(lorebook = "Harbor Story"), "The lorebook Harbor Story comes along.")
    }

    @Test
    fun aFailedReadOffersRetry_andLoadingKeepsStartOff() {
        state = state.copy(card = MemoriesCard.Loading)
        show()
        composeRule.onNodeWithContentDescription(string(R.string.continue_chat_memories_loading)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_start_new)).assertIsNotEnabled()

        shows(MemoriesCard.Failed, "Couldn't read this chat's memories.")
        composeRule.onNodeWithText(string(R.string.lorebook_retry)).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.chat_start_new)).assertIsEnabled().performClick()
        assertEquals(listOf("retry", "start"), calls)
    }

    @Test
    fun startIsOffWhileTheMessageIsBlank() {
        state = state.copy(text = " ")
        show()
        composeRule.onNodeWithText(string(R.string.chat_start_new)).assertIsNotEnabled()
        composeRule.onNodeWithText("Write a first message, or pick a greeting.").assertIsDisplayed()

        state = state.copy(text = "Hello.")
        composeRule.onNodeWithText(string(R.string.chat_start_new)).assertIsEnabled()
        composeRule.onNodeWithText("This chat stays in your chat list.").assertIsDisplayed()
    }

    @Test
    fun greetingsAreOfferedOnlyWhenThereAreAny_andAPickReports() {
        show()
        hides(string(R.string.continue_chat_greeting))

        state = state.copy(greetings = listOf(Greeting(null, "You're late."), Greeting(1, "A letter.")))
        composeRule.onNodeWithText(string(R.string.continue_chat_greeting)).performScrollTo().performClick()
        composeRule.onNodeWithText("Pick one and change it as you like.").assertIsDisplayed()
        composeRule.onNodeWithText("First message").assertIsDisplayed()
        composeRule.onNodeWithText("Other greeting 1").assertIsDisplayed()
        composeRule.onNodeWithText("A letter.").performClick()
        assertEquals(listOf("pick A letter."), calls)
        composeRule.waitForIdle()
        hides("First message")
    }

    @Test
    fun eachQuestionReportsItsAnswer() {
        state = state.copy(question = ContinueChatQuestion.Replace("A letter."))
        show()
        composeRule.onNodeWithText("Replace what you wrote?").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onNodeWithText("Replace").performClick()

        state = state.copy(question = ContinueChatQuestion.StartWithout)
        composeRule.onNodeWithText("Start without the memories?").assertIsDisplayed()
        composeRule.onNodeWithText("They couldn't be read, so Mara starts fresh. The old chat keeps them.").assertIsDisplayed()
        composeRule.onNodeWithText("Start anyway").performClick()

        state = state.copy(question = ContinueChatQuestion.Discard)
        composeRule.onNodeWithText(string(R.string.discard_changes_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.discard_changes_discard)).performClick()
        assertEquals(listOf("no", "yes", "yes", "yes"), calls)
    }

    @Test
    fun theInfoSheetExplainsIt() {
        show()
        composeRule.onNodeWithContentDescription("How does this work?").performClick()
        composeRule.onNodeWithText("How this works").assertIsDisplayed()
        composeRule.onNodeWithText("Comes along: the memories, and what you set for this chat, such as its persona and background.").assertIsDisplayed()
        composeRule.onNodeWithText("Stays behind: the messages. Mara only remembers what is in a memory.").assertIsDisplayed()
    }

    @Test
    fun whileStartingOnlyBackWorks() {
        state = state.copy(isStarting = true, greetings = listOf(Greeting(null, "Hi.")))
        show()
        composeRule.onNodeWithText("Starting…").assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.continue_chat_greeting)).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.chat_back)).performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun eachFailureHasItsLine() {
        show()
        mapOf(
            NewChatFailure.Busy to "Wait until the reply is saved, then try again.",
            NewChatFailure.Editing to "Finish editing your message first.",
            NewChatFailure.NotOpen to "This chat isn't open any more. Go back and open it again.",
            NewChatFailure.CopyFailed to "Couldn't copy the memories, so nothing was started. Try again.",
            NewChatFailure.SaveFailed to "Couldn't start the new chat. Try again.",
            NewChatFailure.NoAnswer to "SillyTavern didn't answer. Check your chat list before you try again."
        ).forEach { (failure, line) ->
            state = state.copy(failure = NewChatResult.Failed(failure))
            composeRule.onNodeWithText(line).assertIsDisplayed()
        }
        state = state.copy(failure = NewChatResult.Failed(NewChatFailure.SaveFailed, "Harbor Story Part 2"))
        composeRule.onNodeWithText("Couldn't start the new chat. Try again. A copy named Harbor Story Part 2 is in your lorebooks.").assertIsDisplayed()
    }
}
