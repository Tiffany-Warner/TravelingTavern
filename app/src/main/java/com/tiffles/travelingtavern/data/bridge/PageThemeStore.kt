package com.tiffles.travelingtavern.data.bridge

import javax.inject.Inject
import javax.inject.Singleton

/**
 * The app's theme colors, text size, shown emotions, visual novel mode and chat background for the clean chat layout, set by the app shell whenever they
 * change and re-sent to the page after every load. Main thread only.
 */
@Singleton
class PageThemeStore @Inject constructor() {
    var theme: PageTheme? = null

    /** What the size of messages' text is multiplied by; null until the saved choice has been read. */
    var textScale: Double? = null

    /** The marks for laughs and moods show in a voice note's text; null until the saved choice has been read. */
    var showsEmotions: Boolean? = null

    /** Visual novel mode's look; null while the page looks as without it. */
    var visualNovel: PageVisualNovel? = null

    /** The app draws a picture of its own behind the page, in place of SillyTavern's background. */
    var hasChatBackground = false
}

/**
 * How the page looks in visual novel mode, over the picture the app draws behind it. [immersion]: text without boxes. [full]: text up
 * to the page's top edge, except at rest; else, and at rest, from [top] (dp) down. [tint]: the character's color as `#rrggbb`.
 * [typing]: the keyboard is open; never together with [full], and the row under the newest message is away.
 */
data class PageVisualNovel(val immersion: Boolean, val full: Boolean, val top: Int, val tint: String, val typing: Boolean = false)

/**
 * [colors] maps a camelCase name (e.g. `primaryContainer`) to `#rrggbb`; the page turns it into
 * the CSS variable `--tt-primary-container`. [dark] is the app's light / dark mode.
 */
data class PageTheme(val dark: Boolean, val colors: Map<String, String>)
