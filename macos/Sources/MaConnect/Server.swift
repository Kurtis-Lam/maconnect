import Foundation
import Network
import CryptoKit

final class ClientSession: Hashable {
    let id = UUID()
    let connection: NWConnection
    let sendQueue = DispatchQueue(label: "com.maconnect.client.send.\(UUID().uuidString)")
    var isWebSocket = false
    var wantsScreen = false
    var pendingFrames = 0
    var buffer = Data()

    init(connection: NWConnection) {
        self.connection = connection
    }

    static func == (lhs: ClientSession, rhs: ClientSession) -> Bool { lhs.id == rhs.id }
    func hash(into hasher: inout Hasher) { hasher.combine(id) }
}

final class MaConnectServer: NSObject, ObservableObject, NetServiceDelegate {
    static let shared = MaConnectServer()

    @Published private(set) var isRunning = false
    @Published private(set) var connectedClients = 0
    @Published private(set) var lastEvent = "Ready"

    private let serverQueue = DispatchQueue(label: "com.maconnect.server")
    private var listener: NWListener?
    private var netService: NetService?
    private var sessions: [UUID: ClientSession] = [:]
    private let streamer = ScreenStreamer()

    private override init() {
        super.init()
        streamer.onFrame = { [weak self] frameData in
            self?.broadcastBinaryFrame(frameData)
        }
    }

    func start() {
        serverQueue.async { [weak self] in
            guard let self = self, self.listener == nil else { return }
            let portValue = UInt16(ConfigStore.shared.port)
            guard let nwPort = NWEndpoint.Port(rawValue: portValue) else { return }

            let params = NWParameters.tcp
            params.allowLocalEndpointReuse = true

            do {
                let listener = try NWListener(using: params, on: nwPort)
                listener.stateUpdateHandler = { [weak self] state in
                    DispatchQueue.main.async {
                        switch state {
                        case .ready:
                            self?.isRunning = true
                            self?.lastEvent = "Listening on port \(portValue)"
                            self?.publishBonjour(port: Int32(portValue))
                        case .failed(let err):
                            self?.isRunning = false
                            self?.lastEvent = "Error: \(err.localizedDescription)"
                        case .cancelled:
                            self?.isRunning = false
                        default:
                            break
                        }
                    }
                }
                listener.newConnectionHandler = { [weak self] conn in
                    self?.acceptConnection(conn)
                }
                listener.start(queue: self.serverQueue)
                self.listener = listener
            } catch {
                DispatchQueue.main.async {
                    self.isRunning = false
                    self.lastEvent = "Failed to start: \(error.localizedDescription)"
                }
            }
        }
    }

    func stop() {
        serverQueue.async { [weak self] in
            guard let self = self else { return }
            self.streamer.stop()
            self.listener?.cancel()
            self.listener = nil
            for session in self.sessions.values {
                session.connection.cancel()
            }
            self.sessions.removeAll()
            DispatchQueue.main.async {
                self.netService?.stop()
                self.netService = nil
                self.isRunning = false
                self.connectedClients = 0
            }
        }
    }

    func refreshBonjour() {
        let port = Int32(ConfigStore.shared.port)
        DispatchQueue.main.async {
            self.publishBonjour(port: port)
        }
    }

    private func publishBonjour(port: Int32) {
        netService?.stop()
        let net = NetworkInspector.snapshot()
        let service = NetService(domain: "local.", type: "_maconnect._tcp.", name: net.hostname, port: port)
        service.delegate = self
        var txt: [String: Data] = [
            "name": Data(net.hostname.utf8),
            "ip": Data(net.ip.utf8),
            "bcast": Data(net.broadcast.utf8),
            "mac": Data(net.primaryMac.utf8),
            "macs": Data(net.macs.joined(separator: ",").utf8),
            "ver": Data(AppVersion.current.utf8),
            "port": Data(String(port).utf8)
        ]
        if ConfigStore.shared.autoApproveLocal {
            txt["open"] = Data("1".utf8)
        }
        service.setTXTRecord(NetService.data(fromTXTRecord: txt))
        service.publish()
        self.netService = service
    }

    private func acceptConnection(_ connection: NWConnection) {
        let session = ClientSession(connection: connection)
        sessions[session.id] = session

        connection.stateUpdateHandler = { [weak self] state in
            if case .failed = state { self?.removeSession(session) }
            if case .cancelled = state { self?.removeSession(session) }
        }
        connection.start(queue: serverQueue)
        receiveLoop(for: session)
    }

    private func removeSession(_ session: ClientSession) {
        serverQueue.async { [weak self] in
            guard let self = self else { return }
            guard self.sessions.removeValue(forKey: session.id) != nil else { return }
            session.connection.cancel()
            self.updateStreamSubscribers()
            self.updateConnectedCount()
        }
    }

    private func updateConnectedCount() {
        let count = sessions.values.filter { $0.isWebSocket }.count
        DispatchQueue.main.async {
            self.connectedClients = count
        }
    }

    private func updateStreamSubscribers() {
        let count = sessions.values.filter { $0.isWebSocket && $0.wantsScreen }.count
        streamer.updateSubscriberCount(count)
    }

    private func receiveLoop(for session: ClientSession) {
        session.connection.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, isComplete, error in
            guard let self = self else { return }
            if let data = data, !data.isEmpty {
                session.buffer.append(data)
                if session.isWebSocket {
                    self.drainWebSocketFrames(for: session)
                } else {
                    self.tryHandleHTTPRequest(for: session)
                }
            }
            if isComplete || error != nil {
                self.removeSession(session)
                return
            }
            if session.isWebSocket || self.sessions[session.id] != nil {
                self.receiveLoop(for: session)
            }
        }
    }

    // MARK: - HTTP/1.1 Handling

    private func tryHandleHTTPRequest(for session: ClientSession) {
        guard let headerRange = session.buffer.range(of: Data("\r\n\r\n".utf8)) else {
            return
        }
        let headerData = session.buffer.subdata(in: 0..<headerRange.lowerBound)
        guard let headerString = String(data: headerData, encoding: .utf8) else {
            removeSession(session)
            return
        }
        let lines = headerString.components(separatedBy: "\r\n")
        guard let requestLine = lines.first else {
            removeSession(session)
            return
        }
        let parts = requestLine.split(separator: " ")
        guard parts.count >= 2 else {
            removeSession(session)
            return
        }
        let method = String(parts[0]).uppercased()
        let rawPath = String(parts[1])

        var headers: [String: String] = [:]
        for line in lines.dropFirst() {
            if let colon = line.firstIndex(of: ":") {
                let k = line[..<colon].trimmingCharacters(in: .whitespaces).lowercased()
                let v = line[line.index(after: colon)...].trimmingCharacters(in: .whitespaces)
                headers[k] = v
            }
        }

        let contentLength = Int(headers["content-length"] ?? "0") ?? 0
        let bodyStart = headerRange.upperBound
        guard session.buffer.count >= bodyStart + contentLength else {
            return // wait for full HTTP body
        }
        let body = session.buffer.subdata(in: bodyStart..<(bodyStart + contentLength))
        session.buffer.removeSubrange(0..<(bodyStart + contentLength))

        // Check WebSocket upgrade
        if headers["upgrade"]?.lowercased() == "websocket",
           let wsKey = headers["sec-websocket-key"] {
            handleWebSocketUpgrade(session: session, rawPath: rawPath, headers: headers, wsKey: wsKey)
            return
        }

        routeHTTP(session: session, method: method, rawPath: rawPath, headers: headers, body: body)
    }

    private func routeHTTP(session: ClientSession, method: String, rawPath: String, headers: [String: String], body: Data) {
        let components = URLComponents(string: "http://localhost" + rawPath)
        let path = components?.path ?? rawPath
        let token = extractToken(headers: headers, queryItems: components?.queryItems)

        switch (method, path) {
        case ("GET", "/api/info"), ("GET", "/"):
            let net = NetworkInspector.snapshot()
            let iso = ISO8601DateFormatter()
            let payload: [String: Any] = [
                "hostname": net.hostname,
                "version": AppVersion.current,
                "ip": net.ip,
                "tailscaleIp": net.tailscaleIp,
                "remoteAddress": ConfigStore.shared.effectiveRemoteAddress(tailscaleIp: net.tailscaleIp),
                "broadcast": net.broadcast,
                "mac": net.primaryMac,
                "macs": net.macs,
                "port": ConfigStore.shared.port,
                "requiresPin": !ConfigStore.shared.autoApproveLocal,
                "pinExpired": ConfigStore.shared.isPinExpired,
                "pinExpiresAt": iso.string(from: ConfigStore.shared.pinExpiresAt),
                "accessibilityGranted": SystemControl.shared.isAccessibilityGranted(),
                "screenRecordingGranted": SystemControl.shared.isScreenRecordingGranted()
            ]
            sendHTTPJSON(session: session, status: "200 OK", object: payload)

        case ("POST", "/api/pair"):
            let json = (try? JSONSerialization.jsonObject(with: body) as? [String: Any]) ?? [:]
            let pin = json["pin"] as? String ?? ""
            let deviceName = json["deviceName"] as? String ?? "Android Device"
            switch ConfigStore.shared.pair(pin: pin, deviceName: deviceName) {
            case .success(let issued):
                let net = NetworkInspector.snapshot()
                DispatchQueue.main.async { self.lastEvent = "Paired with \(deviceName)" }
                sendHTTPJSON(session: session, status: "200 OK", object: [
                    "ok": true,
                    "token": issued,
                    "hostname": net.hostname,
                    "ip": net.ip,
                    "tailscaleIp": net.tailscaleIp,
                    "remoteAddress": ConfigStore.shared.effectiveRemoteAddress(tailscaleIp: net.tailscaleIp),
                    "broadcast": net.broadcast,
                    "mac": net.primaryMac,
                    "macs": net.macs,
                    "port": ConfigStore.shared.port
                ])
            case .expired:
                sendHTTPJSON(session: session, status: "403 Forbidden", object: [
                    "ok": false,
                    "error": "Pairing key expired (1-minute limit). Use the new key shown in MAConnect on your Mac."
                ])
            case .invalid:
                sendHTTPJSON(session: session, status: "403 Forbidden", object: [
                    "ok": false,
                    "error": "Invalid pairing key"
                ])
            }

        case ("POST", "/api/wake"), ("GET", "/api/wake"):
            // Wake display & promote Dark Wake -> Full Wake
            // Requires valid token if devices are already paired, or local wake header
            let authorized = ConfigStore.shared.isValidToken(token) || ConfigStore.shared.pairedDeviceCount == 0
            if !authorized {
                sendHTTPJSON(session: session, status: "401 Unauthorized", object: ["ok": false, "error": "Unauthorized"])
                return
            }
            SystemControl.shared.wakeDisplayAndSystem()
            DispatchQueue.main.async { self.lastEvent = "Wake triggered from phone" }
            sendHTTPJSON(session: session, status: "200 OK", object: [
                "ok": true,
                "awake": true,
                "hostname": NetworkInspector.snapshot().hostname
            ])

        case ("GET", "/api/status"):
            guard ConfigStore.shared.isValidToken(token) else {
                sendHTTPJSON(session: session, status: "401 Unauthorized", object: ["error": "Unauthorized"])
                return
            }
            DispatchQueue.global(qos: .userInitiated).async {
                let status = SystemControl.shared.getStatus()
                self.sendHTTPEncodable(session: session, status: "200 OK", value: status)
            }

        case ("GET", "/api/apps"):
            guard ConfigStore.shared.isValidToken(token) else {
                sendHTTPJSON(session: session, status: "401 Unauthorized", object: ["error": "Unauthorized"])
                return
            }
            DispatchQueue.global(qos: .userInitiated).async {
                struct AppsResponse: Codable {
                    let running: [RunningAppInfo]
                    let installed: [InstalledAppInfo]
                }
                let resp = AppsResponse(
                    running: SystemControl.shared.listRunningApps(),
                    installed: SystemControl.shared.listInstalledApps()
                )
                self.sendHTTPEncodable(session: session, status: "200 OK", value: resp)
            }

        case ("POST", "/api/action"):
            guard ConfigStore.shared.isValidToken(token) else {
                sendHTTPJSON(session: session, status: "401 Unauthorized", object: ["error": "Unauthorized"])
                return
            }
            let json = (try? JSONSerialization.jsonObject(with: body) as? [String: Any]) ?? [:]
            DispatchQueue.global(qos: .userInitiated).async {
                let result = self.executeAction(json)
                self.sendHTTPJSON(session: session, status: "200 OK", object: result)
            }

        default:
            sendHTTPJSON(session: session, status: "404 Not Found", object: ["error": "Not found"])
        }
    }

    private func executeAction(_ json: [String: Any]) -> [String: Any] {
        let type = (json["type"] as? String ?? "").lowercased()
        switch type {
        case "wake":
            SystemControl.shared.wakeDisplayAndSystem()
            return ["ok": true]
        case "unlock":
            let password = json["password"] as? String ?? ""
            guard !password.isEmpty else {
                return ["ok": false, "error": "Password is required"]
            }
            SystemControl.shared.unlockScreen(password: password)
            DispatchQueue.main.async { self.lastEvent = "Wake & Unlock triggered from phone" }
            return ["ok": true]
        case "volume_set":
            if let v = json["value"] as? Int { SystemControl.shared.setVolume(v) }
            else if let d = json["value"] as? Double { SystemControl.shared.setVolume(Int(d.rounded())) }
            return ["ok": true]
        case "mute_set":
            SystemControl.shared.setMuted(json["muted"] as? Bool ?? false)
            return ["ok": true]
        case "brightness_set":
            if let v = json["value"] as? Int { SystemControl.shared.setBrightness(v) }
            else if let d = json["value"] as? Double { SystemControl.shared.setBrightness(Int(d.rounded())) }
            return ["ok": true]
        case "media":
            SystemControl.shared.sendMediaKey(json["key"] as? String ?? "")
            return ["ok": true]
        case "lock":
            SystemControl.shared.lockScreen()
            return ["ok": true]
        case "sleep_display":
            SystemControl.shared.sleepDisplay()
            return ["ok": true]
        case "sleep_mac":
            SystemControl.shared.sleepMac()
            return ["ok": true]
        case "restart":
            SystemControl.shared.restartMac()
            return ["ok": true]
        case "shutdown":
            SystemControl.shared.shutdownMac()
            return ["ok": true]
        case "dark_mode_toggle":
            let nowDark = SystemControl.shared.toggleDarkMode()
            return ["ok": true, "darkMode": nowDark]
        case "clipboard_get":
            return ["ok": true, "text": SystemControl.shared.getClipboard()]
        case "clipboard_set":
            SystemControl.shared.setClipboard(json["text"] as? String ?? "")
            return ["ok": true]
        case "app_launch":
            SystemControl.shared.launchApp(path: json["path"] as? String, bundleId: json["bundleId"] as? String)
            return ["ok": true]
        case "app_activate":
            if let pid = json["pid"] as? Int { SystemControl.shared.activateApp(pid: Int32(pid)) }
            return ["ok": true]
        case "app_quit":
            if let pid = json["pid"] as? Int { SystemControl.shared.quitApp(pid: Int32(pid)) }
            return ["ok": true]
        case "exec":
            let cmd = json["command"] as? String ?? ""
            let res = SystemControl.shared.runShellCommand(cmd)
            return ["ok": res.exitCode == 0, "exitCode": Int(res.exitCode), "stdout": res.stdout, "stderr": res.stderr]
        default:
            return ["ok": false, "error": "Unknown action: \(type)"]
        }
    }

    private func extractToken(headers: [String: String], queryItems: [URLQueryItem]?) -> String? {
        if let auth = headers["authorization"], auth.lowercased().hasPrefix("bearer ") {
            return String(auth.dropFirst(7)).trimmingCharacters(in: .whitespaces)
        }
        return queryItems?.first(where: { $0.name == "token" })?.value
    }

    private func sendHTTPJSON(session: ClientSession, status: String, object: [String: Any]) {
        let body = (try? JSONSerialization.data(withJSONObject: object)) ?? Data("{}".utf8)
        sendHTTPRaw(session: session, status: status, contentType: "application/json", body: body)
    }

    private func sendHTTPEncodable<T: Encodable>(session: ClientSession, status: String, value: T) {
        let body = (try? JSONEncoder().encode(value)) ?? Data("{}".utf8)
        sendHTTPRaw(session: session, status: status, contentType: "application/json", body: body)
    }

    private func sendHTTPRaw(session: ClientSession, status: String, contentType: String, body: Data) {
        let header = "HTTP/1.1 \(status)\r\nContent-Type: \(contentType)\r\nContent-Length: \(body.count)\r\nConnection: close\r\nAccess-Control-Allow-Origin: *\r\n\r\n"
        var payload = Data(header.utf8)
        payload.append(body)
        session.connection.send(content: payload, completion: .contentProcessed { [weak self] _ in
            self?.removeSession(session)
        })
    }

    // MARK: - RFC 6455 WebSocket

    private func handleWebSocketUpgrade(session: ClientSession, rawPath: String, headers: [String: String], wsKey: String) {
        let components = URLComponents(string: "http://localhost" + rawPath)
        let token = extractToken(headers: headers, queryItems: components?.queryItems)
        guard ConfigStore.shared.isValidToken(token) else {
            sendHTTPJSON(session: session, status: "401 Unauthorized", object: ["error": "Unauthorized"])
            return
        }

        let acceptSeed = wsKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        let digest = Insecure.SHA1.hash(data: Data(acceptSeed.utf8))
        let acceptKey = Data(digest).base64EncodedString()

        let response = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: \(acceptKey)\r\n\r\n"
        session.isWebSocket = true
        updateConnectedCount()
        DispatchQueue.main.async { self.lastEvent = "Phone connected" }

        session.connection.send(content: Data(response.utf8), completion: .contentProcessed { [weak self] err in
            if err != nil {
                self?.removeSession(session)
            } else {
                self?.sendWebSocketText(session: session, text: "{\"type\":\"hello\",\"ok\":true}")
            }
        })
        if !session.buffer.isEmpty {
            drainWebSocketFrames(for: session)
        }
    }

    private func drainWebSocketFrames(for session: ClientSession) {
        while true {
            let buf = session.buffer
            guard buf.count >= 2 else { return }
            let b0 = buf[0]
            let b1 = buf[1]
            let opcode = b0 & 0x0F
            let masked = (b1 & 0x80) != 0
            var payloadLen = Int(b1 & 0x7F)
            var offset = 2

            if payloadLen == 126 {
                guard buf.count >= 4 else { return }
                payloadLen = (Int(buf[2]) << 8) | Int(buf[3])
                offset = 4
            } else if payloadLen == 127 {
                guard buf.count >= 10 else { return }
                var len64: UInt64 = 0
                for i in 0..<8 {
                    len64 = (len64 << 8) | UInt64(buf[2 + i])
                }
                payloadLen = Int(min(len64, 4 * 1024 * 1024))
                offset = 10
            }

            let maskLen = masked ? 4 : 0
            let totalLen = offset + maskLen + payloadLen
            guard buf.count >= totalLen else { return }

            var payload = Data(buf.subdata(in: (offset + maskLen)..<totalLen))
            if masked {
                let maskKey = [buf[offset], buf[offset + 1], buf[offset + 2], buf[offset + 3]]
                for i in 0..<payload.count {
                    payload[i] ^= maskKey[i & 3]
                }
            }
            session.buffer.removeSubrange(0..<totalLen)

            switch opcode {
            case 0x1: // Text frame
                if let text = String(data: payload, encoding: .utf8) {
                    handleWebSocketMessage(session: session, text: text)
                }
            case 0x8: // Close
                removeSession(session)
                return
            case 0x9: // Ping -> Pong
                sendWebSocketFrame(session: session, opcode: 0xA, payload: payload)
            default:
                break
            }
        }
    }

    private func handleWebSocketMessage(session: ClientSession, text: String) {
        guard let data = text.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let type = (json["type"] as? String)?.lowercased() else {
            return
        }

        switch type {
        case "mouse_move":
            let dx = (json["dx"] as? Double) ?? Double(json["dx"] as? Int ?? 0)
            let dy = (json["dy"] as? Double) ?? Double(json["dy"] as? Int ?? 0)
            SystemControl.shared.moveMouseRelative(dx: dx, dy: dy)

        case "mouse_abs":
            let nx = (json["nx"] as? Double) ?? 0.5
            let ny = (json["ny"] as? Double) ?? 0.5
            let display = json["display"] as? Int ?? 0
            SystemControl.shared.moveMouseAbsolute(nx: nx, ny: ny, displayIndex: display)

        case "mouse_btn":
            let button = json["button"] as? String ?? "left"
            let action = json["action"] as? String ?? "click"
            let nx = json["nx"] as? Double
            let ny = json["ny"] as? Double
            let display = json["display"] as? Int ?? 0
            SystemControl.shared.mouseButton(button: button, action: action, nx: nx, ny: ny, displayIndex: display)

        case "scroll":
            let dx = (json["dx"] as? Double) ?? Double(json["dx"] as? Int ?? 0)
            let dy = (json["dy"] as? Double) ?? Double(json["dy"] as? Int ?? 0)
            SystemControl.shared.scroll(dx: dx, dy: dy)

        case "gesture":
            let gesture = json["gesture"] as? String ?? ""
            SystemControl.shared.performGesture(gesture)

        case "text":
            if let str = json["text"] as? String {
                SystemControl.shared.typeText(str)
            }

        case "key":
            let key = json["key"] as? String ?? ""
            let modifiers = json["modifiers"] as? [String] ?? []
            let action = json["action"] as? String ?? "tap"
            SystemControl.shared.pressKey(key: key, modifiers: modifiers, action: action)

        case "media":
            let key = json["key"] as? String ?? ""
            SystemControl.shared.sendMediaKey(key)

        case "wake":
            SystemControl.shared.wakeDisplayAndSystem()
            sendWebSocketText(session: session, text: "{\"type\":\"wake_ack\",\"ok\":true}")

        case "stream_start":
            let display = json["display"] as? Int ?? 0
            let fps = json["fps"] as? Int ?? 18
            let quality = json["quality"] as? Double ?? 0.52
            let maxWidth = json["maxWidth"] as? Int ?? 1280
            session.wantsScreen = true
            updateStreamSubscribers()
            streamer.configureAndStart(displayIndex: display, fps: fps, quality: quality, maxWidth: maxWidth)

        case "stream_stop":
            session.wantsScreen = false
            updateStreamSubscribers()

        case "ping":
            sendWebSocketText(session: session, text: "{\"type\":\"pong\"}")

        default:
            break
        }
    }

    private func broadcastBinaryFrame(_ payload: Data) {
        serverQueue.async { [weak self] in
            guard let self = self else { return }
            let targets = self.sessions.values.filter { $0.isWebSocket && $0.wantsScreen }
            guard !targets.isEmpty else { return }
            let frame = self.buildWebSocketFrame(opcode: 0x2, payload: payload)
            for session in targets {
                session.sendQueue.async {
                    if session.pendingFrames >= 2 { return } // drop frame on slow Wi-Fi to stay low-latency
                    session.pendingFrames += 1
                    session.connection.send(content: frame, completion: .contentProcessed { _ in
                        session.sendQueue.async {
                            session.pendingFrames = max(0, session.pendingFrames - 1)
                        }
                    })
                }
            }
        }
    }

    private func sendWebSocketText(session: ClientSession, text: String) {
        sendWebSocketFrame(session: session, opcode: 0x1, payload: Data(text.utf8))
    }

    private func sendWebSocketFrame(session: ClientSession, opcode: UInt8, payload: Data) {
        let frame = buildWebSocketFrame(opcode: opcode, payload: payload)
        session.sendQueue.async {
            session.connection.send(content: frame, completion: .contentProcessed { _ in })
        }
    }

    private func buildWebSocketFrame(opcode: UInt8, payload: Data) -> Data {
        var header = Data()
        header.append(0x80 | opcode)
        let len = payload.count
        if len < 126 {
            header.append(UInt8(len))
        } else if len <= 65535 {
            header.append(126)
            header.append(UInt8((len >> 8) & 0xFF))
            header.append(UInt8(len & 0xFF))
        } else {
            header.append(127)
            let u64 = UInt64(len)
            for shift in stride(from: 56, through: 0, by: -8) {
                header.append(UInt8((u64 >> shift) & 0xFF))
            }
        }
        var frame = Data(capacity: header.count + payload.count)
        frame.append(header)
        frame.append(payload)
        return frame
    }
}
