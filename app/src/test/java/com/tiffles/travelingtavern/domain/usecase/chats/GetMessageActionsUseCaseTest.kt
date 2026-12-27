package com.tiffles.travelingtavern.domain.usecase.chats

import com.tiffles.travelingtavern.domain.model.chats.MessageAction
import com.tiffles.travelingtavern.domain.tappedMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GetMessageActionsUseCaseTest {

    private val getActions = GetMessageActionsUseCase()

    @Test
    fun `the sheet never has Regenerate or Continue, whatever the message`() {
        val everyAction = listOf(
            MessageAction.Copy, MessageAction.Edit, MessageAction.Branch, MessageAction.Hide, MessageAction.Delete
        )
        listOf(
            tappedMessage(),
            tappedMessage(isUser = true),
            tappedMessage(id = 0),
            tappedMessage(isLatest = false),
            tappedMessage(isUser = true, isLatest = false)
        ).forEach { message -> assertEquals(everyAction, getActions(message)) }
    }

    @Test
    fun `a hidden message offers Show instead of Hide`() {
        val hidden = getActions(tappedMessage(isLatest = false, isHidden = true))
        assertTrue(MessageAction.Show in hidden)
        assertFalse(MessageAction.Hide in hidden)
        assertFalse(MessageAction.Regenerate in getActions(tappedMessage(isHidden = true)))
    }

    @Test
    fun `a picture has no Edit`() {
        val actions = getActions(tappedMessage().copy(isPicture = true))
        assertEquals(listOf(MessageAction.Copy, MessageAction.Branch, MessageAction.Hide, MessageAction.Delete), actions)
    }

    @Test
    fun `only Copy is enabled while generating`() {
        MessageAction.entries.forEach { action ->
            assertTrue(getActions.isEnabled(action, generating = false))
            assertEquals(action == MessageAction.Copy, getActions.isEnabled(action, generating = true))
        }
    }
}
