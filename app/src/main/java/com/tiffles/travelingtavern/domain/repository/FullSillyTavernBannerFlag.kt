package com.tiffles.travelingtavern.domain.repository

import kotlinx.coroutines.flow.Flow

/** Whether full SillyTavern's first-visit banner ("Changes here save to your SillyTavern…") was shown. */
interface FullSillyTavernBannerFlag {
    val seen: Flow<Boolean>

    suspend fun markSeen()
}
