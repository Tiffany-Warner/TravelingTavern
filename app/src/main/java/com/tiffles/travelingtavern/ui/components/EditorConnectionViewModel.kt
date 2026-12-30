package com.tiffles.travelingtavern.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.PageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Whether SillyTavern's page couldn't be loaded, for [EditorConnection]. */
@HiltViewModel
class EditorConnectionViewModel @Inject constructor(private val page: PageRepository) : ViewModel() {

    /** Why the page couldn't be loaded; null while it loads or is there. */
    val error: StateFlow<PageError?> = page.pageState
        .map { (it as? PageState.Error)?.error }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun retry() = page.retry()
}
