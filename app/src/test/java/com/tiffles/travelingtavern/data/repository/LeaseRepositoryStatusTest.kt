package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseGate
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.LeaseAction
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** A page that failed to load shows its own error, not the lease's parked scrim. */
@OptIn(ExperimentalCoroutinesApi::class)
class LeaseRepositoryStatusTest {

    private val store = LeaseStateStore(appLeaseVersion = 1)
    private val bridge = BridgeRepository(store)
    private val pageState = MutableStateFlow<PageState>(PageState.Loading)
    private val holder: WebViewHolder = mockk(relaxed = true) {
        every { pageState } returns this@LeaseRepositoryStatusTest.pageState
    }
    private val gate: LeaseGate = mockk {
        every { waiting } returns MutableStateFlow(false)
        every { stillLoading } returns MutableSharedFlow()
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
        Dispatchers.resetMain()
    }

    private fun TestScope.repository() = LeaseRepositoryImpl(
        store, mockk<BridgeClient>(relaxed = true), bridge, holder, gate, FakePromptFlag(),
        backgroundScope, appLeaseVersion = 1
    )

    private fun parkedUnreadable() = bridge.onRawMessage(
        """{"v":1,"type":"leaseState","state":"parked","reason":"unreadable","pageId":"t1.l1","epoch":3,""" +
            """"busy":false,"connected":false,"origin":"http://192.0.2.1:8000",""" +
            """"actions":["useHere","refresh","takeOverAnyway","turnOffProtection"]}"""
    )

    @Test
    fun `the scrim is hidden while the page failed and comes back after a good load`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        pageState.value = PageState.Error(PageError.AuthFailed)
        parkedUnreadable()

        assertEquals(LeaseStatus.NotReported, repository.status.value)

        pageState.value = PageState.Ready
        assertEquals(ParkReason.Unreadable, (repository.status.value as LeaseStatus.Parked).reason)
    }

    @Test
    fun `the store keeps the parked state, so the pre-check still refuses commands`() = runTest(UnconfinedTestDispatcher()) {
        repository()
        pageState.value = PageState.Error(PageError.AuthFailed)
        parkedUnreadable()

        assertEquals(ParkReason.Unreadable, (store.status.value as LeaseStatus.Parked).reason)
    }

    @Test
    fun `a parked page while loading or loaded keeps its scrim`() {
        val parked = LeaseStatus.Parked(ParkReason.Held, listOf(LeaseAction.UseHere))

        assertEquals(parked, shownLeaseStatus(parked, PageState.Loading))
        assertEquals(parked, shownLeaseStatus(parked, PageState.Ready))
    }

    @Test
    fun `a parked page waiting on SillyTavern's welcome popup keeps its scrim`() {
        val page = PageState.Error(PageError.SetupNeeded)
        val parked = LeaseStatus.Parked(ParkReason.Held)
        assertEquals(parked, shownLeaseStatus(parked, page))
        assertEquals(LeaseStatus.VersionMismatch(), shownLeaseStatus(LeaseStatus.VersionMismatch(), page))
    }

    @Test
    fun `every other page error hides parked and restart scrims`() {
        val errors = listOf(
            PageError.AuthFailed, PageError.Unreachable, PageError.HttpError(code = 502),
            PageError.SignInRequired, PageError.ServerNotAllowed, PageError.WebViewOutdated
        )
        errors.forEach { error ->
            val page = PageState.Error(error)
            assertEquals(LeaseStatus.NotReported, shownLeaseStatus(LeaseStatus.Parked(ParkReason.Unreadable), page))
            assertEquals(LeaseStatus.NotReported, shownLeaseStatus(LeaseStatus.VersionMismatch(), page))
        }
    }

    @Test
    fun `protection off and no document start stay through a page error`() {
        val page = PageState.Error(PageError.AuthFailed)

        assertEquals(LeaseStatus.Off, shownLeaseStatus(LeaseStatus.Off, page))
        assertEquals(LeaseStatus.NoDocumentStart, shownLeaseStatus(LeaseStatus.NoDocumentStart, page))
    }
}
