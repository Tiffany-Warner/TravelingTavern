package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.appearance.Rgb

/** Looks at characters' portraits, on the phone. */
interface PortraitRepository {
    /** The color for the portrait at [portraitUrl], see `pictureTint`; null when it can't be loaded. */
    suspend fun tint(portraitUrl: String): Rgb?

    /** Whether it is SillyTavern's question mark, so there is no portrait; null when that can't be told. */
    suspend fun isPlaceholder(portraitUrl: String): Boolean?
}
