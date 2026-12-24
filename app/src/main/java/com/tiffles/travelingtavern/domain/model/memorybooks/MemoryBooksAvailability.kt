package com.tiffles.travelingtavern.domain.model.memorybooks

/** Whether Memory Books is on in the page, as far as the app knows yet. */
enum class MemoryBooksAvailability {
    /** The page isn't ready, or it is and Memory Books hasn't said yet (a bounded wait). */
    Checking,
    On,

    /** Memory Books said it is off or missing, or didn't say within the wait after the page was ready. */
    Off
}
