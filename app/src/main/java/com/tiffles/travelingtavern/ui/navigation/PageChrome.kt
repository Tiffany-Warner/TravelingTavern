package com.tiffles.travelingtavern.ui.navigation

/**
 * How the shared SillyTavern WebView is shown on a destination. [revealed]: not covered by a
 * native screen. [clean]: the clean theme is on (off only on full SillyTavern, 1.8). [aboveInputBar]:
 * the page keeps Chat's geometry, ending above Chat's input bar.
 *
 * Every covered destination keeps Chat's geometry, because resizing the page makes SillyTavern
 * lay it out again (a visible blank). Full SillyTavern gives the page the input bar's space as well: one
 * re-layout on opening and one on leaving full SillyTavern, a known limit (1.8 decision 4).
 */
internal data class PageChrome(val revealed: Boolean, val clean: Boolean, val aboveInputBar: Boolean)

internal fun pageChromeFor(route: String?): PageChrome = when (route) {
    Routes.FullScreen.Chat.ROUTE -> PageChrome(revealed = true, clean = true, aboveInputBar = true)
    Routes.FullScreen.FULL_SILLYTAVERN -> PageChrome(revealed = true, clean = false, aboveInputBar = false)
    else -> PageChrome(revealed = false, clean = true, aboveInputBar = true)
}
