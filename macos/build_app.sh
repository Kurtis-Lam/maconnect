#!/bin/bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
MACOS_DIR="$ROOT_DIR/macos"
VERSION="$(tr -d '[:space:]' < "$ROOT_DIR/VERSION.txt")"
DIST_DIR="$MACOS_DIR/dist"
APP_BUNDLE="$DIST_DIR/MaConnect.app"

echo "Building MAConnect v${VERSION} for macOS..."
cd "$MACOS_DIR"
SCRATCH_DIR="${TMPDIR:-/tmp}/maconnect-swift-build"
swift build -c release --scratch-path "$SCRATCH_DIR"

BIN_PATH="$(swift build -c release --scratch-path "$SCRATCH_DIR" --show-bin-path)/MaConnect"
STAGE_BUNDLE="$SCRATCH_DIR/MaConnect.app"
rm -rf "$STAGE_BUNDLE" "$APP_BUNDLE"
mkdir -p "$STAGE_BUNDLE/Contents/MacOS" "$STAGE_BUNDLE/Contents/Resources" "$DIST_DIR"
cp "$BIN_PATH" "$STAGE_BUNDLE/Contents/MacOS/MaConnect"
chmod +x "$STAGE_BUNDLE/Contents/MacOS/MaConnect"
if [ -f "$MACOS_DIR/AppIcon.icns" ]; then
    cp "$MACOS_DIR/AppIcon.icns" "$STAGE_BUNDLE/Contents/Resources/AppIcon.icns"
fi

cat > "$STAGE_BUNDLE/Contents/Info.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleDevelopmentRegion</key>
    <string>en</string>
    <key>CFBundleExecutable</key>
    <string>MaConnect</string>
    <key>CFBundleIdentifier</key>
    <string>com.maconnect.mac</string>
    <key>CFBundleInfoDictionaryVersion</key>
    <string>6.0</string>
    <key>CFBundleName</key>
    <string>MAConnect</string>
    <key>CFBundleDisplayName</key>
    <string>MAConnect</string>
    <key>CFBundleIconFile</key>
    <string>AppIcon</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>CFBundleShortVersionString</key>
    <string>${VERSION}</string>
    <key>CFBundleVersion</key>
    <string>${VERSION}</string>
    <key>LSMinimumSystemVersion</key>
    <string>13.0</string>
    <key>LSUIElement</key>
    <true/>
    <key>NSHighResolutionCapable</key>
    <true/>
    <key>NSLocalNetworkUsageDescription</key>
    <string>MAConnect listens on your local Wi-Fi network so your Android phone can control your Mac and wake it from sleep.</string>
    <key>NSBonjourServices</key>
    <array>
        <string>_maconnect._tcp</string>
    </array>
</dict>
</plist>
EOF

xattr -cr "$STAGE_BUNDLE" 2>/dev/null || true
codesign --force --deep --sign - --identifier com.maconnect.mac "$STAGE_BUNDLE"
cp -R "$STAGE_BUNDLE" "$APP_BUNDLE"

echo "Built: $APP_BUNDLE"
