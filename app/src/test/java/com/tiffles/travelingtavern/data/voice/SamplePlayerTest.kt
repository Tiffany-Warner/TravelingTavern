package com.tiffles.travelingtavern.data.voice

import com.tiffles.travelingtavern.domain.model.voice.PlayingEnd
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class SamplePlayerTest {

    @Test
    fun `sound that is taken as it starts was unheard, in the middle it wasn't`() {
        assertTrue(wasUnheard(PlayingEnd.Interrupted, Duration.ZERO))
        assertTrue(wasUnheard(PlayingEnd.Interrupted, 199.milliseconds))
        assertFalse(wasUnheard(PlayingEnd.Interrupted, 200.milliseconds))
        assertFalse(wasUnheard(PlayingEnd.Interrupted, 3.seconds))
    }

    @Test
    fun `an end or a failure isn't another app's doing`() {
        assertFalse(wasUnheard(PlayingEnd.Finished, Duration.ZERO))
        assertFalse(wasUnheard(PlayingEnd.Failed, Duration.ZERO))
    }
}
