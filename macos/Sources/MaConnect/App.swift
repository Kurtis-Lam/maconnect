import SwiftUI
import AppKit
import CoreImage.CIFilterBuiltins

@main
struct MaConnectLauncher {
    static func main() {
        let app = NSApplication.shared
        let delegate = AppDelegate()
        app.delegate = delegate
        app.setActivationPolicy(.accessory)
        app.run()
    }
}

final class AppDelegate: NSObject, NSApplicationDelegate {
    private var statusItem: NSStatusItem!
    private var popover: NSPopover!

    func applicationDidFinishLaunching(_ notification: Notification) {
        MaConnectServer.shared.start()

        statusItem = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        if let button = statusItem.button {
            let img = NSImage(systemSymbolName: "desktopcomputer", accessibilityDescription: "MaConnect")
            img?.isTemplate = true
            button.image = img
            button.action = #selector(togglePopover(_:))
            button.target = self
        }

        popover = NSPopover()
        popover.contentSize = NSSize(width: 340, height: 520)
        popover.behavior = .transient
        popover.contentViewController = NSHostingController(rootView: MenuBarView())

        // Prompt accessibility/screen permissions cleanly if missing on first launch
        if !SystemControl.shared.isAccessibilityGranted() {
            SystemControl.shared.requestAccessibilityPrompt()
        }
    }

    func applicationWillTerminate(_ notification: Notification) {
        MaConnectServer.shared.stop()
    }

    @objc private func togglePopover(_ sender: AnyObject?) {
        guard let button = statusItem.button else { return }
        if popover.isShown {
            popover.performClose(sender)
        } else {
            popover.show(relativeTo: button.bounds, of: button, preferredEdge: .minY)
            NSApp.activate(ignoringOtherApps: true)
        }
    }
}

enum LaunchAgentManager {
    private static var plistURL: URL {
        FileManager.default.homeDirectoryForCurrentUser
            .appendingPathComponent("Library/LaunchAgents/com.maconnet.agent.plist")
    }

    static var isEnabled: Bool {
        FileManager.default.fileExists(atPath: plistURL.path)
    }

    static func setEnabled(_ enabled: Bool) {
        if enabled {
            let appBinary = "/Applications/MaConnect.app/Contents/MacOS/MaConnect"
            let execPath = FileManager.default.fileExists(atPath: appBinary)
                ? appBinary
                : (Bundle.main.executablePath ?? appBinary)

            let plist: [String: Any] = [
                "Label": "com.maconnet.agent",
                "ProgramArguments": [execPath],
                "RunAtLoad": true,
                "KeepAlive": true,
                "ProcessType": "Interactive"
            ]
            try? FileManager.default.createDirectory(
                at: plistURL.deletingLastPathComponent(),
                withIntermediateDirectories: true
            )
            if let data = try? PropertyListSerialization.data(fromPropertyList: plist, format: .xml, options: 0) {
                try? data.write(to: plistURL, options: .atomic)
            }
        } else {
            try? FileManager.default.removeItem(at: plistURL)
        }
    }
}

struct MenuBarView: View {
    @ObservedObject private var server = MaConnectServer.shared
    @ObservedObject private var store = ConfigStore.shared

    @State private var net = NetworkInspector.snapshot()
    @State private var accessibilityOK = SystemControl.shared.isAccessibilityGranted()
    @State private var screenOK = SystemControl.shared.isScreenRecordingGranted()
    @State private var launchAtLogin = LaunchAgentManager.isEnabled
    @State private var copiedAddress = false

    private let refreshTimer = Timer.publish(every: 2.5, on: .main, in: .common).autoconnect()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                // Header
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("MaConnect")
                            .font(.system(size: 18, weight: .bold))
                        Text("v\(AppVersion.current) • \(net.hostname)")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    Spacer()
                    HStack(spacing: 6) {
                        Circle()
                            .fill(server.isRunning ? Color.green : Color.red)
                            .frame(width: 8, height: 8)
                        Text(server.connectedClients > 0 ? "\(server.connectedClients) Connected" : (server.isRunning ? "Ready" : "Offline"))
                            .font(.caption.weight(.medium))
                    }
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(Color.secondary.opacity(0.15))
                    .clipShape(Capsule())
                }

                Divider()

                // Pairing Key + QR (24h expiry)
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("Pairing Key (24h)")
                            .font(.caption.weight(.semibold))
                            .foregroundColor(.secondary)
                        Spacer()
                        Button("New 24h Key") {
                            store.regeneratePin()
                        }
                        .buttonStyle(.borderless)
                        .font(.caption)
                    }

                    HStack(alignment: .center, spacing: 12) {
                        VStack(alignment: .leading, spacing: 6) {
                            Text(store.isPinExpired ? "EXPIRED" : store.pin)
                                .font(.system(size: store.isPinExpired ? 20 : 28, weight: .bold, design: .monospaced))
                                .foregroundColor(store.isPinExpired ? .orange : .primary)
                                .tracking(store.isPinExpired ? 1 : 4)
                                .textSelection(.enabled)

                            Text(expiryLabel())
                                .font(.caption2)
                                .foregroundColor(store.isPinExpired ? .orange : .green)

                            HStack(spacing: 6) {
                                Text("\(net.ip):\(store.port)")
                                    .font(.caption.monospaced())
                                    .foregroundColor(.secondary)
                                Button(copiedAddress ? "Copied" : "Copy") {
                                    NSPasteboard.general.clearContents()
                                    NSPasteboard.general.setString("\(net.ip):\(store.port)", forType: .string)
                                    copiedAddress = true
                                    DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { copiedAddress = false }
                                }
                                .buttonStyle(.borderless)
                                .font(.caption2)
                            }
                            Text("Paired devices: \(store.pairedDeviceCount)")
                                .font(.caption2)
                                .foregroundColor(.secondary)
                        }
                        Spacer()
                        if !store.isPinExpired, let qr = makeQRImage() {
                            Image(nsImage: qr)
                                .interpolation(.none)
                                .resizable()
                                .frame(width: 86, height: 86)
                                .padding(4)
                                .background(Color.white)
                                .cornerRadius(8)
                        }
                    }

                    Toggle("Auto-approve local Wi-Fi pairing (no PIN)", isOn: Binding(
                        get: { store.autoApproveLocal },
                        set: {
                            store.setAutoApproveLocal($0)
                            server.refreshBonjour()
                        }
                    ))
                    .font(.caption)
                }

                Divider()

                // Permissions
                VStack(alignment: .leading, spacing: 8) {
                    Text("macOS Permissions")
                        .font(.caption.weight(.semibold))
                        .foregroundColor(.secondary)

                    permissionRow(
                        title: "Accessibility",
                        subtitle: "Mouse, trackpad & keyboard control",
                        granted: accessibilityOK
                    ) {
                        SystemControl.shared.requestAccessibilityPrompt()
                        if let url = URL(string: "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility") {
                            NSWorkspace.shared.open(url)
                        }
                    }

                    permissionRow(
                        title: "Screen Recording",
                        subtitle: "Live remote screen viewing",
                        granted: screenOK
                    ) {
                        SystemControl.shared.requestScreenRecordingPrompt()
                        if let url = URL(string: "x-apple.systempreferences:com.apple.preference.security?Privacy_ScreenCapture") {
                            NSWorkspace.shared.open(url)
                        }
                    }
                }

                Divider()

                // Wake-on-LAN Status
                VStack(alignment: .leading, spacing: 6) {
                    Text("Wake-on-LAN")
                        .font(.caption.weight(.semibold))
                        .foregroundColor(.secondary)
                    HStack {
                        Text("Wi-Fi MAC:")
                            .font(.caption)
                            .foregroundColor(.secondary)
                        Text(net.primaryMac.isEmpty ? "Unavailable" : net.primaryMac.uppercased())
                            .font(.caption.monospaced())
                            .textSelection(.enabled)
                    }
                    HStack(spacing: 12) {
                        Label("AC Wake: \(net.wompAC ? "On" : "Off")", systemImage: net.wompAC ? "bolt.fill" : "bolt.slash")
                            .font(.caption)
                            .foregroundColor(net.wompAC ? .green : .orange)
                        Label("Battery: \(net.wompBattery ? "On" : "Off")", systemImage: net.wompBattery ? "battery.100" : "battery.25")
                            .font(.caption)
                            .foregroundColor(net.wompBattery ? .green : .secondary)
                    }
                }

                Divider()

                // Footer Controls
                Toggle("Start MaConnect at Login", isOn: Binding(
                    get: { launchAtLogin },
                    set: {
                        launchAtLogin = $0
                        LaunchAgentManager.setEnabled($0)
                    }
                ))
                .font(.caption)

                HStack {
                    if store.pairedDeviceCount > 0 {
                        Button("Reset Devices") {
                            store.revokeAllDevices()
                        }
                        .font(.caption)
                    }
                    Spacer()
                    Button("Quit") {
                        NSApplication.shared.terminate(nil)
                    }
                    .keyboardShortcut("q")
                }
            }
            .padding(16)
        }
        .frame(width: 340)
        .onReceive(refreshTimer) { _ in
            accessibilityOK = SystemControl.shared.isAccessibilityGranted()
            screenOK = SystemControl.shared.isScreenRecordingGranted()
            net = NetworkInspector.snapshot()
        }
    }

    @ViewBuilder
    private func permissionRow(title: String, subtitle: String, granted: Bool, action: @escaping () -> Void) -> some View {
        HStack {
            Image(systemName: granted ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                .foregroundColor(granted ? .green : .orange)
            VStack(alignment: .leading, spacing: 1) {
                Text(title).font(.caption.weight(.medium))
                Text(subtitle).font(.caption2).foregroundColor(.secondary)
            }
            Spacer()
            if !granted {
                Button("Grant", action: action)
                    .buttonStyle(.borderedProminent)
                    .controlSize(.mini)
            }
        }
    }

    private func expiryLabel() -> String {
        let secs = store.pinRemainingSeconds
        if secs <= 0 {
            return "Expired — click New 24h Key to pair a new device"
        }
        let hours = secs / 3600
        let mins = (secs % 3600) / 60
        return "Expires in \(hours)h \(mins)m"
    }

    private func makeQRImage() -> NSImage? {
        let encodedName = net.hostname.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "Mac"
        let payload = "maconnet://\(net.ip):\(store.port)?pin=\(store.pin)&mac=\(net.primaryMac)&bcast=\(net.broadcast)&name=\(encodedName)"
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(payload.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }
        let scaled = output.transformed(by: CGAffineTransform(scaleX: 6, y: 6))
        let rep = NSCIImageRep(ciImage: scaled)
        let img = NSImage(size: rep.size)
        img.addRepresentation(rep)
        return img
    }
}
