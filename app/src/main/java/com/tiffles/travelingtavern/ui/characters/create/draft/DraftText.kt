package com.tiffles.travelingtavern.ui.characters.create.draft

import androidx.annotation.StringRes
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.ExampleChats
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPart
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftedText
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker

/** What the user reads for each cause. */
@StringRes
fun DraftFailureCause.textRes(): Int = when (this) {
    DraftFailureCause.ConnectionLost -> R.string.draft_failed_connection
    DraftFailureCause.AiUnreachable -> R.string.draft_failed_unreachable
    DraftFailureCause.KeyRejected -> R.string.draft_failed_key
    DraftFailureCause.NoCredit -> R.string.draft_failed_credit
    DraftFailureCause.TooManyRequests -> R.string.draft_failed_too_many
    DraftFailureCause.Refused -> R.string.draft_failed_refused
    DraftFailureCause.ServiceDown -> R.string.draft_failed_service_down
    DraftFailureCause.NoRoomLeft -> R.string.draft_failed_no_room
    DraftFailureCause.Empty -> R.string.draft_failed_empty
    DraftFailureCause.TimedOut -> R.string.draft_failed_timed_out
    DraftFailureCause.InBackground -> R.string.draft_failed_background
    DraftFailureCause.PageReloaded -> R.string.draft_failed_reloaded
    DraftFailureCause.StoppedElsewhere -> R.string.draft_failed_stopped
    DraftFailureCause.NotConnected -> R.string.draft_blocked_not_connected
    DraftFailureCause.ReplyRunning -> R.string.draft_blocked_reply
    DraftFailureCause.MemoryBooksWorking -> R.string.draft_blocked_memory_books
    DraftFailureCause.Unknown -> R.string.draft_failed_unknown
}

/** The first line about a failed draft. An unknown cause doesn't say "didn't say why" above the AI service's own words. */
@StringRes
fun DraftFailure.textRes(): Int =
    if (cause == DraftFailureCause.Unknown && serviceWords != null) R.string.draft_failed else cause.textRes()

/** API connections is where the user can do something about it. */
val DraftFailureCause.isAboutConnection: Boolean
    get() = this == DraftFailureCause.KeyRejected || this == DraftFailureCause.NotConnected

@StringRes
fun DraftBlocker.textRes(): Int = when (this) {
    DraftBlocker.NotConnected -> R.string.draft_blocked_not_connected
    DraftBlocker.ReplyRunning -> R.string.draft_blocked_reply
    DraftBlocker.MemoryBooksWorking -> R.string.draft_blocked_memory_books
}

/** The form's own name for a part. */
@StringRes
fun DraftPart.nameRes(): Int = when (this) {
    DraftPart.Name -> R.string.create_character_name
    DraftPart.Description -> R.string.create_character_description
    DraftPart.FirstMessage -> R.string.create_character_first_message
    DraftPart.Scenario -> R.string.character_scenario
    DraftPart.ExampleChats -> R.string.character_examples
    DraftPart.OtherGreeting -> R.string.character_greetings
}

/** The title of one text's card: a greeting is one of several. */
@StringRes
fun DraftedText.titleRes(): Int = if (part == DraftPart.OtherGreeting) R.string.draft_other_greeting else part.nameRes()

/** The text to read: examples without the lines SillyTavern keeps between them. */
val DraftedText.shown: String
    get() = if (part == DraftPart.ExampleChats) ExampleChats.split(text).joinToString("\n\n") else text
