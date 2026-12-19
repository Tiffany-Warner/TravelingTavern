package com.tiffles.travelingtavern.ui.navigation

import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Height of the Chat screen's own top bar. The app shell moves the shared WebView down by
 * this much, so the page sits exactly below the bar.
 */
val ChatChromeHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight

/**
 * The input bar's usual height before it has been measured. The shell keeps the WebView's
 * bottom above the bar, so the page never sits under it.
 */
val DefaultChatInputBarHeight: Dp = 120.dp

/**
 * How the shared SillyTavern WebView is shown on a destination. [revealed]: not covered by a
 * native screen. [clean]: the clean theme is on (off only on full SillyTavern). [aboveInputBar]:
 * the page keeps Chat's geometry, ending above Chat's input bar.
 *
 * Every covered destination keeps Chat's geometry, because resizing the page makes SillyTavern
 * lay it out again (a visible blank). Full SillyTavern gives the page the input bar's space as well: one
 * re-layout on opening and one on leaving full SillyTavern, a known limit.
 */
internal data class PageChrome(val revealed: Boolean, val clean: Boolean, val aboveInputBar: Boolean)

internal fun pageChromeFor(route: String?): PageChrome = when (route) {
    Routes.FullScreen.Chat.ROUTE -> PageChrome(revealed = true, clean = true, aboveInputBar = true)
    Routes.FullScreen.FULL_SILLYTAVERN -> PageChrome(revealed = true, clean = false, aboveInputBar = false)
    else -> PageChrome(revealed = false, clean = true, aboveInputBar = true)
}
