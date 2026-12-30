package com.tiffles.travelingtavern.ui.fullsillytavern

import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.domain.repository.FullSillyTavernBannerFlag
import com.tiffles.travelingtavern.domain.FakeChatSessionRepository
import com.tiffles.travelingtavern.domain.FakeLeaseRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The first-visit banner and the stuck-saving banner on full SillyTavern. */
@OptIn(ExperimentalCoroutinesApi::class)
class FullSillyTavernViewModelTest {

    private class FakeBannerFlag(seen: Boolean) : FullSillyTavernBannerFlag {
        val state = MutableStateFlow(seen)
        override val seen: Flow<Boolean> = state

        override suspend fun markSeen() {
            state.value = true
        }
    }

    private val chat = FakeChatSessionRepository()
    private val lease = FakeLeaseRepository()
    private val page = FakePageRepository()

    private fun createViewModel(flag: FullSillyTavernBannerFlag) = FullSillyTavernViewModel(flag, chat, page, lease)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `the first visit shows the banner and remembers it was seen`() {
        val flag = FakeBannerFlag(seen = false)

        val viewModel = createViewModel(flag)

        assertTrue(viewModel.uiState.value.showBanner)
        assertTrue(flag.state.value)
    }

    @Test
    fun `the banner stays for the whole first visit even though it's marked seen`() {
        val flag = FakeBannerFlag(seen = false)
        val viewModel = createViewModel(flag)

        flag.state.value = true

        assertTrue(viewModel.uiState.value.showBanner)
    }

    @Test
    fun `later visits show no banner`() {
        val viewModel = createViewModel(FakeBannerFlag(seen = true))

        assertFalse(viewModel.uiState.value.showBanner)
    }

    @Test
    fun `dismissing hides the banner`() {
        val viewModel = createViewModel(FakeBannerFlag(seen = false))

        viewModel.dismissBanner()

        assertFalse(viewModel.uiState.value.showBanner)
    }

    @Test
    fun `the stuck banner follows the repository`() {
        val viewModel = createViewModel(FakeBannerFlag(seen = true))
        assertNull(viewModel.uiState.value.stuckPage)

        chat.stuckPage.value = StuckPage.ReplySave
        assertEquals(StuckPage.ReplySave, viewModel.uiState.value.stuckPage)

        chat.stuckPage.value = null
        assertNull(viewModel.uiState.value.stuckPage)
    }

    @Test
    fun `a file that can't be saved is told until dismissed`() {
        val viewModel = createViewModel(FakeBannerFlag(seen = true))
        assertFalse(viewModel.uiState.value.isFileNotSaved)

        page.filesNotSaved.tryEmit(Unit)
        assertTrue(viewModel.uiState.value.isFileNotSaved)

        viewModel.dismissFileNotSaved()
        assertFalse(viewModel.uiState.value.isFileNotSaved)
    }

    @Test
    fun `the stuck banner's Refresh reloads the page only when tapped`() {
        val viewModel = createViewModel(FakeBannerFlag(seen = true))
        chat.stuckPage.value = StuckPage.ReplySave
        assertTrue(lease.leaseCalls.isEmpty())

        viewModel.refreshStuckPage()

        assertEquals(listOf("refresh"), lease.leaseCalls)
    }
}
