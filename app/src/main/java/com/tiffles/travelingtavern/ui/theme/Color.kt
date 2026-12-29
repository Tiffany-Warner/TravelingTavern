package com.tiffles.travelingtavern.ui.theme

import androidx.compose.ui.graphics.Color

// Quiet, neutral palette with a single warm amber accent.
// The characters' avatars supply the color; everything else stays neutral.

// Accent — amber
val AmberLight = Color(0xFF9A6300)
val OnAmberLight = Color(0xFFFFFFFF)
val AmberContainerLight = Color(0xFFFFDDB0)
val OnAmberContainerLight = Color(0xFF2C1700)

val AmberDark = Color(0xFFFFB955)
val OnAmberDark = Color(0xFF3D2A00)
val AmberContainerDark = Color(0xFF5C4200)
val OnAmberContainerDark = Color(0xFFFFDDB0)

// Messages in Chat, made for reading (`--tt-own-card`, `--tt-on-own-card` and the narration colors in clean-theme.css).
val OwnMessageCardDark = Color(0xFF4A3600)
val OnOwnMessageCardDark = Color(0xFFFFF8EC)
val NarrationLight = Color(0xFF4A4A4A)
val NarrationDark = Color(0xFFC6C6C6)

// Neutrals — light. BackgroundLight and BackgroundDark are also in res/values(-night)/colors.xml, for
// the window behind the app: XML can't read these.
val BackgroundLight = Color(0xFFF7F7F7)
val SurfaceLight = Color(0xFFFFFFFF)
val SurfaceContainerLowLight = Color(0xFFF9F9F9)
val SurfaceContainerLight = Color(0xFFF2F2F2)
val SurfaceContainerHighLight = Color(0xFFECECEC)
val SurfaceContainerHighestLight = Color(0xFFE6E6E6)
val SurfaceVariantLight = Color(0xFFE6E6E6)
val OnSurfaceLight = Color(0xFF111111)
val OnSurfaceVariantLight = Color(0xFF616161)
val OutlineLight = Color(0xFFBDBDBD)
val OutlineVariantLight = Color(0xFFE0E0E0)

// Neutrals — dark
val BackgroundDark = Color(0xFF0F0F0F)
val SurfaceDark = Color(0xFF0F0F0F)
val SurfaceContainerLowDark = Color(0xFF161616)
val SurfaceContainerDark = Color(0xFF1C1C1C)
val SurfaceContainerHighDark = Color(0xFF242424)
val SurfaceVariantDark = Color(0xFF2A2A2A)
val OnSurfaceDark = Color(0xFFF5F5F5)
val OnSurfaceVariantDark = Color(0xFFA3A3A3)
val OutlineDark = Color(0xFF525252)
val OutlineVariantDark = Color(0xFF333333)

// Text on the dark scrim over a character portrait — the image is the same in both themes,
// so this is too.
val OnImageScrim = Color(0xFFFFFFFF)

// See-through bars on a character's picture, in both themes: secondary text, and the message field and chips.
val OnPictureVariant = Color(0xFFDDDDDD)
val OnPictureContainer = Color(0x24FFFFFF)

// Status "ok" (a Settings row's green check): green for status only, never decoration.
// Contrast against the surface: light 5.1:1 on #FFFFFF, dark 9.5:1 on #0F0F0F (3:1 needed).
val StatusOkLight = Color(0xFF2E7D32)
val StatusOkDark = Color(0xFF81C784)
