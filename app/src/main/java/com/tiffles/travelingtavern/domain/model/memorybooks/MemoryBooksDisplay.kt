package com.tiffles.travelingtavern.domain.model.memorybooks

/**
 * Memory Books' chat display settings, saved in SillyTavern's settings (so on the desktop too):
 * the [line] where memories end, the [jumpButton] to the first new message, and the [clipButton]
 * shown on text selection.
 */
data class MemoryBooksDisplay(val line: Boolean, val jumpButton: Boolean, val clipButton: Boolean)
