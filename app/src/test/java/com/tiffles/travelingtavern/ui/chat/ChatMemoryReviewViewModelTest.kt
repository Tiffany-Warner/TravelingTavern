package com.tiffles.travelingtavern.ui.chat

import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.memoryPreview
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMemoryReviewViewModelTest {

    private val repository = FakeMemoryBooksRepository()
    private val vm = ChatMemoryReviewViewModel(repository)

    @Test
    fun `a preview is opened once`() {
        repository.preview.value = memoryPreview(id = 7)

        assertTrue(vm.claim(7))
        assertFalse(vm.claim(7))
    }
}
