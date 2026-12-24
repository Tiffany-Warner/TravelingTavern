package com.tiffles.travelingtavern.domain.model.characters.draft

/** Why there is no draft. */
enum class DraftFailureCause {
    /** The phone's request to SillyTavern got no answer. */
    ConnectionLost,

    /** SillyTavern got no connection to the AI. */
    AiUnreachable,
    KeyRejected,
    NoCredit,
    TooManyRequests,

    /** The service didn't take the request, most often because it is too long. */
    Refused,
    ServiceDown,

    /** Nothing was written, and the reply length was used up or went to thinking. */
    NoRoomLeft,
    Empty,

    /** The app waited its longest. */
    TimedOut,

    /** The app stopped it itself: it was in the background. */
    InBackground,

    /** SillyTavern's page reloaded, or another device took over. */
    PageReloaded,

    /** Something in SillyTavern stopped it, neither the user nor the app. */
    StoppedElsewhere,

    /** Not sent: no AI is connected any more. */
    NotConnected,

    /** Not sent: SillyTavern is writing a reply. */
    ReplyRunning,

    /** Not sent: Memory Books is making something. */
    MemoryBooksWorking,

    /** Nobody said why. */
    Unknown
}

/** [serviceWords]: what the AI service itself said, when that says more than [cause]. [toString] never shows it. */
data class DraftFailure(val cause: DraftFailureCause, val serviceWords: String? = null) {
    override fun toString() = "DraftFailure($cause)"
}

/**
 * What is known about a request that failed. [status] is the AI service's own; [serverStatus] is
 * SillyTavern's, which it also uses when it only knows that something went wrong. [words] are the
 * service's, or the name of a status. [toString] never shows them.
 */
data class DraftErrorFacts(val status: Int? = null, val serverStatus: Int? = null, val words: String? = null) {
    override fun toString() = "DraftErrorFacts(status=$status, serverStatus=$serverStatus)"
}

/** The one place that turns facts into a cause. A cause the facts don't show is never named. */
object DraftFailures {

    /** SillyTavern's text for an account without credit: its error says nothing else. */
    private const val QUOTA_ERROR = "[object Object]"

    /** The names services and servers use for a status, which say nothing a cause doesn't. */
    private val statusNames = mapOf(
        "bad request" to 400, "unauthorized" to 401, "payment required" to 402, "forbidden" to 403, "not found" to 404,
        "request timeout" to 408, "payload too large" to 413, "content too large" to 413, "request entity too large" to 413,
        "unprocessable entity" to 422, "unprocessable content" to 422, "too many requests" to 429,
        "internal server error" to 500, "not implemented" to 501, "bad gateway" to 502,
        "service unavailable" to 503, "gateway timeout" to 504, "gateway time-out" to 504
    )
    private val unreachable = words("connection refused|econnrefused|econnreset|enotfound|etimedout|ehostunreach|eai_again|socket hang up|getaddrinfo|failed, reason:|^fetch failed$")
    private val badKey = words("(invalid|incorrect|wrong|missing|no|expired) api.?key|api.?key.{0,30}(not valid|invalid|incorrect|missing|expired|not found)|invalid authentication|authentication failed")
    private val noCredit = words("insufficient (credit|quota|balance|fund)|out of credit|credit balance is too low|payment required")
    private val tooLong = words("context (length|window|size|limit)|(prompt|request|input|message|text) (is |was )?too (long|large)|too many tokens|maximum (number of )?tokens|token limit|exceeds? .{0,40}context")
    private val rateLimit = words("rate.?limit|too many requests|exceeded your current quota")

    fun of(facts: DraftErrorFacts): DraftFailure {
        val words = facts.words?.trim().orEmpty()
        val named = statusNames[words.trimEnd('.').lowercase()]
        val isOwnStatusOnly = facts.serverStatus != null && (words.isEmpty() || named != null)
        return when {
            words == QUOTA_ERROR -> DraftFailure(DraftFailureCause.NoCredit)
            unreachable in words -> DraftFailure(DraftFailureCause.AiUnreachable)
            isOwnStatusOnly -> DraftFailure(DraftFailureCause.Unknown)
            else -> DraftFailure(
                cause = causeInWords(words) ?: causeOf(facts.status ?: named ?: facts.serverStatus?.takeIf { it < 500 }) ?: DraftFailureCause.Unknown,
                serviceWords = words.takeIf { it.isNotEmpty() && named == null }
            )
        }
    }

    /** An answer without text. [lengthReached]: it ended at its limit. */
    fun ofEmptyAnswer(lengthReached: Boolean, onlyThinking: Boolean): DraftFailure =
        DraftFailure(if (lengthReached || onlyThinking) DraftFailureCause.NoRoomLeft else DraftFailureCause.Empty)

    private fun causeInWords(words: String): DraftFailureCause? = when {
        badKey in words -> DraftFailureCause.KeyRejected
        noCredit in words -> DraftFailureCause.NoCredit
        rateLimit in words -> DraftFailureCause.TooManyRequests
        tooLong in words -> DraftFailureCause.Refused
        else -> null
    }

    private fun causeOf(status: Int?): DraftFailureCause? = when (status) {
        401 -> DraftFailureCause.KeyRejected
        402 -> DraftFailureCause.NoCredit
        429 -> DraftFailureCause.TooManyRequests
        400, 413, 422 -> DraftFailureCause.Refused
        in 500..504 -> DraftFailureCause.ServiceDown
        else -> null
    }

    private fun words(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    private operator fun Regex.contains(text: String): Boolean = containsMatchIn(text)
}
