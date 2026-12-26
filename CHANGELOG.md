# Changelog

All notable changes to **MaConnect** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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
