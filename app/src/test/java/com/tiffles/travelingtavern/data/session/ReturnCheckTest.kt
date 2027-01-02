package com.tiffles.travelingtavern.data.session

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Commands wait while the return check is closed; only the latest close opens it. */
class ReturnCheckTest {

    private val check = ReturnCheck()

    @Test
    fun `commands pass until the check is closed, and again once that check is opened`() = runTest {
        assertTrue(check.await(1.seconds))

        val token = check.close()
        assertFalse(check.await(1.seconds))

        check.open(token, reports = 7)
        assertTrue(check.await(1.seconds))
        assertEquals(7, check.reportsAtOpen)
    }

    @Test
    fun `an older check that ends late doesn't open a newer one`() = runTest {
        val first = check.close()
        check.close()

        check.open(first, reports = 7)

        assertFalse(check.await(1.seconds))
        assertEquals(0, check.reportsAtOpen)
        assertFalse(check.isLatest(first))
    }
}
