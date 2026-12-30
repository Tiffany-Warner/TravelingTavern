package com.tiffles.travelingtavern.ui.settings.memorybooks

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure

/** What the page side of a Memory Books settings screen depends on: a prompt reload, Memory Books' report, the page's load state. */
internal data class PageSide(val reloading: PromptReload, val availability: MemoryBooksAvailability, val page: PageState) {
    /** Memory Books isn't there yet but may be in a moment: the page is reloading, or hasn't said (a bounded wait). */
    private val mayComeBack: Boolean get() = reloading.reloadingPage() || availability == MemoryBooksAvailability.Checking

    /**
     * What a Memory Books settings screen shows in place of its content; null: its content. [isOn]: Memory Books is there.
     * A page reload (after a save or any other) drops Memory Books for a moment; it isn't off then.
     */
    fun gate(isOn: Boolean): PageGate? = when {
        page is PageState.Error -> PageGate.ServerError(page.error)
        isOn -> null
        mayComeBack -> PageGate.Loading
        else -> PageGate.Off
    }
}

/** Why a Memory Books settings screen can't show its content. */
internal sealed interface PageGate {
    data class ServerError(val error: PageError) : PageGate
    data object Loading : PageGate
    data object Off : PageGate
}

internal fun Result<*>.failure(): MemoryBooksFailure? = (exceptionOrNull() as? MemoryBooksException)?.failure

private fun PromptReload.reloadingPage(): Boolean =
    this == PromptReload.Reloading || this == PromptReload.NextLoad
