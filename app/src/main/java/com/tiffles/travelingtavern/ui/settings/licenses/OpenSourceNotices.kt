package com.tiffles.travelingtavern.ui.settings.licenses

import androidx.annotation.RawRes
import com.tiffles.travelingtavern.R

/**
 * One third-party notice on the licenses screen: [name] and what it is in the app ([usedFor]),
 * under [licenseName], whose full text is the raw resource [text].
 */
data class OpenSourceNotice(
    val name: String,
    val usedFor: String,
    val licenseName: String,
    @RawRes val text: Int
)

/**
 * The hand-maintained list of third-party notices (1.8 spec: "a simple hand-maintained list").
 * Update it when a runtime dependency or bundled file is added. Every runtime library is Apache
 * 2.0 by its POM (checked 2026-11-29), so they share one entry, except what libraries copy into
 * their own jars: protobuf-lite inside DataStore and Tink (BSD-3-Clause) and the Public Suffix
 * List inside OkHttp (MPL 2.0). Check the jars too, not only the POMs. Library and license names
 * are proper names, so they aren't translated.
 */
object OpenSourceNotices {
    val all: List<OpenSourceNotice> = listOf(
        OpenSourceNotice(
            name = "TravelingTavern Extension (session-lease.js)",
            usedFor = "The session lease script bundled in the app",
            licenseName = "GNU AGPL v3.0 only",
            text = R.raw.license_agpl_3_0
        ),
        OpenSourceNotice(
            name = "Aegis SillyTavern Android wrapper",
            usedFor = "File chooser and permission handling, ported",
            licenseName = "ISC License",
            text = R.raw.license_isc_aegis
        ),
        OpenSourceNotice(
            name = "Inter",
            usedFor = "The app's typeface",
            licenseName = "SIL Open Font License 1.1",
            text = R.raw.license_inter_ofl
        ),
        OpenSourceNotice(
            name = "Protocol Buffers (inside DataStore and Tink)",
            usedFor = "Saving settings, and the encryption of your server login",
            licenseName = "BSD 3-Clause License",
            text = R.raw.license_bsd_3_protobuf
        ),
        OpenSourceNotice(
            name = "Public Suffix List (inside OkHttp)",
            usedFor = "Telling web addresses apart for network requests",
            licenseName = "Mozilla Public License 2.0",
            text = R.raw.license_mpl_2_0_public_suffix
        ),
        OpenSourceNotice(
            name = "Libraries under the Apache License 2.0",
            usedFor = "Android Jetpack (AndroidX), Jetpack Compose, Material 3 and Material Icons, " +
                "Kotlin and kotlinx (coroutines, serialization), Compose Multiplatform, Dagger and Hilt, " +
                "OkHttp and Okio, Coil, Tink, Gson, Guava, Accompanist, Error Prone annotations, " +
                "JSR 305 annotations, javax.inject and Jakarta Inject, JSpecify",
            licenseName = "Apache License 2.0",
            text = R.raw.license_apache_2_0
        )
    )
}
