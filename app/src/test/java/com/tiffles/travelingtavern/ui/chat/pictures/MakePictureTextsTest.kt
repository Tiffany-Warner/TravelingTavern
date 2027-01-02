package com.tiffles.travelingtavern.ui.chat.pictures

import android.content.res.Resources
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class MakePictureTextsTest {

    private val resources: Resources = mockk {
        every { getString(any()) } answers { "text ${firstArg<Int>()}" }
        every { getString(R.string.draft_service_said, *anyVararg()) } answers { "said ${(args[1] as Array<*>).single()}" }
    }

    @Test
    fun `every reason a moment couldn't be described has its text`() {
        val texts = mapOf(
            DraftFailureCause.ConnectionLost to R.string.draft_failed_connection,
            DraftFailureCause.AiUnreachable to R.string.draft_failed_unreachable,
            DraftFailureCause.KeyRejected to R.string.draft_failed_key,
            DraftFailureCause.NoCredit to R.string.draft_failed_credit,
            DraftFailureCause.TooManyRequests to R.string.draft_failed_too_many,
            DraftFailureCause.Refused to R.string.make_picture_failed_refused,
            DraftFailureCause.ServiceDown to R.string.draft_failed_service_down,
            DraftFailureCause.NoRoomLeft to R.string.make_picture_failed_no_room,
            DraftFailureCause.Empty to R.string.make_picture_failed_empty,
            DraftFailureCause.TimedOut to R.string.make_picture_failed_timed_out,
            DraftFailureCause.InBackground to R.string.make_picture_failed_background,
            DraftFailureCause.PageReloaded to R.string.make_picture_failed_reloaded,
            DraftFailureCause.StoppedElsewhere to R.string.make_picture_failed_stopped,
            DraftFailureCause.NotConnected to R.string.draft_blocked_not_connected,
            DraftFailureCause.ReplyRunning to R.string.draft_blocked_reply,
            DraftFailureCause.MemoryBooksWorking to R.string.draft_blocked_memory_books,
            DraftFailureCause.Unknown to R.string.make_picture_failed_unknown
        )
        assertEquals(DraftFailureCause.entries.associateWith { texts.getValue(it) }, DraftFailureCause.entries.associateWith { it.momentTextRes() })
    }

    @Test
    fun `the service's own words follow the app's text, or stand alone when the reason is unknown`() {
        assertEquals(
            listOf("text ${R.string.draft_failed_credit}", "said Top up"),
            DraftFailure(DraftFailureCause.NoCredit, "Top up").momentLines(resources)
        )
        assertEquals(listOf("said Odd"), DraftFailure(DraftFailureCause.Unknown, "Odd").momentLines(resources))
        assertEquals(listOf("text ${R.string.make_picture_failed_unknown}"), DraftFailure(DraftFailureCause.Unknown).momentLines(resources))
    }

    @Test
    fun `every reason a picture couldn't be started has its text`() {
        val texts = mapOf(
            PictureStart.AlreadyMaking to R.string.make_picture_busy,
            PictureStart.Stale to R.string.chat_message_changed,
            PictureStart.ChatLoading to R.string.chat_loading,
            PictureStart.ChatNotLoaded to R.string.chat_not_loaded,
            PictureStart.Busy to R.string.chat_reply_busy,
            PictureStart.NotConnected to R.string.chat_not_connected,
            PictureStart.MemoryBooksWorking to R.string.draft_blocked_memory_books,
            PictureStart.Failed to R.string.chat_action_failed
        )
        texts.forEach { (why, text) -> assertEquals(why.name, text, why.textRes()) }
    }
}
