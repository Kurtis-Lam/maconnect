# MaConnect

Control your entire **MacBook Pro** from your **Android** device over local Wi-Fi — including a **Wake Mac** button to wake your Mac from sleep and turn the display on.

## Features

- **Wake Mac from Sleep**: Sends multi-target Wake-on-LAN Magic Packets (subnet broadcast, limited broadcast, and unicast on UDP ports 9 & 7) and promotes macOS Dark Wake to Full Display Wake (`IOPMAssertionDeclareUserActivity` + `caffeinate -u`).
- **Live Remote Screen**: Hardware-accelerated `ScreenCaptureKit` stream with pinch-to-zoom, tap/double-tap/long-press/drag control, two-finger scroll, multi-display switching, and quality presets.
- **Precision Trackpad**: Full-screen multi-touch trackpad with cursor acceleration, 1/2-finger clicks, smooth pixel scrolling, drag lock, and 3-finger Spaces / Mission Control gestures.
- **Full Keyboard & Clipboard**: Unicode/CJK typing, sticky `⌘`/`⌥`/`⌃`/`⇧` modifiers, arrow & function keys, macOS shortcut deck, and two-way clipboard sync.
- **System Controls**: Media playback, volume slider & mute, display brightness, Dark Mode toggle, Lock Screen, Sleep Display, Sleep Mac, Restart, Shut Down, and live battery/CPU/memory stats.
- **Apps & Terminal**: Switch/quit running apps, launch any installed Mac app, and run `zsh` commands remotely.
- **24-Hour Expiring Pairing Keys**: Secure 6-digit pairing keys generated on your Mac that automatically expire after 24 hours (see [pairing-key.example.json](pairing-key.example.json)).
- **Auto-Discovery & In-App Updates**: Automatic Bonjour (`_maconnet._tcp.`) Wi-Fi discovery and forced GitHub Release self-updates for the Android APK.

## Installation

### 1. Install on macOS

**Option A — Build & install from source (recommended):**
```bash
git clone https://github.com/Kurtis-Lam/maconnet.git
cd maconnet
./macos/install.sh
```
This builds `MaConnect.app`, installs it into `/Applications/MaConnect.app`, sets up a LaunchAgent to start automatically at login, and launches it in your menu bar.

**Option B — Download from GitHub Releases:**
Download `MaConnect-vX.Y.Z-macos.zip` from [Releases](https://github.com/Kurtis-Lam/maconnet/releases/latest), unzip, drag `MaConnect.app` into `/Applications`, and launch it.

Grant **Accessibility** (for mouse/keyboard control) and **Screen Recording** (for live screen viewing) from the MaConnect menu bar popover.

### 2. Install on Android

Download `maconnet-vX.Y.Z-debug.apk` from [Releases](https://github.com/Kurtis-Lam/maconnet/releases/latest) and install it on your Android phone.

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
