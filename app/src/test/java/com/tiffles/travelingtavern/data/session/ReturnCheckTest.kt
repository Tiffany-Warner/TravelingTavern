package com.tiffles.travelingtavern.data.session

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Commands wait while the return check is closed; only the latest close opens it. */
class ReturnCheckTest {

    private val check = ReturnCheck()

    @Test
    fun `open at first, closed until opened with its token`() = runTest {
        assertTrue(check.await(1.seconds))

        val token = check.close()
        assertFalse(check.await(1.seconds))

        check.open(token)
        assertTrue(check.await(1.seconds))
    }

    @Test
    fun `an earlier check ending late doesn't open a later close`() = runTest {
        val first = check.close()
        check.close()

        check.open(first)

        assertFalse(check.await(1.seconds))
        assertFalse(check.isLatest(first))
    }
}
