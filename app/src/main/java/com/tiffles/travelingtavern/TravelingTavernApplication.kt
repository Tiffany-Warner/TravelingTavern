package com.tiffles.travelingtavern

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.tiffles.travelingtavern.data.repository.AppearanceRepositoryImpl
import com.tiffles.travelingtavern.data.repository.ChatBackgroundRepositoryImpl
import com.tiffles.travelingtavern.data.repository.ChatDisplayRepositoryImpl
import com.tiffles.travelingtavern.data.repository.VisualNovelRepositoryImpl
import com.tiffles.travelingtavern.data.session.LeaseLifecycle
import com.tiffles.travelingtavern.data.session.LeaseReportRecovery
import com.tiffles.travelingtavern.data.session.LoginRefusalReload
import com.tiffles.travelingtavern.data.session.PersonaSyncSwitch
import com.tiffles.travelingtavern.data.lifecycle.AppForegroundTracker
import com.tiffles.travelingtavern.data.voice.VoiceNoteMaker
import com.tiffles.travelingtavern.di.ImageClient
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class TravelingTavernApplication : Application(), SingletonImageLoader.Factory {

    /** The app's client plus the WebView's cookies, so pictures get the server's login and sign-in session. */
    @Inject
    @field:ImageClient
    lateinit var imageClient: Lazy<OkHttpClient>

    @Inject
    lateinit var foregroundTracker: AppForegroundTracker

    /** Foreground and background for the session lease and the page's `setAppState`. */
    @Inject
    lateinit var leaseLifecycle: LeaseLifecycle

    /** Turns the page's persona re-read off once `leaseInfo` reports the desktop extension. */
    @Inject
    lateinit var personaSyncSwitch: PersonaSyncSwitch

    /** Asks the page for its lease state again if a report was lost before the bridge was ready. */
    @Inject
    lateinit var leaseReportRecovery: LeaseReportRecovery

    /** Reloads once when the server refuses the lease read (a rejected login, a lost sign-in). */
    @Inject
    lateinit var loginRefusalReload: LoginRefusalReload

    /** The saved light or dark choice, applied at every start. */
    @Inject
    lateinit var appearance: AppearanceRepositoryImpl

    /** How chats look, read at every start. */
    @Inject
    lateinit var chatDisplay: ChatDisplayRepositoryImpl

    /** Visual novel mode, read at every start. */
    @Inject
    lateinit var visualNovel: VisualNovelRepositoryImpl

    /** The pictures behind chats, read at every start. */
    @Inject
    lateinit var chatBackgrounds: ChatBackgroundRepositoryImpl

    /** Makes the audio of a voice note when the page asks for it. */
    @Inject
    lateinit var voiceNoteMaker: VoiceNoteMaker

    override fun onCreate() {
        super.onCreate()
        appearance.start()
        chatDisplay.start()
        visualNovel.start()
        chatBackgrounds.start()
        foregroundTracker.start()
        leaseLifecycle.start()
        personaSyncSwitch.start()
        leaseReportRecovery.start()
        loginRefusalReload.start()
        voiceNoteMaker.start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { imageClient.get() })) }
            .crossfade(true)
            .build()
}
