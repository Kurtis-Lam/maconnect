import Foundation
import Darwin

struct MacConfig: Codable {
    var port: Int
    var pin: String
    var pinCreatedAt: Date
    var pinExpiresAt: Date
    var tokens: [String: String]
    var autoApproveLocal: Bool
    var remoteAddress: String?

    static let pairingKeyTTL: TimeInterval = 60 // 1 minute

    static func generatePin() -> String {
        String(format: "%06d", Int.random(in: 0...999999))
    }

    static func defaultConfig() -> MacConfig {
        let now = Date()
        return MacConfig(
            port: 8765,
            pin: generatePin(),
            pinCreatedAt: now,
            pinExpiresAt: now.addingTimeInterval(pairingKeyTTL),
            tokens: [:],
            autoApproveLocal: false,
            remoteAddress: nil
        )
    }

    var isPinExpired: Bool {
        Date() >= pinExpiresAt
    }

    var pinRemainingSeconds: Int {
        max(0, Int(pinExpiresAt.timeIntervalSinceNow.rounded()))
    }
}

struct NetworkSnapshot {
    let hostname: String
    let ip: String
    let tailscaleIp: String
    let broadcast: String
    let macs: [String]
    let primaryMac: String
    let wompAC: Bool
    let wompBattery: Bool
}

final class ConfigStore: ObservableObject {
    static let shared = ConfigStore()

    @Published private(set) var config: MacConfig
    private let configURL: URL
    private let queue = DispatchQueue(label: "com.maconnect.config")
    private var rotationTimer: Timer?

    private init() {
        let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
        let dir = appSupport.appendingPathComponent("MaConnect", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        configURL = dir.appendingPathComponent("config.json")

        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        if let data = try? Data(contentsOf: configURL),
           let decoded = try? decoder.decode(MacConfig.self, from: data) {
            config = decoded
            // Enforce the 1-minute TTL if an older config had a longer expiration window.
            if decoded.pinExpiresAt.timeIntervalSinceNow > MacConfig.pairingKeyTTL || decoded.isPinExpired {
                let now = Date()
                var rotated = decoded
                rotated.pin = MacConfig.generatePin()
                rotated.pinCreatedAt = now
                rotated.pinExpiresAt = now.addingTimeInterval(MacConfig.pairingKeyTTL)
                config = rotated
                saveLocked(rotated)
            }
        } else {
            config = MacConfig.defaultConfig()
            saveLocked(config)
        }

        DispatchQueue.main.async { [weak self] in
            self?.startPinRotationTimer()
        }
    }

    private func startPinRotationTimer() {
        rotationTimer?.invalidate()
        rotationTimer = Timer.scheduledTimer(withTimeInterval: 1.0, repeats: true) { [weak self] _ in
            guard let self = self else { return }
            if self.config.isPinExpired {
                self.regeneratePin()
            }
        }
        if let timer = rotationTimer {
            RunLoop.main.add(timer, forMode: .common)
        }
    }

    var port: Int { config.port }
    var pin: String { config.pin }
    var pinExpiresAt: Date { config.pinExpiresAt }
    var isPinExpired: Bool { config.isPinExpired }
    var pinRemainingSeconds: Int { config.pinRemainingSeconds }
    var autoApproveLocal: Bool { config.autoApproveLocal }
    var pairedDeviceCount: Int { config.tokens.count }
    var remoteAddress: String { (config.remoteAddress ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }

    func setRemoteAddress(_ value: String) {
        queue.sync {
            var next = config
            let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
            next.remoteAddress = trimmed.isEmpty ? nil : trimmed
            saveLocked(next)
            DispatchQueue.main.async { self.config = next }
        }
    }

    func effectiveRemoteAddress(tailscaleIp: String) -> String {
        let custom = remoteAddress
        if !custom.isEmpty { return custom }
        if !tailscaleIp.isEmpty { return "\(tailscaleIp):\(port)" }
        return ""
    }

    func buildShareLink(net: NetworkSnapshot) -> String {
        var items: [URLQueryItem] = []
        if !isPinExpired {
            items.append(URLQueryItem(name: "pin", value: pin))
        }
        if !net.primaryMac.isEmpty {
            items.append(URLQueryItem(name: "mac", value: net.primaryMac))
        }
        if !net.broadcast.isEmpty {
            items.append(URLQueryItem(name: "bcast", value: net.broadcast))
        }
        items.append(URLQueryItem(name: "name", value: net.hostname))
        let remote = effectiveRemoteAddress(tailscaleIp: net.tailscaleIp)
        if !remote.isEmpty {
            items.append(URLQueryItem(name: "remote", value: remote))
        }
        var comps = URLComponents()
        comps.scheme = "maconnect"
        comps.host = net.ip
        comps.port = port
        comps.queryItems = items
        return comps.string ?? "maconnect://\(net.ip):\(port)"
    }

    func regeneratePin() {
        queue.sync {
            let now = Date()
            var next = config
            next.pin = MacConfig.generatePin()
            next.pinCreatedAt = now
            next.pinExpiresAt = now.addingTimeInterval(MacConfig.pairingKeyTTL)
            saveLocked(next)
            DispatchQueue.main.async { self.config = next }
        }
    }

    func setAutoApproveLocal(_ enabled: Bool) {
        queue.sync {
            var next = config
            next.autoApproveLocal = enabled
            saveLocked(next)
            DispatchQueue.main.async { self.config = next }
        }
    }

    func revokeAllDevices() {
        queue.sync {
            var next = config
            next.tokens.removeAll()
            saveLocked(next)
            DispatchQueue.main.async { self.config = next }
        }
    }

    enum PairOutcome {
        case success(String)
        case expired
        case invalid
    }

    func pair(pin suppliedPin: String, deviceName: String) -> PairOutcome {
        queue.sync {
            let trimmed = suppliedPin.trimmingCharacters(in: .whitespacesAndNewlines)
            if !config.autoApproveLocal {
                if config.isPinExpired {
                    return .expired
                }
                guard trimmed == config.pin else {
                    return .invalid
                }
            }
            let token = UUID().uuidString.replacingOccurrences(of: "-", with: "") +
                        UUID().uuidString.replacingOccurrences(of: "-", with: "")
            var next = config
            next.tokens[token] = deviceName.isEmpty ? "Android Device" : deviceName
            saveLocked(next)
            DispatchQueue.main.async { self.config = next }
            return .success(token)
        }
    }

    func isValidToken(_ token: String?) -> Bool {
        guard let token = token, !token.isEmpty else { return false }
        return queue.sync { config.tokens[token] != nil }
    }

    private func saveLocked(_ value: MacConfig) {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        encoder.dateEncodingStrategy = .iso8601
        if let data = try? encoder.encode(value) {
            try? data.write(to: configURL, options: .atomic)
        }
    }
}

enum NetworkInspector {
    static func snapshot() -> NetworkSnapshot {
        let hostname = Host.current().localizedName ?? ProcessInfo.processInfo.hostName
        var ipMap: [String: (ip: String, broadcast: String)] = [:]
        var macMap: [String: String] = [:]

        var ifaddrPtr: UnsafeMutablePointer<ifaddrs>?
        if getifaddrs(&ifaddrPtr) == 0, let first = ifaddrPtr {
            defer { freeifaddrs(first) }
            var cursor: UnsafeMutablePointer<ifaddrs>? = first
            while let ifa = cursor {
                let flags = Int32(ifa.pointee.ifa_flags)
                let isUp = (flags & IFF_UP) != 0
                let isLoopback = (flags & IFF_LOOPBACK) != 0
                let name = String(cString: ifa.pointee.ifa_name)

                if let addr = ifa.pointee.ifa_addr {
                    let family = Int32(addr.pointee.sa_family)
                    if family == AF_INET && isUp && !isLoopback {
                        var ipBuf = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                        if getnameinfo(addr, socklen_t(addr.pointee.sa_len), &ipBuf, socklen_t(ipBuf.count), nil, 0, NI_NUMERICHOST) == 0 {
                            let ip = String(cString: ipBuf)
                            var bcast = "255.255.255.255"
                            if let dst = ifa.pointee.ifa_dstaddr, Int32(dst.pointee.sa_family) == AF_INET {
                                var bBuf = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                                if getnameinfo(dst, socklen_t(dst.pointee.sa_len), &bBuf, socklen_t(bBuf.count), nil, 0, NI_NUMERICHOST) == 0 {
                                    bcast = String(cString: bBuf)
                                }
                            }
                            if !ip.hasPrefix("169.254.") {
                                ipMap[name] = (ip, bcast)
                            }
                        }
                    } else if family == AF_LINK && name.hasPrefix("en") {
                        let sdl = addr.withMemoryRebound(to: sockaddr_dl.self, capacity: 1) { $0.pointee }
                        let nlen = Int(sdl.sdl_nlen)
                        let alen = Int(sdl.sdl_alen)
                        if alen == 6 {
                            let bytes: [UInt8] = withUnsafePointer(to: sdl.sdl_data) { ptr in
                                ptr.withMemoryRebound(to: UInt8.self, capacity: nlen + alen) { raw in
                                    (0..<6).map { raw[nlen + $0] }
                                }
                            }
                            let mac = bytes.map { String(format: "%02x", $0) }.joined(separator: ":")
                            if mac != "00:00:00:00:00:00" {
                                macMap[name] = mac
                            }
                        }
                    }
                }
                cursor = ifa.pointee.ifa_next
            }
        }

        // Detect Tailscale IPv4 address (CGNAT 100.64.0.0/10, typically on utun*)
        let tailscaleIp: String = {
            for (iface, entry) in ipMap.sorted(by: { $0.key < $1.key }) {
                let octets = entry.ip.split(separator: ".").compactMap { Int($0) }
                if octets.count == 4 && octets[0] == 100 && (64...127).contains(octets[1]) {
                    if iface.hasPrefix("utun") || !iface.hasPrefix("en") {
                        return entry.ip
                    }
                }
            }
            return ""
        }()

        // Prefer en0 (Wi-Fi on MacBook Pro), then any active en*, then any non-loopback non-Tailscale interface
        let preferredInterface: String? = {
            if ipMap["en0"] != nil { return "en0" }
            if let en = ipMap.keys.filter({ $0.hasPrefix("en") }).sorted().first { return en }
            if let other = ipMap.keys.filter({ ipMap[$0]?.ip != tailscaleIp }).sorted().first { return other }
            return ipMap.keys.sorted().first
        }()

        let chosenIP = preferredInterface.flatMap { ipMap[$0]?.ip } ?? "127.0.0.1"
        let chosenBroadcast = preferredInterface.flatMap { ipMap[$0]?.broadcast } ?? "255.255.255.255"

        var orderedMacs: [String] = []
        if let iface = preferredInterface, let mac = macMap[iface] {
            orderedMacs.append(mac)
        }
        if let en0Mac = macMap["en0"], !orderedMacs.contains(en0Mac) {
            orderedMacs.append(en0Mac)
        }
        for key in macMap.keys.sorted() {
            if let mac = macMap[key], ipMap[key] != nil, !orderedMacs.contains(mac) {
                orderedMacs.append(mac)
            }
        }

        let (wompAC, wompBattery) = readWompSettings()
        return NetworkSnapshot(
            hostname: hostname,
            ip: chosenIP,
            tailscaleIp: tailscaleIp,
            broadcast: chosenBroadcast,
            macs: orderedMacs,
            primaryMac: orderedMacs.first ?? "",
            wompAC: wompAC,
            wompBattery: wompBattery
        )
    }

    private static func readWompSettings() -> (ac: Bool, battery: Bool) {
        let proc = Process()
        proc.executableURL = URL(fileURLWithPath: "/usr/bin/pmset")
        proc.arguments = ["-g", "custom"]
        let pipe = Pipe()
        proc.standardOutput = pipe
        proc.standardError = Pipe()
        do {
            try proc.run()
            proc.waitUntilExit()
        } catch {
            return (false, false)
        }
        let data = pipe.fileHandleForReading.readDataToEndOfFile()
        guard let output = String(data: data, encoding: .utf8) else { return (false, false) }

        var section = ""
        var ac = false
        var battery = false
        for rawLine in output.components(separatedBy: .newlines) {
            let line = rawLine.trimmingCharacters(in: .whitespaces)
            if line.hasPrefix("Battery Power") {
                section = "battery"
            } else if line.hasPrefix("AC Power") {
                section = "ac"
            } else if line.hasPrefix("womp") {
                let parts = line.split(whereSeparator: { $0.isWhitespace })
                let enabled = parts.last == "1"
                if section == "ac" { ac = enabled }
                if section == "battery" { battery = enabled }
            }
        }
        return (ac, battery)
    }
}

enum AppVersion {
    static var current: String {
        if let v = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String, !v.isEmpty {
            return v
        }
        return "1.0.0"
    }
}
