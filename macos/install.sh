#!/bin/bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
"$ROOT_DIR/macos/build_app.sh"

APP_SRC="$ROOT_DIR/macos/dist/MaConnect.app"
APP_DST="/Applications/MaConnect.app"
PLIST="$HOME/Library/LaunchAgents/com.maconnect.agent.plist"

echo "Stopping any running MAConnect instance..."
launchctl bootout "gui/$(id -u)" "$PLIST" 2>/dev/null || true
pkill -x MaConnect 2>/dev/null || true
sleep 0.5

echo "Installing to $APP_DST..."
rm -rf "$APP_DST"
cp -R "$APP_SRC" "$APP_DST"
xattr -cr "$APP_DST" 2>/dev/null || true
codesign --force --deep --sign - --identifier com.maconnect.mac "$APP_DST"

echo "Configuring LaunchAgent auto-start..."
mkdir -p "$HOME/Library/LaunchAgents"
cat > "$PLIST" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>Label</key>
    <string>com.maconnect.agent</string>
    <key>ProgramArguments</key>
    <array>
        <string>/Applications/MaConnect.app/Contents/MacOS/MaConnect</string>
    </array>
    <key>RunAtLoad</key>
    <true/>
    <key>KeepAlive</key>
    <true/>
    <key>ProcessType</key>
    <string>Interactive</string>
</dict>
</plist>
EOF

launchctl bootstrap "gui/$(id -u)" "$PLIST"
sleep 1

echo "MAConnect installed and running!"
