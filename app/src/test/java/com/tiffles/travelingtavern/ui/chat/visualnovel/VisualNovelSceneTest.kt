package com.tiffles.travelingtavern.ui.chat.visualnovel

import com.tiffles.travelingtavern.data.bridge.PageVisualNovel
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackground
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.NeutralTint
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.usecase.expressions.ShownExpression
import com.tiffles.travelingtavern.ui.chat.ChatUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualNovelSceneTest {

    private val ivy = CharacterSummary("Ivy.png", "Ivy", "small", "large", null)
    private val tint = Rgb(30, 20, 40)
    private val state = VisualNovelUiState("Ivy.png", VisualNovelSettings(isOn = true), "Ivy", shownPortraitUrl = "large", expression = ShownExpression(isKnown = true), tint = tint)

    private fun VisualNovelUiState.scene(chat: ChatUiState = ChatUiState.Ready(ivy), isPicking: Boolean = false, isTallEnough: Boolean = true) =
        sceneOf(chat, isPicking, isTallEnough)

    @Test
    fun `with the mode on the portrait is behind the chat, in the look that was picked`() {
        assertEquals(VisualNovelScene("Ivy.png", "large", "large", tint, MessageLook.Boxes, TextRoom.HalfScreen), state.scene())
        val other = state.copy(settings = VisualNovelSettings(true, MessageLook.Immersion, TextRoom.FullScreen))
        assertEquals(VisualNovelScene("Ivy.png", "large", "large", tint, MessageLook.Immersion, TextRoom.FullScreen), other.scene())
    }

    @Test
    fun `the picture of an emotion takes the portrait's place, and the color stays`() {
        val scene = state.copy(expression = ShownExpression(isKnown = true, url = "joy")).scene()!!
        assertEquals(listOf("joy", "large", tint), listOf(scene.pictureUrl, scene.portraitUrl, scene.tint))
        assertNull("not the portrait first", state.copy(expression = ShownExpression()).scene()!!.pictureUrl)
    }

    @Test
    fun `it steps aside when off, unread, while messages are chosen and in a low window`() {
        assertNull(state.copy(settings = VisualNovelSettings()).scene())
        assertNull(state.copy(settings = null).scene())
        assertNull(state.scene(isPicking = true))
        assertNull(state.scene(isTallEnough = false))
    }

    @Test
    fun `while a chat opens there is no picture yet, only the color`() {
        val scene = state.copy(tint = null).scene(ChatUiState.Loading(ivy))
        assertNotNull(scene)
        assertNull(scene!!.pictureUrl)
        assertEquals(NeutralTint, scene.tint)
    }

    @Test
    fun `when something else shows than the chat, the mode's look isn't there`() {
        listOf(ChatUiState.NotFound, ChatUiState.Error(PageError.Unreachable), ChatUiState.OpenFailed(ivy), ChatUiState.WaitingForReply(ivy))
            .forEach { assertNull("$it", state.scene(it)) }
    }

    @Test
    fun `the page gets the look, and none where the mode steps aside`() {
        fun look(settings: VisualNovelSettings, isPicking: Boolean = false, isTallEnough: Boolean = true, isTyping: Boolean = false) =
            settings.pageLook(isPicking, isTallEnough, top = 232, tint = "#1e1428", isTyping = isTyping)

        val on = VisualNovelSettings(isOn = true)
        assertEquals(PageVisualNovel(immersion = false, full = false, top = 232, tint = "#1e1428"), look(on))
        assertEquals(
            PageVisualNovel(immersion = true, full = true, top = 232, tint = "#1e1428"),
            look(on.copy(messages = MessageLook.Immersion, room = TextRoom.FullScreen))
        )
        TextRoom.entries.forEach {
            assertEquals(PageVisualNovel(immersion = false, full = false, top = 232, tint = "#1e1428", typing = true), look(on.copy(room = it), isTyping = true))
        }
        assertNull(look(on.copy(isOn = false)))
        assertNull(look(on, isPicking = true))
        assertNull(look(on, isTallEnough = false))
    }

    @Test
    fun `a character whose color isn't known yet doesn't get the last one's`() {
        val stages = ChatStages()
        stages.set("a", ChatStage(null, Rgb(1, 2, 3)))
        stages.set("b", ChatStage(null, tint = null))
        assertEquals(NeutralTint, stages.tint)
    }

    @Test
    fun `only the chat's own keyboard counts, and until it is closed`() {
        val stages = ChatStages()
        fun after(isOpen: Boolean, hasFocus: Boolean): Boolean = stages.apply { onKeyboard(isOpen, hasFocus) }.isTyping
        assertFalse("no chat is on view", after(isOpen = true, hasFocus = true))
        stages.set("a", ChatStage(null))
        assertFalse("a sheet's field", after(isOpen = true, hasFocus = false))
        assertTrue(after(isOpen = true, hasFocus = true))
        assertTrue("the notifications were pulled down", after(isOpen = true, hasFocus = false))
        assertFalse(after(isOpen = false, hasFocus = true))
    }

    @Test
    fun `of two chats on view the newest counts, and the last tint is kept`() {
        val stages = ChatStages()
        val first = ChatStage(state.scene(), tint)
        val second = ChatStage(null, Rgb(1, 2, 3))
        stages.set("a", first)
        stages.set("b", second)
        stages.set("a", first)
        assertEquals(second, stages.current)
        stages.set("a", null)
        assertEquals(second, stages.current)
        stages.set("b", null)
        assertNull(stages.current)
        assertEquals(Rgb(1, 2, 3), stages.tint)
    }

    @Test
    fun `the background shows with the mode off, once the chat is there, and never together with the mode`() {
        val own = ChatBackground("own", "whole", PhotoCrop.Full, 1f, brightness = 0.3f)
        val off = state.copy(settings = VisualNovelSettings(), background = own)
        assertEquals(ChatBackgroundScene("own", 0.3f), off.backgroundOf(ChatUiState.Ready(ivy)))
        assertEquals("only the color", ChatBackgroundScene(null), off.backgroundOf(ChatUiState.Loading(ivy)))
        assertNull(state.copy(background = own).backgroundOf(ChatUiState.Ready(ivy)))
        assertNull("not known yet", off.copy(settings = null).backgroundOf(ChatUiState.Ready(ivy)))
        assertNull("none chosen", off.copy(background = null).backgroundOf(ChatUiState.Ready(ivy)))
        listOf(ChatUiState.NotFound, ChatUiState.Error(PageError.Unreachable), ChatUiState.OpenFailed(ivy), ChatUiState.WaitingForReply(ivy))
            .forEach { assertNull("$it", off.backgroundOf(it)) }
    }

    @Test
    fun `whose chat it was is kept while another screen covers it`() {
        val stages = ChatStages()
        stages.set("a", ChatStage(characterId = "Ivy.png"))
        stages.set("a", null)
        assertEquals("Ivy.png", stages.characterId)
    }
}
