package com.tiffles.travelingtavern.domain.model.characters

/**
 * Whether a character knows the real day and time ([isOn]) and how long the user was away ([noticesAway]).
 * [zone]: the time zone they live in (`Asia/Tokyo`), null for the user's own; [city]: the name shown for it.
 * [isNewer]: saved by a newer version of the app, which this one never writes over; it counts as off.
 */
data class RealTime(
    val isOn: Boolean = false,
    val noticesAway: Boolean = true,
    val zone: String? = null,
    val city: String? = null,
    val isNewer: Boolean = false
)

/** What changing it came to. */
enum class RealTimeChange {
    Saved,

    /** A reply is being written or isn't saved yet; nothing was changed. */
    Busy,

    /** The card has a newer version's setting; nothing was changed. */
    Newer,

    /** Not saved, or no answer in time: then it may be saved after all. */
    Failed
}
