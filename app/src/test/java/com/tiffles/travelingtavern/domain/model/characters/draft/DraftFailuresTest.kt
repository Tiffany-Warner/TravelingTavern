package com.tiffles.travelingtavern.domain.model.characters.draft

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DraftFailuresTest {

    private fun cause(status: Int? = null, serverStatus: Int? = null, words: String? = null) =
        DraftFailures.of(DraftErrorFacts(status, serverStatus, words)).cause

    @Test
    fun `each cause is recognized by the status number and by the status text`() {
        val expected = mapOf(
            DraftFailureCause.KeyRejected to mapOf(401 to "Unauthorized"),
            DraftFailureCause.NoCredit to mapOf(402 to "Payment Required"),
            DraftFailureCause.TooManyRequests to mapOf(429 to "Too Many Requests"),
            DraftFailureCause.Refused to mapOf(400 to "Bad Request", 413 to "Payload Too Large", 422 to "Unprocessable Entity"),
            DraftFailureCause.ServiceDown to
                mapOf(500 to "Internal Server Error", 502 to "Bad Gateway", 503 to "Service Unavailable", 504 to "Gateway Timeout")
        )
        expected.forEach { (cause, statuses) ->
            statuses.forEach { (status, name) ->
                assertEquals("$status", cause, cause(status = status))
                assertEquals(name, cause, cause(words = name))
                assertNull("$name says nothing more", DraftFailures.of(DraftErrorFacts(words = name)).serviceWords)
            }
        }
    }

    @Test
    fun `SillyTavern's own error for a used-up quota counts as no credit`() {
        assertEquals(DraftFailure(DraftFailureCause.NoCredit), DraftFailures.of(DraftErrorFacts(words = "[object Object]")))
    }

    @Test
    fun `connection errors on the server count as the AI being unreachable`() {
        listOf("Connection refused", "connect ECONNREFUSED 192.0.2.1:5000", "request failed, reason: socket hang up").forEach {
            assertEquals(it, DraftFailure(DraftFailureCause.AiUnreachable), DraftFailures.of(DraftErrorFacts(serverStatus = 500, words = it)))
        }
    }

    @Test
    fun `the service's own words are kept, and can tell the cause`() {
        val long = "This model's maximum context length is 8192 tokens."
        assertEquals(DraftFailure(DraftFailureCause.Refused, long), DraftFailures.of(DraftErrorFacts(words = long)))
        assertEquals(DraftFailureCause.KeyRejected, cause(words = "Incorrect API key provided: sk-x"))
        assertEquals(DraftFailureCause.NoCredit, cause(status = 400, words = "Your credit balance is too low"))
        assertEquals(DraftFailureCause.TooManyRequests, cause(words = "Rate limit reached"))
        assertEquals(DraftFailureCause.TooManyRequests, cause(words = "You exceeded your current quota, please check your plan."))
        assertEquals(DraftFailure(DraftFailureCause.Unknown, "Prompt was blocked"), DraftFailures.of(DraftErrorFacts(words = "Prompt was blocked")))
    }

    @Test
    fun `without any useful detail the cause is unknown`() {
        assertEquals(DraftFailure(DraftFailureCause.Unknown), DraftFailures.of(DraftErrorFacts()))
        assertEquals(DraftFailureCause.Unknown, cause(status = 418))
        assertEquals(DraftFailureCause.Unknown, cause(serverStatus = 500))
        assertEquals(DraftFailure(DraftFailureCause.Unknown), DraftFailures.of(DraftErrorFacts(serverStatus = 500, words = "Internal Server Error")))
    }

    @Test
    fun `an empty answer is either out of room or simply empty`() {
        assertEquals(DraftFailureCause.NoRoomLeft, DraftFailures.ofEmptyAnswer(lengthReached = true, onlyThinking = false).cause)
        assertEquals(DraftFailureCause.NoRoomLeft, DraftFailures.ofEmptyAnswer(lengthReached = false, onlyThinking = true).cause)
        assertEquals(DraftFailureCause.Empty, DraftFailures.ofEmptyAnswer(lengthReached = false, onlyThinking = false).cause)
    }
}
