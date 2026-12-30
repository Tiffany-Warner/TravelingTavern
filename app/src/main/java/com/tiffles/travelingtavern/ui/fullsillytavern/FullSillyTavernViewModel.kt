package com.tiffles.travelingtavern.ui.fullsillytavern

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.domain.repository.FullSillyTavernBannerFlag
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.LeaseRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * [showBanner]: the first-visit banner ("Changes here save to your SillyTavern…").
 * [isFileNotSaved]: SillyTavern tried to save a file (an export), which gives none here.
 * [stuckPage]: what SillyTavern is stuck at; the banner with Refresh shows.
 */
data class FullSillyTavernUiState(
    val showBanner: Boolean = false,
    val stuckPage: StuckPage? = null,
    val isFileNotSaved: Boolean = false
)

/**
 * Full SillyTavern. Clean mode isn't switched here: the app shell turns it off while full SillyTavern is
 * the current destination ([com.tiffles.travelingtavern.ui.navigation.pageChromeFor]), so it
 * comes back on however full SillyTavern is left, and is never off after a fresh start.
 */
@HiltViewModel
class FullSillyTavernViewModel @Inject constructor(
    private val bannerFlag: FullSillyTavernBannerFlag,
    chat: ChatSessionRepository,
    page: PageRepository,
    private val lease: LeaseRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(FullSillyTavernUiState())
    val uiState: StateFlow<FullSillyTavernUiState> = _uiState.asStateFlow()

    init {
        // Read once: marking it seen right away must not hide it during this first visit.
        viewModelScope.launch {
            if (!bannerFlag.seen.first()) {
                _uiState.update { it.copy(showBanner = true) }
                bannerFlag.markSeen()
            }
        }
        viewModelScope.launch {
            chat.stuckPage.collect { stuck -> _uiState.update { it.copy(stuckPage = stuck) } }
        }
        viewModelScope.launch {
            page.filesNotSaved.collect { _uiState.update { it.copy(isFileNotSaved = true) } }
        }
    }

    /** The stuck banner's Refresh: the same reload as the lease's Refresh, only from the user's tap. */
    fun refreshStuckPage() {
        viewModelScope.launch { lease.refresh() }
    }

    fun dismissFileNotSaved() = _uiState.update { it.copy(isFileNotSaved = false) }

    fun dismissBanner() = _uiState.update { it.copy(showBanner = false) }
}
