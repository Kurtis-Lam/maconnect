# MaConnect

Control your entire **MacBook Pro** from your **Android** device over local Wi-Fi — including a **Wake Mac** button to wake your Mac from sleep and turn the display on.

## Features

- **Wake Mac from Sleep**: Sends multi-target Wake-on-LAN Magic Packets (subnet broadcast, limited broadcast, and unicast on UDP ports 9 & 7) and promotes macOS Dark Wake to Full Display Wake (`IOPMAssertionDeclareUserActivity` + `caffeinate -u`).
- **Unified MacBook Mode**: Live Mac screen on top (with one-tap immersive **Full Screen / Exit Full Screen**), an exact **MacBook Pro US-ANSI keyboard** directly below, and an integrated multi-touch **Trackpad** underneath.
- **Mac Keys or Phone Keyboard**: Switch seamlessly between the on-screen MacBook Pro keyboard (`Mac Keys`) and your Android phone's native keyboard (`Phone KB`) with live typing, sticky `⌘`/`⌥`/`⌃`/`⇧` modifiers, and two-way clipboard sync.
- **Precision Trackpad**: Built-in trackpad below the keyboard (plus a dedicated full-screen Trackpad tab) with cursor acceleration, 1/2-finger clicks, smooth 2-finger scrolling, drag lock, and 3-finger macOS Desktops / Mission Control gestures.
- **System Controls**: Media playback, volume slider & mute, display brightness, Dark Mode toggle, Lock Screen, Sleep Display, Sleep Mac, Restart, Shut Down, and live battery/CPU/memory stats.
- **Apps & Terminal**: Switch/quit running apps, launch any installed Mac app, and run `zsh` commands remotely.
- **24-Hour Expiring Pairing Keys**: Secure 6-digit pairing keys generated on your Mac that automatically expire after 24 hours (see [pairing-key.example.json](pairing-key.example.json)).
- **Auto-Discovery & In-App Updates**: Automatic Bonjour (`_maconnet._tcp.`) Wi-Fi discovery and forced GitHub Release self-updates for the Android APK.

## Installation

### 1. Build & Install on macOS

GitHub Releases only ship the Android APK — build the macOS companion app locally from source:

**Requirements:**
- macOS 13 (Ventura) or newer
- Xcode Command Line Tools (`xcode-select --install` if not already installed)

**Build, install, and auto-start:**
```bash
git clone https://github.com/Kurtis-Lam/maconnect.git
cd maconnect
./macos/install.sh
```
This builds `MaConnect.app`, installs it into `/Applications/MaConnect.app`, registers a LaunchAgent so it starts automatically at login, and launches it in your menu bar.

**Build only (without auto-start LaunchAgent):**
```bash
./macos/build_app.sh
```
This outputs `macos/dist/MaConnect.app`, which you can drag into `/Applications` and open manually.

On first launch, grant **Accessibility** (for mouse/keyboard control) and **Screen Recording** (for live screen viewing) from the MaConnect menu bar popover.

### 2. Install on Android

Download `maconnet-vX.Y.Z-debug.apk` from [Releases](https://github.com/Kurtis-Lam/maconnect/releases/latest) and install it on your Android phone.

1. Make sure your phone and MacBook Pro are on the same Wi-Fi network.
2. Open **MaConnect** on Android — your Mac appears automatically under **Nearby on Wi-Fi**.
3. Tap your Mac and enter the 6-digit **Pairing Key** shown in MaConnect's Mac menu bar (keys expire after 24 hours; click **New 24h Key** anytime to generate a fresh one).

### Wake-on-LAN Setup Notes

- Your MacBook Pro's AC power Wake-for-Network-Access (`womp`) is usually enabled by default (`pmset -g`).
- To also allow waking your MacBook Pro while unplugged on **battery**, run:
  ```bash
  sudo pmset -b womp 1
  ```
- Connect once while awake so Android automatically saves your Mac's Wi-Fi MAC address and broadcast subnet.
