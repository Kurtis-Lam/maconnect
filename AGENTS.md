# AGENTS.md

Instructions for AI coding agents and LLMs working on **MAConnect** (`Kurtis-Lam/maconnect`).

## Commit & Push Rules (REQUIRED)

- **Always auto-commit, bump, and push**: After finishing **any** change to this repository, you **MUST** automatically:
  1. Bump `VERSION.txt` and add a matching section to `CHANGELOG.md`.
  2. Commit **each** modified, added, or deleted file in a separate, descriptive git commit (**one commit per file** — never batch multiple files into a single commit).
  3. Push to `origin main` so GitHub Actions builds and publishes the new release.

## Release & Versioning Rules (REQUIRED)

Before finishing **any** code or feature change to this repository, you **MUST**:

1. **Bump `VERSION.txt`**:
   - `VERSION.txt` contains a single Semantic Versioning string (`MAJOR.MINOR.PATCH`, e.g., `1.0.0`).
   - Bump `PATCH` for bug fixes/small tweaks, `MINOR` for new features, and `MAJOR` for breaking changes.
   - `build.gradle.kts` and `macos/build_app.sh` read `VERSION.txt` automatically to populate app versions.
2. **Update `CHANGELOG.md`**:
   - Add a new `## [X.Y.Z] - YYYY-MM-DD` section at the top of `CHANGELOG.md` matching the exact version in `VERSION.txt`.
   - Summarize changes under `Added`, `Changed`, `Fixed`, or `Removed`.
3. **Automated GitHub Release**:
   - Pushing to `main` triggers `.github/workflows/build.yml`.
   - The workflow builds the signed Android APK (`gradle assembleDebug`), then checks whether tag `v<VERSION>` exists.
   - If `v<VERSION>` does not exist yet, GitHub Actions automatically creates tag `v<VERSION>` and publishes a GitHub Release with the release notes from `CHANGELOG.md` and `maconnect-v<VERSION>-debug.apk` attached. (The macOS companion app is built locally via `./macos/install.sh` or `./macos/build_app.sh`.)

## Signing and In-App Updates (REQUIRED)

- Every Android release must be signed with the same key, stored in the `MACONNECT_KEYSTORE_BASE64` and `MACONNECT_KEYSTORE_PASSWORD` repository secrets (PKCS12, alias `maconnect`). Changing it breaks updates for installed apps.
- `Updater.kt` forces an update when the latest GitHub Release is newer than the installed version. It relies on the `vX.Y.Z` tag and the `maconnect-vX.Y.Z-debug.apk` asset name.

## Project Overview

- **Android App (`com.maconnect`)**: Kotlin 2.0, Jetpack Compose (Material 3), Android Gradle Plugin 8.7.3, minSdk 30, targetSdk 35, JDK 17.
  - `src/main/java/com/maconnect/`:
    - `MainActivity.kt` — Navigation shell, device manager, pairing dialog, and active control session.
    - `Protocol.kt` — Models, HTTP API client, and binary/text WebSocket controller.
    - `Discovery.kt` — Bonjour / mDNS discovery (`NsdManager` + `MulticastLock`) and saved Mac persistence.
    - `WakeOnLan.kt` — Multi-target Magic Packet sender + Dark-Wake promotion handshake (`/api/wake`).
    - `ScreenUi.kt` — Live ScreenCaptureKit viewer (`ScreenCanvasPanel`) with immersive Full Screen / Exit Full Screen toggle, pinch-to-zoom, touch gestures, display switcher, and quality controls.
    - `MacBookKeyboardUi.kt` — Exact MacBook Pro US-ANSI 6-row keyboard replica (Function row with media/brightness/Mission Control/Spotlight/`fn` toggle, Caps Lock LED, sticky modifiers, inverted-T arrow cluster) plus native Android Phone Keyboard live-typing panel.
    - `WorkspaceUi.kt` — Unified MacBook Workspace combining the live screen on top (with Full Screen toggle), switchable MacBook Pro Keyboard / Phone Keyboard / Big Pad deck in the middle, and built-in multi-touch trackpad below.
    - `TrackpadUi.kt` — Reusable Force-Touch-style multi-touch trackpad (`TrackpadSurface` & `TrackpadControlTab`) with cursor acceleration, 2-finger scroll, drag lock, and 3-finger Spaces / Mission Control gestures.
    - `KeyboardUi.kt` — Live keyboard input, sticky macOS modifiers, shortcut deck, and clipboard sync.
    - `ControlsUi.kt` — Wake hero control, live telemetry, media/volume/brightness, and power actions.
    - `AppsTerminalUi.kt` — Running app switcher, `/Applications` launcher, and remote shell terminal.
    - `Updater.kt` — Forced in-app GitHub Release updater.
- **macOS Companion App (`macos/`)**: Pure native Swift (zero external dependencies), ScreenCaptureKit, CoreGraphics, IOKit, Network.framework, SwiftUI menu bar app.
  - `macos/Sources/MaConnect/`:
    - `App.swift` — Menu bar UI, QR code, pairing PIN, permission helpers, and LaunchAgent toggle.
    - `Config.swift` — Persistent config, auth token store, network interface & MAC discovery, `pmset` status.
    - `Server.swift` — HTTP/1.1 + RFC 6455 WebSocket server on port `8765` + Bonjour `_maconnect._tcp.` publisher.
    - `SystemControl.swift` — Mouse/keyboard/media injection, Wake-from-Dark-Wake (`IOPMAssertionDeclareUserActivity` + `caffeinate -u`), audio/brightness/power/clipboard/apps/shell.
    - `ScreenStreamer.swift` — Hardware-accelerated `ScreenCaptureKit` JPEG frame streamer.
  - `macos/build_app.sh` — Builds and bundles `MaConnect.app`.
  - `macos/install.sh` — Builds, signs, installs `/Applications/MaConnect.app`, configures LaunchAgent auto-start, and launches it.

## Build & Verification

```bash
# Android APK
gradle assembleDebug

# macOS Companion App
./macos/build_app.sh
```
