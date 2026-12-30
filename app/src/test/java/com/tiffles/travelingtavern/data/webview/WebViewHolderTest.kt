package com.tiffles.travelingtavern.data.webview

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tiffles.travelingtavern.data.bridge.BridgeInstaller
import com.tiffles.travelingtavern.data.repository.ServerConfigRepositoryImpl
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** What the time limits make of a page load, told by the callbacks the WebView would send. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WebViewHolderTest {

    private val bridge: BridgeInstaller = mockk(relaxed = true) {
        every { isReady } returns MutableStateFlow(false)
        every { setupNeeded } returns MutableStateFlow(false)
    }
    private val repository: ServerConfigRepositoryImpl = mockk(relaxed = true) {
        every { observe() } returns emptyFlow()
        every { saves } returns MutableSharedFlow()
    }
    private val lease: LeaseStateStore = mockk(relaxed = true) {
        every { status } returns MutableStateFlow(LeaseStatus.NotReported)
    }

    private fun TestScope.holder() = WebViewHolder(
        ApplicationProvider.getApplicationContext(),
        repository,
        bridge,
        lease,
        mockk(relaxed = true),
        mockk(relaxed = true),
        backgroundScope
    )

    private val WebView.client: WebViewClient get() = shadowOf(this).webViewClient

    @Test
    fun `a page that began and never ends says so after 30 seconds, and a late end clears it`() = runTest {
        val holder = holder()
        val view = holder.webView
        view.client.onPageStarted(view, URL, null)
        view.client.onPageCommitVisible(view, URL)

        advanceTimeBy(29_000L)
        assertEquals(PageState.Loading, holder.pageState.value)
        advanceTimeBy(2_000L)
        assertEquals(PageState.Error(PageError.Slow), holder.pageState.value)

        view.client.onPageFinished(view, URL)
        assertEquals(PageState.Ready, holder.pageState.value)
    }

    @Test
    fun `a download the page starts is told, as the WebView saves nothing`() = runTest(UnconfinedTestDispatcher()) {
        val holder = holder()
        var told = 0
        backgroundScope.launch { holder.filesNotSaved.collect { told++ } }

        val listener = checkNotNull(shadowOf(holder.webView).downloadListener)
        listener.onDownloadStart("blob:$URL", "", "", "application/json", 10L)

        assertEquals(1, told)
    }

    private companion object {
        const val URL = "http://192.0.2.1:8000/"
    }
}
