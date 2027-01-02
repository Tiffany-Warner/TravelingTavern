package com.tiffles.travelingtavern.ui.components

import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditorConnectionViewModelTest {

    private val page = FakePageRepository()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a page error shows until the page loads again, and Retry loads the page`() {
        val viewModel = EditorConnectionViewModel(page)
        assertNull(viewModel.error.value)

        page.pageState.value = PageState.Error(PageError.Unreachable)
        assertEquals(PageError.Unreachable, viewModel.error.value)

        viewModel.retry()
        assertEquals(1, page.retryCalls)
        page.pageState.value = PageState.Loading
        assertNull(viewModel.error.value)
    }
}
