# Changelog

All notable changes to **MaConnect** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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
