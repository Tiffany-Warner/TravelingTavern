package com.tiffles.travelingtavern.data.service

/** What the reply service runs for; its notification names it. */
enum class ReplyServiceWork {
    Reply,

    /** A voice, a text or a picture from a service, or an emotion from SillyTavern's own model. */
    ServiceRequest
}

/**
 * Starts and stops the reply foreground service, which keeps the app's process, and so the
 * WebView's renderer and connections, out of the cached (frozen) state while a reply or a
 * service's answer finishes in the background.
 */
interface ReplyServiceController {

    /** The service can be used here: a `shortService`, Android 14 (API 34) and later. */
    val supported: Boolean

    /**
     * Starts the service for [work], or renews its time limit when it runs. Call only with the app in the foreground (Android refuses most
     * foreground-service starts from the background). False when it couldn't be started.
     */
    fun start(work: ReplyServiceWork): Boolean

    /** Stops the service, or makes it stop as soon as it has started. */
    fun stop()
}
