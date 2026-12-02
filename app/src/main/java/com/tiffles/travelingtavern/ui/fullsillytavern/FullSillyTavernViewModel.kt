package com.tiffles.travelingtavern.ui.fullsillytavern

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.data.settings.FullSillyTavernBannerFlag
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** [showBanner]: the first-visit banner ("Changes here save to your SillyTavern…"). */
data class FullSillyTavernUiState(val showBanner: Boolean = false)

/**
 * Full SillyTavern (1.8). Clean mode isn't switched here: the app shell turns it off while full SillyTavern is
 * the current destination ([com.tiffles.travelingtavern.ui.navigation.pageChromeFor]), so it
 * comes back on however full SillyTavern is left, and is never off after a fresh start.
 */
@HiltViewModel
class FullSillyTavernViewModel @Inject constructor(
    private val bannerFlag: FullSillyTavernBannerFlag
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
    }

    fun dismissBanner() = _uiState.update { it.copy(showBanner = false) }
}
