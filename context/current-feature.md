# Current Feature

Chore: app icon refresh before 1.0.0 — `0.1.46` (branch `chore/app-icon`) — **Completed**

## Status

**Completed (2026-12-02):** icon layers, brand SVG and the `AppLogo` border; checked on the emulator except the reply notification (on the 1.0.0 test list).

## Goal

A new launcher icon: the same tavern shape with the colors inverted (off-white `#FBF8F4` background, wine `#7A2435` tavern), rounded corners and about 6% bigger. `versionCode` 74.

- New source design in `docs/brand/travelingtavern_logo_wine.svg` (1024 × 1024, `rx="224"` rounded square): the tavern is one outline path with the door as part of the outline (no even-odd), plus the knob circle at (580, 664), r 24
- `ic_launcher_background.xml`: `#FBF8F4`
- `ic_launcher_foreground.xml`: the two paths in `#7A2435`; `ic_launcher_monochrome.xml`: the same in `#FFFFFF` (also the reply notification's small icon). Same frame as before: 72dp of the 108dp canvas, 18dp inset; the farthest corner (~412 of 469 units) fits the 66dp safe zone
- `AppLogo` (Connect screen) draws the launcher layers: in the light theme an off-white logo on the near-white background gets a 1dp `outlineVariant` border on its clip shape if it loses its edge
- Mipmap XMLs unchanged

## Checks

On the emulator: home screen icon (circle mask) on a dark and a light wallpaper, themed icons on, the Connect screen logo in light and dark, the reply notification's small icon. Pixel 8: user.

## Known limits

- Reply notification's small icon not seen on the emulator (needs a real reply); it uses the same drawable as the themed icon, which showed correctly
- Not checked on the Pixel 8

## History

- **App icon refresh (`0.1.46`):** off-white `#FBF8F4` background and a wine `#7A2435` tavern (one outline path with rounded corners, about 6% bigger, same 72dp frame); themed icon and notification small icon use the same paths; `AppLogo` got a 1dp `outlineVariant` border so its edge shows in the light theme. Checked on the emulator: home screen (dark wallpaper), app drawer (light), themed icons, Connect logo light and dark. Not verified: the reply notification's small icon (1.0.0 list), Pixel 8
