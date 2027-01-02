package com.tiffles.travelingtavern.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How the shared WebView is shown on each destination. */
class PageChromeTest {

    @Test
    fun `chat reveals the clean page above its input bar`() {
        assertEquals(PageChrome(revealed = true, clean = true, aboveInputBar = true), pageChromeFor(Routes.FullScreen.Chat.ROUTE))
    }

    @Test
    fun `full SillyTavern reveals the full page down to the navigation bar`() {
        assertEquals(PageChrome(revealed = true, clean = false, aboveInputBar = false), pageChromeFor(Routes.FullScreen.FULL_SILLYTAVERN))
    }

    @Test
    fun `every other screen hides the page but keeps the chat's look and size`() {
        listOf(Routes.Tab.CHATS_ROOT, Routes.Tab.SETTINGS_ROOT, Routes.FullScreen.CONNECT, Routes.FullScreen.ChatDisplay.ROUTE, null).forEach { route ->
            val chrome = pageChromeFor(route)

            assertFalse("$route", chrome.revealed)
            assertTrue("$route", chrome.clean)
            assertTrue("$route", chrome.aboveInputBar)
        }
    }
}
