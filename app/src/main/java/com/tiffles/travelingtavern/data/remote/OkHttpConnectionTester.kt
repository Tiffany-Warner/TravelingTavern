package com.tiffles.travelingtavern.data.remote

import android.util.Log
import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.domain.repository.ConnectionTester
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import okhttp3.HttpUrl

/**
 * `GET {baseUrl}/` with a 10 s timeout. SillyTavern is recognized by its page title,
 * verified against SillyTavern 1.19.0 whose index page carries `<title>SillyTavern</title>`.
 * With SillyTavern's user accounts on, its sign-in page (`/login`, same title) also passes: the
 * server is right, and the app then asks the user to sign in once in full SillyTavern.
 */
class OkHttpConnectionTester @Inject constructor(
    sharedClient: OkHttpClient
) : ConnectionTester {

    private val client: OkHttpClient = sharedClient.newBuilder()
        .callTimeout(TIMEOUT.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        .build()

    override suspend fun test(baseUrl: String, username: String?, password: String?): ConnectionResult =
        withContext(Dispatchers.IO) {
            val url = baseUrl.toHttpUrlOrNull() ?: return@withContext ConnectionResult.InvalidUrl
            val request = buildRequest(url, username, password)
            val hasCredentials = username != null && password != null

            // A fresh jar per test: no cookie outlives it or reaches the WebView.
            val testClient = client.newBuilder().cookieJar(SessionCookieJar()).build()
            try {
                testClient.newCall(request).execute().use { response ->
                    movedTo(url, response) ?: classify(response, hasCredentials)
                }
            } catch (e: IOException) {
                Log.d(TAG, "Connection test failed: ${e.javaClass.simpleName}")
                ConnectionResult.Unreachable
            }
        }

    private fun buildRequest(url: HttpUrl, username: String?, password: String?): Request {
        val builder = Request.Builder()
            .url(url.newBuilder().encodedPath("/").build())
            // Only the login typed on Connect, never the saved one the shared client would add.
            .tag(SkipSavedAuth::class.java, SkipSavedAuth)
        if (username != null && password != null) {
            builder.header("Authorization", Credentials.basic(username, password, Charsets.UTF_8))
        }
        return builder.build()
    }

    /**
     * The answer came from another server than the one asked: the page would leave the app's server too, and
     * no login was sent there. SillyTavern's own redirect to its sign-in page stays on the same one.
     */
    private fun movedTo(asked: HttpUrl, response: Response): ConnectionResult.Moved? {
        val answered = response.request.url
        val isSame = answered.scheme == asked.scheme && answered.host == asked.host && answered.port == asked.port
        return if (isSame) null else ConnectionResult.Moved(answered.resolve("/").toString().removeSuffix("/"))
    }

    private fun classify(response: Response, hasCredentials: Boolean): ConnectionResult = when {
        response.code == HttpURLConnection.HTTP_UNAUTHORIZED ->
            if (hasCredentials) ConnectionResult.AuthFailed else ConnectionResult.AuthRequired

        response.isSuccessful ->
            if (looksLikeSillyTavern(response)) ConnectionResult.Success else ConnectionResult.NotSillyTavern

        // SillyTavern's basic auth answers 429 to every login from an address after too many
        // failed ones (5 a minute by default), before it checks the password.
        response.code == HTTP_TOO_MANY_REQUESTS -> ConnectionResult.TooManyAttempts

        response.code == HttpURLConnection.HTTP_FORBIDDEN -> ConnectionResult.Refused

        response.code >= HttpURLConnection.HTTP_INTERNAL_ERROR -> ConnectionResult.ServerError(response.code)

        else -> ConnectionResult.NotSillyTavern
    }

    private fun looksLikeSillyTavern(response: Response): Boolean {
        val html = response.peekBody(MAX_BODY_BYTES).string()
        return TITLE_REGEX.containsMatchIn(html)
    }

    private companion object {
        const val TAG = "ConnectionTester"
        val TIMEOUT = 10.seconds
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val MAX_BODY_BYTES = 64L * 1024
        val TITLE_REGEX = Regex("<title>\\s*SillyTavern\\s*</title>", RegexOption.IGNORE_CASE)
    }
}
