package com.tiffles.travelingtavern.ui.chat.pictures

import android.content.res.Resources
import androidx.annotation.StringRes
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.UndescribedMoment
import com.tiffles.travelingtavern.ui.characters.create.draft.textRes

/** Why the chat's AI didn't describe the moment: Draft with AI's own words, except where those are about a draft. */
@StringRes
internal fun DraftFailureCause.momentTextRes(): Int = when (this) {
    DraftFailureCause.Refused -> R.string.make_picture_failed_refused
    DraftFailureCause.NoRoomLeft -> R.string.make_picture_failed_no_room
    DraftFailureCause.Empty -> R.string.make_picture_failed_empty
    DraftFailureCause.TimedOut -> R.string.make_picture_failed_timed_out
    DraftFailureCause.InBackground -> R.string.make_picture_failed_background
    DraftFailureCause.PageReloaded -> R.string.make_picture_failed_reloaded
    DraftFailureCause.StoppedElsewhere -> R.string.make_picture_failed_stopped
    DraftFailureCause.Unknown -> R.string.make_picture_failed_unknown
    else -> textRes()
}

/** The lines on the card of a moment that wasn't described; without a failure, the connection profile for it is gone. */
internal fun UndescribedMoment.momentLines(resources: Resources): List<String> =
    failure?.momentLines(resources) ?: listOf(resources.getString(R.string.picture_describer_gone))

/** The lines under "Your chat AI didn't describe the moment.". The AI service's own words replace "didn't say why". */
internal fun DraftFailure.momentLines(resources: Resources): List<String> = listOfNotNull(
    resources.getString(cause.momentTextRes()).takeUnless { cause == DraftFailureCause.Unknown && serviceWords != null },
    serviceWords?.let { resources.getString(R.string.draft_service_said, it) }
)

/** Why no picture was begun. Not for [PictureStart.NotConnected], which has a button too. */
@StringRes
internal fun PictureStart.textRes(): Int = when (this) {
    PictureStart.AlreadyMaking -> R.string.make_picture_busy
    PictureStart.Stale -> R.string.chat_message_changed
    PictureStart.ChatLoading -> R.string.chat_loading
    PictureStart.ChatNotLoaded -> R.string.chat_not_loaded
    PictureStart.Busy -> R.string.chat_reply_busy
    PictureStart.NotConnected -> R.string.chat_not_connected
    PictureStart.MemoryBooksWorking -> R.string.draft_blocked_memory_books
    PictureStart.Full -> R.string.make_picture_full
    PictureStart.Begun, PictureStart.Failed -> R.string.chat_action_failed
}
