# Changelog

All notable changes to **MAConnect** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [2.2.1] - 2026-12-28

### Fixed
- **3/4-Finger Trackpad Swipes (`TrackpadUi.kt`, `Protocol.kt`, `Server.swift`, `SystemControl.swift`)**:
  - Added a dedicated WebSocket `gesture` command (`space_left`, `space_right`, `mission_control`, `app_expose`) so 3- and 4-finger swipes no longer depend on macOS `Ctrl+Arrow` keyboard shortcuts being enabled.
  - On macOS, Mission Control and App Exposé now invoke `CoreDockSendNotification` directly, Desktop/Space swipes post native multi-finger Dock Swipe `CGEvent`s, and `postKeyCode` now emits explicit modifier key down/up events plus `.maskSecondaryFn`/`.maskNumericPad` flags for arrow keys.
  - Increased the 2-finger grace window from `45ms` to `75ms` and reset multi-finger swipe accumulation when transitioning to 3+ fingers so landing 4 fingers doesn't trigger stray scrolls.

## [2.2.0] - 2026-12-27

### Added
- **Bottom Settings Tab & Device Settings Dialog (`SettingsUi.kt`)**: Added a `Settings` tab to the Android bottom navigation bar (and upgraded the Home card settings action) to configure device name, Wi-Fi IP/port, Tailscale/remote IP, HTTPS/WSS toggle, Wake-on-LAN MAC address(es), and broadcast IP, with live Wi-Fi/Remote connection tests, Save & Reconnect, Re-pair, and Forget actions.
- **Dual Wi-Fi + Tailscale Pairing (`MainActivity.kt`, `Protocol.kt`)**: Updated the Link a Mac dialog so you can enter both a Wi-Fi IP and a Tailscale/remote IP during pairing (plus optional device name), with automatic fallback between Wi-Fi and Tailscale in `pairSmart` and `fetchInfoSmart` if either network is off.

### Changed
- **1-Minute Auto-Rotating Pairing Key (`Config.swift`, `App.swift`, `Server.swift`)**: Reduced pairing key TTL from 24 hours to 60 seconds and added a live 1-second timer in `ConfigStore` so a new pairing key is generated automatically every minute, with a live countdown in the macOS menu bar popover.
- **Saved Device Full Replace (`Discovery.kt`)**: Added `replaceAll` support to `SavedMacStore.save` so Settings edits can update or clear Wi-Fi/Tailscale fields cleanly.

## [2.1.1] - 2026-12-26

### Fixed
- **Updater (`Updater.kt`)**: Aligned with the AutoClaude reference updater — strictly validates `tag_name` SemVer, requires an uploaded `.apk` asset before showing an update, clears stale cached releases, displays release notes, shows a **Check GitHub Again** button at all times, and re-checks GitHub right before downloading so you never install a release behind.

## [2.1.0] - 2026-12-26

### Changed
- Redesigned the **MAConnect** app icon with a deep obsidian-navy gradient, electric-cyan glow, wireless arcs, brushed-titanium MacBook Pro bezel with camera notch, diagonal glass sheen, and luminous wake bolt on both Android and macOS.
- Added `macos/AppIcon.icns` and bundled it into `MaConnect.app` via `macos/build_app.sh` (`CFBundleIconFile`).

## [2.0.2] - 2026-12-26

### Changed
- Replaced the specific DDNS placeholder (`lea.familyds.com:1022`) with a generic placeholder (`mac.example.com:8765`) across the Android and macOS UI.

## [2.0.1] - 2026-12-26

### Changed
- Renamed Android signing secrets, keystore filename, and key alias from `MACONNET_*` / `maconnet` to **`MACONNECT_KEYSTORE_BASE64`**, **`MACONNECT_KEYSTORE_PASSWORD`**, and **`maconnect`**.
- Added a fresh `maconnect.p12` signing keystore workflow for clean releases starting at `v2.0.1`.

### Removed
- Removed `pairing-key.example.json` and its reference in `README.md`.

## [2.0.0] - 2026-12-26

### Changed (Breaking)
- Standardized naming across the entire repository from `maconnet` to **`maconnect` / `MAConnect`**:
  - Built APK filename and artifact name: `maconnect-vX.Y.Z-debug.apk` / `maconnect-apk`.
  - Android package, namespace, and `applicationId`: `com.maconnect` (`src/main/java/com/maconnect/`).
  - Pairing deep-link scheme: `maconnect://...`.
  - Bonjour / mDNS service type: `_maconnect._tcp.`.
  - macOS bundle identifier (`com.maconnect.mac`), LaunchAgent (`com.maconnect.agent`), dispatch queues, and Android SharedPreferences.
- **Note**: Because the Android `applicationId` changed from `com.maconnet` to `com.maconnect`, uninstall the old app once and install `maconnect-v2.0.0-debug.apk` from GitHub Releases. Existing GitHub signing secrets (`MACONNET_KEYSTORE_BASE64`, `MACONNET_KEYSTORE_PASSWORD`, alias `maconnet`) are intentionally kept unchanged so CI signing continues to work.

## [1.3.1] - 2026-12-26

### Fixed
- **Forced GitHub In-App Updater (`Updater.kt`)**:
  - Now checks the GitHub Releases REST API (`/repos/Kurtis-Lam/maconnect/releases/latest`) with `FORCE_NETWORK` and a `User-Agent` header to get the exact release tag and `.apk` download URL, with an automatic fallback to the `/releases/latest` redirect check if API rate-limited.
  - Blocks app startup on a brief `Checking GitHub for updates...` screen until the check completes so outdated APKs are immediately forced to the `Update Required` screen.
  - Fixed downloads getting stuck at `0%` when `Content-Length` is omitted (now shows indeterminate progress), validates downloaded APK size before caching/installing, and adds a **Re-check GitHub Release** retry button on error.

## [1.3.0] - 2026-12-26

### Added
- **Cross-Network & Mobile Data Linking**: `MacDevice` now stores both a local Wi-Fi endpoint and a separate Remote endpoint (`remoteHost`, `remotePort`, `remoteUseTls`) without overwriting your remote address with the Mac's private LAN IP.
- **Smart Auto-Switching (`connectSmart`)**: Automatically connects over fast home Wi-Fi when available and seamlessly falls back to your Remote address (Tailscale, DDNS port-forwarding like `lea.familyds.com:1022`, or HTTPS/WSS Reverse Proxy) when on mobile data or away from home.
- **One-Tap Pairing Links (`maconnet://...`)**: Added **Copy Pairing Link** and a **Remote Access** section (with automatic Tailscale IP detection and custom DDNS address saving) to the macOS menu bar app, plus `maconnet://` deep-link intent handling and a **Paste Pairing Link from Mac** button on Android.
- **Edit Remote Access Dialog**: Added a globe icon on each saved Mac card on Android to add, edit, or test a remote address (`host:port` or `https://host:port`) without re-pairing.
- **HTTPS / WSS Support**: Added TLS support in `MacClient` and a toggle in the Android linking dialogs for reverse proxies (such as Synology DSM Reverse Proxy).
- **Beginner's Linking Guide**: Updated `README.md` with step-by-step instructions for Same Wi-Fi, Tailscale (anywhere-to-anywhere), and DDNS / Port Forwarding / Synology Reverse Proxy.

## [1.2.0] - 2026-12-26

### Added
- **Wake & Unlock** button in the Controls tab: wakes your Mac (including extended closed-lid Wi-Fi retry bursts up to ~38s), holds it awake for 2 minutes, prompts for your login password via a masked dialog (never stored on device), types the password using virtual keycodes on the macOS Lock Screen, and presses Return.
- `POST /api/action` `unlock` endpoint on the macOS companion app (requires valid pairing token).

### Improved
- Upgraded `SystemControl.wakeDisplayAndSystem()` to hold persistent IOKit `PreventUserIdleSystemSleep` and `PreventUserIdleDisplaySleep` assertions plus `caffeinate -d -i -s -u -t 120` so closed-lid Macs do not immediately re-sleep after Dark Wake.
- Extended `WakeOnLan.wakeMac()` polling from ~18s (12 attempts) to ~38s (24 attempts) with clearer guidance for closed-lid / battery wake behavior.

## [1.1.4] - 2026-12-26

### Changed
- Updated `AGENTS.md` to require automatically committing (one commit per file), bumping `VERSION.txt` / updating `CHANGELOG.md`, and pushing to `origin main` after every change.

## [1.1.3] - 2026-12-26

### Changed
- Renamed project and user-facing app display name from **MaConnect** to **MAConnect** across Android (`app_name`, UI text, Gradle project name), macOS (`CFBundleName`, `CFBundleDisplayName`, menu bar UI, scripts, logs), GitHub Actions workflow/release titles, and documentation.
- Updated `Updater.kt` and `AGENTS.md` repository references from `Kurtis-Lam/maconnet` to `Kurtis-Lam/maconnect` (preserving `com.maconnet`, signing secret names, `_maconnet._tcp.`, and APK asset name for seamless in-place updates).

## [1.1.2] - 2026-12-26

### Changed
- Removed the slow `build-macos` job from `.github/workflows/build.yml` so GitHub Actions only builds and releases the Android APK.
- Updated `README.md` with clear step-by-step instructions for building and installing the macOS companion app locally from source (requirements, `./macos/install.sh`, and build-only `./macos/build_app.sh`) and fixed the repository URL typo (`maconnet` → `maconnect`).
- Updated `AGENTS.md` release documentation to match the Android-only CI workflow.

## [1.1.1] - 2026-12-26

### Changed
- Simplified trackpad controls by removing the bottom Left Click, Drag, and Right Click button bar and adding a compact floating **Drag / Drop** toggle button in the corner (click with 1-finger press/tap or right-click with 2-finger click).
- Made trackpad tap slop (`12dp` / `320ms`) and 3/4-finger swipe threshold (`28dp`) density-aware for consistent response across screen densities and compact workspace height.

### Fixed
- Fixed 3/4-finger swipe gestures (Spaces switching, Mission Control, App Exposé) triggering accidental 2-finger scrolling while fingers land or lift off by adding a short 2-finger scroll grace period, locking out scroll once 3+ pointers are detected, and ignoring newly landed pointer delta spikes.

## [1.1.0] - 2026-12-26

### Added
- Unified **MacBook Workspace** tab placing the live Mac screen on top, an exact **MacBook Pro US-ANSI 6-row keyboard** in the middle, and an integrated multi-touch **Trackpad** below.
- True immersive **Full Screen / Exit Full Screen** mode on the live screen viewer (hides Android system bars and navigation chrome with a floating exit and keyboard HUD).
- Exact MacBook Pro hardware keyboard replica featuring the Function row (`esc`, brightness, Mission Control, Spotlight, media, volume, Lock, plus `fn` toggle for `F1`–`F12`), Caps Lock green LED, sticky `⌘`/`⌥`/`⌃`/`⇧` modifiers, and inverted-T half-height arrow keys.
- **Mac Keys / Phone KB / Big Pad** deck switcher allowing users to switch to their Android phone's native soft keyboard (with live key-by-key typing, CJK/voice send-line mode, sticky macOS modifiers, and clipboard sync) whenever they type.
- Reusable integrated multi-touch trackpad underneath the keyboard supporting cursor movement, clicks, drag lock, 2-finger scrolling, and 3-finger desktop switching / Mission Control.
- Per-file commit policy documented in `AGENTS.md`.

## [1.0.0] - 2026-12-26

### Added
- Native macOS menu bar companion app (`MaConnect.app`) built with Swift, ScreenCaptureKit, CoreGraphics, IOKit, and Network.framework.
- Android remote control app (`com.maconnet`) built with Kotlin, Jetpack Compose, and Material 3.
- Automatic local Wi-Fi discovery via Bonjour / mDNS (`_maconnet._tcp.`) with 6-digit PIN pairing and persistent saved Macs.
- **Wake Mac** button combining multi-interface Wake-on-LAN Magic Packets (broadcast, subnet broadcast, and unicast on UDP ports 9 & 7) with Dark-Wake-to-Full-Wake promotion (`IOPMAssertionDeclareUserActivity` + `caffeinate -u`).
- Live low-latency remote screen streaming with pinch-to-zoom, tap/double-tap/long-press/drag control, multi-display switching, and quality presets.
- Multi-touch precision trackpad with cursor acceleration, 1/2-finger clicks, smooth 2-finger scrolling, drag-lock, and 3-finger macOS Spaces / Mission Control gestures.
- Full keyboard input with Unicode/CJK support, sticky macOS modifiers (`⌘`, `⌥`, `⌃`, `⇧`), function/arrow keys, macOS shortcut deck, and two-way clipboard sync.
- System control center for media playback, volume, display brightness, Dark Mode, Lock Screen, Sleep Display, Sleep Mac, Restart, Shut Down, and live battery/CPU/memory telemetry.
- Running apps switcher/quitter, `/Applications` launcher, and built-in remote shell terminal.
- Forced in-app Android updater and automated GitHub Releases (`vX.Y.Z`) attaching both the signed APK and macOS app bundle.
