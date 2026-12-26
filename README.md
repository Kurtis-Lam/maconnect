# MAConnect

Control your entire **MacBook Pro** from your **Android** device — on **home Wi-Fi**, on **mobile data (4G/5G)**, or even when **both devices are on completely different networks** — including a **Wake Mac** button to wake your Mac from sleep and turn the display on.

## Features

- **Smart Auto-Switch (Wi-Fi + Remote)**: Automatically uses fast direct Wi-Fi when at home and seamlessly falls back to your Remote address (Tailscale, DDNS port-forwarding, or HTTPS Reverse Proxy) when on mobile data or away from home.
- **One-Tap Pairing Link**: Click **Copy Pairing Link** on your Mac to copy a single `maconnect://...` link containing your Wi-Fi IP, Remote address, MAC address, and 6-digit Pairing Key — tap or paste it on Android to link in seconds.
- **Wake Mac & Wake + Unlock**: Sends multi-target Wake-on-LAN Magic Packets (subnet broadcast, limited broadcast, and unicast on UDP ports 9 & 7), promotes macOS Dark Wake to Full Display Wake (`IOPMAssertionDeclareUserActivity` + `caffeinate -u`), and can type your login password on the Lock Screen.
- **Unified MacBook Mode**: Live Mac screen on top (with one-tap immersive **Full Screen / Exit Full Screen**), an exact **MacBook Pro US-ANSI keyboard** directly below, and an integrated multi-touch **Trackpad** underneath.
- **Mac Keys or Phone Keyboard**: Switch seamlessly between the on-screen MacBook Pro keyboard (`Mac Keys`) and your Android phone's native keyboard (`Phone KB`) with live typing, sticky `⌘`/`⌥`/`⌃`/`⇧` modifiers, and two-way clipboard sync.
- **Precision Trackpad**: Built-in trackpad below the keyboard (plus a dedicated full-screen Trackpad tab) with cursor acceleration, 1/2-finger clicks, smooth 2-finger scrolling, drag lock, and 3-finger macOS Desktops / Mission Control gestures.
- **System Controls**: Media playback, volume slider & mute, display brightness, Dark Mode toggle, Lock Screen, Sleep Display, Sleep Mac, Restart, Shut Down, and live battery/CPU/memory stats.
- **Apps & Terminal**: Switch/quit running apps, launch any installed Mac app, and run `zsh` commands remotely.
- **24-Hour Expiring Pairing Keys**: Secure 6-digit pairing keys generated on your Mac that automatically expire after 24 hours (see [pairing-key.example.json](pairing-key.example.json)).
- **Auto-Discovery & In-App Updates**: Automatic Bonjour (`_maconnect._tcp.`) Wi-Fi discovery and forced GitHub Release self-updates for the Android APK.

---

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

On first launch, click the **MAConnect** icon in your Mac's top menu bar and grant **Accessibility** (mouse/keyboard control) and **Screen Recording** (live screen viewing).

### 2. Install on Android

Download `maconnect-vX.Y.Z-debug.apk` from [Releases](https://github.com/Kurtis-Lam/maconnect/releases/latest) and install it on your Android phone.

---

## Beginner's Guide: How to Link Your Phone & Mac

Choose whichever method fits how you use your Mac. You only need to set this up **once** — after that, MAConnect automatically switches between Home Wi-Fi and Remote whenever your network changes.

### Method 1: Same Home Wi-Fi (Easiest — 30 seconds)

Use this if both your phone and Mac are on the same home Wi-Fi.

1. Make sure **MAConnect** is running in your Mac's top menu bar.
2. Open **MAConnect** on your Android phone — your Mac appears automatically under **NEARBY ON WI-FI**.
3. Tap your Mac and enter the **6-digit Pairing Key** shown in MAConnect's Mac menu bar. Done!

---

### Method 2: Mobile Data + Mac Away From Home (Recommended — Tailscale)

Use this if you want it to **always work everywhere** — phone on 4G/5G, Mac at a café/school/office, **no router settings required**, and fully encrypted.

1. **Install Tailscale on your Mac**: Download from [tailscale.com/download](https://tailscale.com/download), open it, and sign in (Google / Apple / GitHub — free for personal use).
2. **Install Tailscale on your Android phone**: Install **Tailscale** from the Google Play Store, sign in with the **exact same account**, and turn the switch **ON**.
3. **Check MAConnect on your Mac**: Click the MAConnect menu bar icon. Under **Remote Access (Mobile Data / Away)**, you will automatically see a green checkmark:
   `Tailscale: 100.x.y.z:8765`
4. **Link your phone (pick either way)**:
   - **Fastest (1-Tap Link)**: Click **Copy Pairing Link** in MAConnect on your Mac, send it to your phone (WhatsApp / Telegram / Notes), and **tap the link** (or open MAConnect → tap **+** → **Paste Pairing Link from Mac**). Tap **Pair** — done!
   - **Already paired on home Wi-Fi?** Open MAConnect on Android, tap the **Globe icon (🌐)** on your Mac's card, type your Mac's Tailscale address `100.x.y.z:8765`, tap **Test Remote Connection**, and tap **Save**.

From now on, MAConnect uses fast Wi-Fi at home and automatically switches to Tailscale whenever you're on mobile data or your Mac is away from home.

---

### Method 3: DDNS + Port Forwarding (Like a Synology NAS, e.g. `yourname.familyds.com:1022`)

Use this if you already have a DDNS domain (like Synology's `*.familyds.com`) and router port forwarding.

> **Important:** Router port forwarding only reaches your Mac while your Mac is on your **home Wi-Fi**. If you take your MacBook outside, use **Method 2 (Tailscale)** instead.

#### Step 1: Set a fixed local IP & port forward on your router
1. Log in to your home router's admin page.
2. Under **DHCP / Address Reservation**, reserve a fixed local IP for your MacBook (for example `192.168.1.50`) so it never changes.
3. Under **Port Forwarding**, add a rule:
   - **Protocol**: `TCP`
   - **External Port**: e.g. `1022` *(pick any free port; if `1022` is already used for SSH port `22`, pick another port like `8765`)*
   - **Internal IP**: your Mac's reserved IP (e.g. `192.168.1.50`)
   - **Internal Port**: `8765` *(MAConnect's server port)*
4. Save and apply your router settings.

#### Step 2: Save the remote address in MAConnect
- **On your Mac** (optional, so it's included in Copy Pairing Link):
  1. Click the **MAConnect** menu bar icon.
  2. Under **Remote Access**, type `yourname.familyds.com:1022` and click **Save**.
- **On your Android phone**:
  - **If already paired on Wi-Fi**: Tap the **Globe icon (🌐)** on your Mac's card → enter `yourname.familyds.com:1022` → tap **Test Remote Connection** → tap **Save**.
  - **If pairing for the first time (even on mobile data)**: Tap **+** (top right) → enter `yourname.familyds.com:1022` → tap **Next** → enter the 6-digit Pairing Key from your Mac.

#### Optional (Safer): Encrypt with Synology Reverse Proxy (HTTPS / WSS)
Direct port forwarding uses plain `http://` / `ws://`. If you have a Synology NAS with an SSL certificate on `yourname.familyds.com`, you can encrypt MAConnect traffic:
1. On Synology DSM: **Control Panel → Login Portal → Advanced → Reverse Proxy → Create**:
   - **Source**: Protocol `HTTPS`, Hostname `yourname.familyds.com`, Port `8766`
   - **Destination**: Protocol `HTTP`, Hostname `<your Mac's static LAN IP>`, Port `8765`
   - Click the **Custom Header** tab → **Create → WebSocket** (required for live screen & trackpad) → **Save**.
2. On your router, forward external TCP `8766` → your **Synology NAS** IP port `8766`.
3. In MAConnect on Android, enter `https://yourname.familyds.com:8766` (this automatically turns **Use HTTPS / WSS** ON) and tap **Test Remote Connection** → **Save**.

---

## Troubleshooting

- **"Mac offline or sleeping" on mobile data**:
  - Make sure **MAConnect** is running in your Mac's menu bar.
  - Tap the **Globe icon (🌐)** on your Mac card and tap **Test Remote Connection**.
  - If using **Tailscale**, make sure Tailscale is turned **ON** on both your phone and your Mac.
  - If using **Port Forwarding**, verify the router forwards your external port (e.g. `1022`) to your Mac's **current** LAN IP on internal port `8765`.
- **Pairing Key expired**: Keys expire after 24 hours. Click **New 24h Key** in MAConnect's Mac menu bar.

### Wake-on-LAN Setup Notes

- Wake-on-LAN sends local UDP magic packets, so waking a fully sleeping Mac works when your phone is on the **same home Wi-Fi**. (When your Mac is only display-sleeping or in Dark Wake, remote `/api/wake` can still turn the screen on.)
- Your MacBook Pro's AC power Wake-for-Network-Access (`womp`) is usually enabled by default (`pmset -g`).
- To also allow waking your MacBook Pro while unplugged on **battery**, run:
  ```bash
  sudo pmset -b womp 1
  ```
- Connect once while awake so Android automatically saves your Mac's Wi-Fi MAC address and broadcast subnet.
