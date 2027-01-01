package com.tiffles.travelingtavern.ui.components.dialogs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tiffles.travelingtavern.domain.model.lorebooks.DeletableLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookUse
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConfirmDeleteChatDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var choice by mutableStateOf(ChatLorebookChoice())
    private var isWorking by mutableStateOf(false)

    private fun show() = composeRule.setContent {
        TravelingTavernTheme {
            ConfirmDeleteChatDialog(
                title = "Delete this chat?", message = "Gone for good.", confirmLabel = "Delete", onConfirm = {}, onDismiss = {},
                lorebook = choice, onDeleteLorebookChange = { choice = choice.copy(isChecked = it) }, isWorking = isWorking
            )
        }
    }

    @Test
    fun aLorebookNothingElseUsesHasABoxThatStartsOff() {
        choice = ChatLorebookChoice(DeletableLorebook.Unused("Harbor Story", memories = 9, otherEntries = 1))
        show()

        composeRule.onNodeWithText("Also delete its lorebook “Harbor Story”").assertIsDisplayed()
        composeRule.onNodeWithText("9 memories and 1 other entry, gone for good.").assertIsDisplayed()
        composeRule.onNode(isToggleable()).assertIsOff().performClick().assertIsOn()

        isWorking = true
        composeRule.onNode(isToggleable()).assertIsNotEnabled()
    }

    @Test
    fun withoutABoxTheChatCanStillBeDeleted() {
        show()
        composeRule.onNodeWithText("Looking for its lorebook…").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertIsEnabled()

        choice = ChatLorebookChoice(DeletableLorebook.InUse("Harbor Story", LorebookUse.OtherChat))
        composeRule.onNodeWithText("Its lorebook “Harbor Story” stays: another chat uses it too.").assertIsDisplayed()
        composeRule.onNode(isToggleable()).assertDoesNotExist()

        choice = ChatLorebookChoice(DeletableLorebook.None)
        composeRule.onAllNodesWithText("lorebook", substring = true).assertCountEquals(0)
        composeRule.onNodeWithText("Delete").assertIsEnabled()
    }
}
