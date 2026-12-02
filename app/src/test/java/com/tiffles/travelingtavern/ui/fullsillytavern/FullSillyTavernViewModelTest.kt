package com.tiffles.travelingtavern.ui.fullsillytavern

import com.tiffles.travelingtavern.data.settings.FullSillyTavernBannerFlag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The first-visit banner on full SillyTavern (1.8). */
@OptIn(ExperimentalCoroutinesApi::class)
class FullSillyTavernViewModelTest {

    private class FakeBannerFlag(seen: Boolean) : FullSillyTavernBannerFlag {
        val state = MutableStateFlow(seen)
        override val seen: Flow<Boolean> = state

        override suspend fun markSeen() {
            state.value = true
        }
    }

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

        val viewModel = FullSillyTavernViewModel(flag)

        assertTrue(viewModel.uiState.value.showBanner)
        assertTrue(flag.state.value)
    }

    @Test
    fun `the banner stays for the whole first visit even though it's marked seen`() {
        val flag = FakeBannerFlag(seen = false)
        val viewModel = FullSillyTavernViewModel(flag)

        flag.state.value = true

        assertTrue(viewModel.uiState.value.showBanner)
    }

    @Test
    fun `later visits show no banner`() {
        val viewModel = FullSillyTavernViewModel(FakeBannerFlag(seen = true))

        assertFalse(viewModel.uiState.value.showBanner)
    }

    @Test
    fun `dismissing hides the banner`() {
        val viewModel = FullSillyTavernViewModel(FakeBannerFlag(seen = false))

        viewModel.dismissBanner()

        assertFalse(viewModel.uiState.value.showBanner)
    }
}
