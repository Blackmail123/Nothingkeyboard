# Nothing Keyboard (Unofficial Community IME)

A lightweight (~1.5 MB), 100% offline Android keyboard inspired by dot-matrix minimalist aesthetics.

> **Disclaimer:** This is an independent, community-made open-source project and is not affiliated with, endorsed by, or officially connected to Nothing Technology Limited.

## Highlights
- **100% Offline & Private:** Requests only `android.permission.VIBRATE`—zero internet permission, zero analytics, `allowBackup="false"`, and automatic suggestion suppression on password fields.
- **Dot-Matrix Typography:** Powered by the open-source **Doto** variable font (SIL OFL 1.1) with live Circular/Square dot styles and 100–900 weights.
- **Customizable Layouts & PC Shortcuts:** Hold `?123` for copy, paste, select-all, and undo/redo shortcuts, plus 12 key shapes, custom colorways, action key colors, height, and spacing.
- **Multi-Language Offline Engine:** 100+ languages with 3 quick-switch slots, local predictions, and dynamic recent emojis.

## Screenshots

<p align="center">
  <img src="screenshots/01-hero-keyboard.png" width="23%" alt="Nothing Keyboard Hero View" />
  <img src="screenshots/02-doto-typography.png" width="23%" alt="Doto Dot Style and Weights" />
  <img src="screenshots/03-themes-custom.png" width="23%" alt="Themes and Action Keys" />
  <img src="screenshots/04-privacy-permissions.png" width="23%" alt="Zero Permissions Proof" />
</p>

## Download
Download the latest signed `.apk` from the **Releases** tab on GitHub.

## Building From Source (Termux / Linux)
1. Place Android SDK `android.jar` (API 30+) in `libs/android.jar` and `r8.jar` in `tools/r8.jar`.
2. Install `aapt2`, `apksigner`, `zipalign`, `javac`, and `zip`.
3. Optionally export `KEYSTORE_FILE`, `KEYSTORE_ALIAS`, and `KEYSTORE_PASS` (otherwise a local debug keystore is generated).
4. Run `bash build.sh`.

## Licenses
- Source code: [MIT License](LICENSE)
- Bundled font (`doto.ttf`): [Doto — SIL Open Font License 1.1](app/src/main/assets/fonts/OFL.txt)
