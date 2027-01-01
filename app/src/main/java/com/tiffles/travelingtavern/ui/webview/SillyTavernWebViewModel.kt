package com.tiffles.travelingtavern.ui.webview

import android.app.Activity
import android.content.Intent
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.PageTheme
import com.tiffles.travelingtavern.data.bridge.PageVisualNovel
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.data.webview.WebViewHost
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackground
import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.repository.ChatBackgroundRepository
import com.tiffles.travelingtavern.domain.repository.ChatDisplayRepository
import com.tiffles.travelingtavern.domain.repository.VisualNovelRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SillyTavernWebUiState(
    val pageState: PageState = PageState.Loading,
    val canGoBack: Boolean = false
)

/**
 * Gives [SillyTavernWebView] access to the app's one WebView. The WebView itself lives in
 * the `@Singleton` [WebViewHolder], so it outlives this ViewModel and every screen.
 */
@HiltViewModel
class SillyTavernWebViewModel @Inject constructor(
    private val holder: WebViewHolder,
    private val client: BridgeClient,
    bridge: BridgeRepository,
    chatDisplay: ChatDisplayRepository,
    visualNovelRepository: VisualNovelRepository,
    chatBackgrounds: ChatBackgroundRepository
) : ViewModel() {

    /** Visual novel mode; null until the saved settings have been read. */
    val visualNovel: StateFlow<VisualNovelSettings?> = visualNovelRepository.settings

    /** The pictures behind chats, by character id; null until they have been read. */
    val backgrounds: StateFlow<Map<String, ChatBackground>?> = chatBackgrounds.backgrounds

    /** In visual novel mode's Full screen: the chat is at its end with the keyboard closed, so the face is free. */
    val isChatAtRest: StateFlow<Boolean> = bridge.isChatAtRest

    /** The size of messages' text; null until the saved choice has been read. */
    val textSize: StateFlow<MessageTextSize?> = chatDisplay.textSize

    /** The laughs and moods the AI adds show in a voice note's text; null until the saved choice has been read. */
    val showsEmotions: StateFlow<Boolean?> = chatDisplay.showsEmotions

    val uiState: StateFlow<SillyTavernWebUiState> =
        combine(holder.pageState, holder.canGoBack, ::SillyTavernWebUiState).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT),
            initialValue = SillyTavernWebUiState(holder.pageState.value, holder.canGoBack.value)
        )

    /** The shared WebView. Safe to hold: its context is swapped out on [detach]. */
    fun webView(): WebView = holder.webView

    fun attach(activity: Activity, host: WebViewHost) = holder.attach(activity, host)

    fun detach(activity: Activity, host: WebViewHost) = holder.detach(activity, host)

    fun retry() = holder.retry()

    /** The app's colors for the page's clean layout; re-sent by the installer after reloads. */
    fun setPageTheme(theme: PageTheme) {
        viewModelScope.launch { client.setPageTheme(theme) }
    }

    /** The size of messages' text for the page's clean layout; re-sent by the installer after reloads. */
    fun setTextSize(size: MessageTextSize) {
        viewModelScope.launch { client.setTextScale(size.scale) }
    }

    /** Whether voice notes show their emotions; re-sent by the installer after reloads. */
    fun setShowEmotions(isOn: Boolean) {
        viewModelScope.launch { client.setShowEmotions(isOn) }
    }

    /** Visual novel mode's look for the page's clean layout, null for off; re-sent by the installer after reloads. */
    fun setVisualNovel(look: PageVisualNovel?) {
        viewModelScope.launch { client.setVisualNovel(look) }
    }

    /** Whether the app draws a picture of its own behind the page; re-sent by the installer after reloads. */
    fun setChatBackground(on: Boolean) {
        viewModelScope.launch { client.setChatBackground(on) }
    }

    /** Clean theme on or off (off on full SillyTavern); remembered, so re-applied after reloads. */
    fun setCleanMode(enabled: Boolean) {
        viewModelScope.launch { client.setCleanMode(enabled) }
    }

    fun goBack() = holder.goBack()

    fun flushCookies() = holder.flushCookies()

    fun onFileChooserResult(resultCode: Int, data: Intent?) = holder.onFileChooserResult(resultCode, data)

    fun onPermissionsResult(granted: Map<String, Boolean>) = holder.onPermissionsResult(granted)

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
