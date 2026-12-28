import Foundation
import AppKit
import CoreGraphics
import ApplicationServices
import IOKit.pwr_mgt
import IOKit.ps
import Darwin

struct DisplayInfo: Codable {
    let index: Int
    let id: UInt32
    let x: Double
    let y: Double
    let width: Double
    let height: Double
    let isMain: Bool
}

struct RunningAppInfo: Codable {
    let pid: Int32
    let name: String
    let bundleId: String
    let isActive: Bool
}

struct InstalledAppInfo: Codable {
    let name: String
    let path: String
    let bundleId: String
}

struct ShellResult: Codable {
    let exitCode: Int32
    let stdout: String
    let stderr: String
}

struct SystemStatus: Codable {
    let hostname: String
    let version: String
    let osVersion: String
    let ip: String
    let broadcast: String
    let macs: [String]
    let wompAC: Bool
    let wompBattery: Bool
    let batteryLevel: Int
    let isCharging: Bool
    let onACPower: Bool
    let volume: Int
    let isMuted: Bool
    let brightness: Int
    let darkMode: Bool
    let cpuLoadPercent: Int
    let memoryUsedGB: Double
    let memoryTotalGB: Double
    let frontmostApp: String
    let uptimeSeconds: Int
    let accessibilityGranted: Bool
    let screenRecordingGranted: Bool
    let displays: [DisplayInfo]
}

final class SystemControl {
    static let shared = SystemControl()

    private let inputQueue = DispatchQueue(label: "com.maconnect.input", qos: .userInteractive)
    private let wakeStateQueue = DispatchQueue(label: "com.maconnect.wake")
    private var wakeSystemAssertionID: IOPMAssertionID = 0
    private var wakeDisplayAssertionID: IOPMAssertionID = 0
    private var wakeReleaseWorkItem: DispatchWorkItem?
    private var wakeCaffeinateProc: Process?
    private var leftButtonDown = false
    private var rightButtonDown = false
    private var middleButtonDown = false

    private typealias DisplayServicesGetBrightnessFn = @convention(c) (CGDirectDisplayID, UnsafeMutablePointer<Float>) -> Int32
    private typealias DisplayServicesSetBrightnessFn = @convention(c) (CGDirectDisplayID, Float) -> Int32
    private typealias SACLockScreenImmediateFn = @convention(c) () -> Void
    private typealias CoreDockSendNotificationFn = @convention(c) (CFString, UnsafeMutableRawPointer?) -> Int32

    private lazy var displayServicesHandle: UnsafeMutableRawPointer? = {
        dlopen("/System/Library/PrivateFrameworks/DisplayServices.framework/DisplayServices", RTLD_LAZY)
    }()

    private lazy var loginFrameworkHandle: UnsafeMutableRawPointer? = {
        dlopen("/System/Library/Frameworks/login.framework/Versions/Current/login", RTLD_LAZY)
    }()

    private lazy var appServicesHandle: UnsafeMutableRawPointer? = {
        dlopen("/System/Library/Frameworks/ApplicationServices.framework/ApplicationServices", RTLD_LAZY)
    }()

    private init() {}

    // MARK: - Permissions

    func isAccessibilityGranted() -> Bool {
        AXIsProcessTrusted()
    }

    func requestAccessibilityPrompt() {
        let options = [kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String: true] as CFDictionary
        _ = AXIsProcessTrustedWithOptions(options)
    }

    func isScreenRecordingGranted() -> Bool {
        CGPreflightScreenCaptureAccess()
    }

    func requestScreenRecordingPrompt() {
        _ = CGRequestScreenCaptureAccess()
    }

    // MARK: - Wake Engine (Dark Wake / Closed-Lid -> Full Wake & Stay Awake)

    func wakeDisplayAndSystem() {
        // 1. IOKit User Activity assertion promotes Dark Wake to Full Wake & turns display on
        var activityID: IOPMAssertionID = 0
        _ = IOPMAssertionDeclareUserActivity(
            "MAConnect Remote Wake" as CFString,
            kIOPMUserActiveLocal,
            &activityID
        )

        // 2. Hold system & display sleep assertions for 120s so closed-lid Macs don't re-sleep
        wakeStateQueue.async {
            self.wakeReleaseWorkItem?.cancel()

            if self.wakeSystemAssertionID == 0 {
                var sysID: IOPMAssertionID = 0
                if IOPMAssertionCreateWithName(
                    kIOPMAssertionTypePreventUserIdleSystemSleep as CFString,
                    IOPMAssertionLevel(kIOPMAssertionLevelOn),
                    "MAConnect Remote Wake (System)" as CFString,
                    &sysID
                ) == kIOReturnSuccess {
                    self.wakeSystemAssertionID = sysID
                }
            }

            if self.wakeDisplayAssertionID == 0 {
                var dispID: IOPMAssertionID = 0
                if IOPMAssertionCreateWithName(
                    kIOPMAssertionTypePreventUserIdleDisplaySleep as CFString,
                    IOPMAssertionLevel(kIOPMAssertionLevelOn),
                    "MAConnect Remote Wake (Display)" as CFString,
                    &dispID
                ) == kIOReturnSuccess {
                    self.wakeDisplayAssertionID = dispID
                }
            }

            let releaseItem = DispatchWorkItem { [weak self] in
                guard let self = self else { return }
                if self.wakeSystemAssertionID != 0 {
                    IOPMAssertionRelease(self.wakeSystemAssertionID)
                    self.wakeSystemAssertionID = 0
                }
                if self.wakeDisplayAssertionID != 0 {
                    IOPMAssertionRelease(self.wakeDisplayAssertionID)
                    self.wakeDisplayAssertionID = 0
                }
            }
            self.wakeReleaseWorkItem = releaseItem
            self.wakeStateQueue.asyncAfter(deadline: .now() + 120.0, execute: releaseItem)

            // 3. caffeinate -d -i -s -u -t 120 keeps Apple Silicon Macs awake after dark/lid wake
            if let existing = self.wakeCaffeinateProc, existing.isRunning {
                existing.terminate()
            }
            let proc = Process()
            proc.executableURL = URL(fileURLWithPath: "/usr/bin/caffeinate")
            proc.arguments = ["-d", "-i", "-s", "-u", "-t", "120"]
            proc.standardOutput = Pipe()
            proc.standardError = Pipe()
            try? proc.run()
            self.wakeCaffeinateProc = proc
        }

        // 4. Subtle cursor nudge to guarantee HID activity registration
        inputQueue.async {
            let pos = self.currentCursorPosition()
            if let move = CGEvent(mouseEventSource: nil, mouseType: .mouseMoved, mouseCursorPosition: pos, mouseButton: .left) {
                move.post(tap: .cghidEventTap)
            }
        }
    }

    func unlockScreen(password: String) {
        guard !password.isEmpty else { return }
        wakeDisplayAndSystem()

        inputQueue.async {
            // Allow display and loginwindow/lock screen to wake up and accept input
            usleep(900_000)

            // Dismiss screensaver / clock overlay so password input is focused
            let pos = self.currentCursorPosition()
            if let move = CGEvent(mouseEventSource: nil, mouseType: .mouseMoved, mouseCursorPosition: pos, mouseButton: .left) {
                move.post(tap: .cghidEventTap)
            }
            self.postKeyCode(49, flags: [], action: "tap") // Space
            usleep(650_000)

            // Clear any stray text in the password field
            self.postKeyCode(0, flags: .maskCommand, action: "tap") // Cmd+A
            usleep(60_000)
            self.postKeyCode(51, flags: [], action: "tap") // Delete
            usleep(120_000)

            // Type password using virtual keycodes (more reliable than Unicode on macOS Lock Screen)
            for ch in password {
                if let (code, shift) = Self.asciiKeyCode(for: ch) {
                    let flags: CGEventFlags = shift ? [.maskShift] : []
                    self.postKeyCode(code, flags: flags, action: "tap")
                } else {
                    let utf16 = Array(String(ch).utf16)
                    if let down = CGEvent(keyboardEventSource: nil, virtualKey: 0, keyDown: true),
                       let up = CGEvent(keyboardEventSource: nil, virtualKey: 0, keyDown: false) {
                        down.keyboardSetUnicodeString(stringLength: utf16.count, unicodeString: utf16)
                        up.keyboardSetUnicodeString(stringLength: utf16.count, unicodeString: utf16)
                        down.post(tap: .cghidEventTap)
                        up.post(tap: .cghidEventTap)
                    }
                }
                usleep(30_000)
            }

            usleep(180_000)
            self.postKeyCode(36, flags: [], action: "tap") // Return
        }
    }

    // MARK: - Displays

    func listDisplays() -> [DisplayInfo] {
        var displayCount: UInt32 = 0
        var activeDisplays = [CGDirectDisplayID](repeating: 0, count: 16)
        guard CGGetActiveDisplayList(16, &activeDisplays, &displayCount) == .success, displayCount > 0 else {
            let mainId = CGMainDisplayID()
            let bounds = CGDisplayBounds(mainId)
            return [DisplayInfo(index: 0, id: mainId, x: bounds.origin.x, y: bounds.origin.y, width: bounds.width, height: bounds.height, isMain: true)]
        }

        let mainId = CGMainDisplayID()
        let ids = Array(activeDisplays.prefix(Int(displayCount)))
        // Put main display first so index 0 is always main display
        let sorted = ids.sorted { ($0 == mainId ? 0 : 1) < ($1 == mainId ? 0 : 1) }
        return sorted.enumerated().map { idx, id in
            let b = CGDisplayBounds(id)
            return DisplayInfo(
                index: idx,
                id: id,
                x: Double(b.origin.x),
                y: Double(b.origin.y),
                width: Double(b.width),
                height: Double(b.height),
                isMain: id == mainId
            )
        }
    }

    private func currentCursorPosition() -> CGPoint {
        CGEvent(source: nil)?.location ?? .zero
    }

    private func clampToDisplays(_ point: CGPoint) -> CGPoint {
        let displays = listDisplays()
        guard !displays.isEmpty else { return point }
        var minX = Double.infinity, minY = Double.infinity
        var maxX = -Double.infinity, maxY = -Double.infinity
        for d in displays {
            minX = min(minX, d.x)
            minY = min(minY, d.y)
            maxX = max(maxX, d.x + d.width - 1)
            maxY = max(maxY, d.y + d.height - 1)
        }
        return CGPoint(
            x: max(minX, min(maxX, Double(point.x))),
            y: max(minY, min(maxY, Double(point.y)))
        )
    }

    // MARK: - Mouse & Trackpad

    func moveMouseRelative(dx: Double, dy: Double) {
        inputQueue.async {
            let cur = self.currentCursorPosition()
            let next = self.clampToDisplays(CGPoint(x: Double(cur.x) + dx, y: Double(cur.y) + dy))
            let type: CGEventType
            let btn: CGMouseButton
            if self.leftButtonDown {
                type = .leftMouseDragged
                btn = .left
            } else if self.rightButtonDown {
                type = .rightMouseDragged
                btn = .right
            } else if self.middleButtonDown {
                type = .otherMouseDragged
                btn = .center
            } else {
                type = .mouseMoved
                btn = .left
            }
            if let ev = CGEvent(mouseEventSource: nil, mouseType: type, mouseCursorPosition: next, mouseButton: btn) {
                ev.setIntegerValueField(.mouseEventDeltaX, value: Int64(dx.rounded()))
                ev.setIntegerValueField(.mouseEventDeltaY, value: Int64(dy.rounded()))
                ev.post(tap: .cghidEventTap)
            }
        }
    }

    func moveMouseAbsolute(nx: Double, ny: Double, displayIndex: Int) {
        inputQueue.async {
            let point = self.resolveNormalizedPoint(nx: nx, ny: ny, displayIndex: displayIndex)
            let type: CGEventType = self.leftButtonDown ? .leftMouseDragged : .mouseMoved
            if let ev = CGEvent(mouseEventSource: nil, mouseType: type, mouseCursorPosition: point, mouseButton: .left) {
                ev.post(tap: .cghidEventTap)
            }
        }
    }

    func mouseButton(button: String, action: String, nx: Double?, ny: Double?, displayIndex: Int) {
        inputQueue.async {
            let point: CGPoint
            if let nx = nx, let ny = ny {
                point = self.resolveNormalizedPoint(nx: nx, ny: ny, displayIndex: displayIndex)
                if let move = CGEvent(mouseEventSource: nil, mouseType: .mouseMoved, mouseCursorPosition: point, mouseButton: .left) {
                    move.post(tap: .cghidEventTap)
                }
            } else {
                point = self.currentCursorPosition()
            }

            let (downType, upType, cgBtn): (CGEventType, CGEventType, CGMouseButton) = {
                switch button.lowercased() {
                case "right": return (.rightMouseDown, .rightMouseUp, .right)
                case "middle": return (.otherMouseDown, .otherMouseUp, .center)
                default: return (.leftMouseDown, .leftMouseUp, .left)
                }
            }()

            func setHeld(_ held: Bool) {
                switch cgBtn {
                case .left: self.leftButtonDown = held
                case .right: self.rightButtonDown = held
                default: self.middleButtonDown = held
                }
            }

            func post(_ type: CGEventType, clickState: Int64) {
                if let ev = CGEvent(mouseEventSource: nil, mouseType: type, mouseCursorPosition: point, mouseButton: cgBtn) {
                    ev.setIntegerValueField(.mouseEventClickState, value: clickState)
                    ev.post(tap: .cghidEventTap)
                }
            }

            switch action.lowercased() {
            case "down":
                setHeld(true)
                post(downType, clickState: 1)
            case "up":
                setHeld(false)
                post(upType, clickState: 1)
            case "double":
                post(downType, clickState: 1)
                post(upType, clickState: 1)
                usleep(35_000)
                post(downType, clickState: 2)
                post(upType, clickState: 2)
                setHeld(false)
            case "triple":
                for c in 1...3 {
                    post(downType, clickState: Int64(c))
                    post(upType, clickState: Int64(c))
                    usleep(30_000)
                }
                setHeld(false)
            default: // click
                post(downType, clickState: 1)
                usleep(20_000)
                post(upType, clickState: 1)
                setHeld(false)
            }
        }
    }

    func scroll(dx: Double, dy: Double) {
        inputQueue.async {
            if let ev = CGEvent(
                scrollWheelEvent2Source: nil,
                units: .pixel,
                wheelCount: 2,
                wheel1: Int32(dy.rounded()),
                wheel2: Int32(dx.rounded()),
                wheel3: 0
            ) {
                ev.post(tap: .cghidEventTap)
            }
        }
    }

    func performGesture(_ name: String) {
        inputQueue.async {
            switch name.lowercased() {
            case "mission_control":
                if !self.sendDockNotification("com.apple.expose.awake") {
                    self.postKeyCode(126, flags: [.maskControl, .maskSecondaryFn, .maskNumericPad], action: "tap")
                }
            case "app_expose":
                if !self.sendDockNotification("com.apple.expose.front.awake") {
                    self.postKeyCode(125, flags: [.maskControl, .maskSecondaryFn, .maskNumericPad], action: "tap")
                }
            case "show_desktop":
                _ = self.sendDockNotification("com.apple.showdesktop.awake")
            case "space_left":
                self.postDockSwipe(horizontal: true, direction: 1.0)
            case "space_right":
                self.postDockSwipe(horizontal: true, direction: -1.0)
            default:
                break
            }
        }
    }

    private func sendDockNotification(_ notification: String) -> Bool {
        guard let handle = appServicesHandle,
              let sym = dlsym(handle, "CoreDockSendNotification") else {
            return false
        }
        let fn = unsafeBitCast(sym, to: CoreDockSendNotificationFn.self)
        return fn(notification as CFString, nil) == 0
    }

    private func postDockSwipe(horizontal: Bool, direction: Double) {
        // Synthesize native macOS multi-finger Dock Swipe gesture (works even if Ctrl+Arrow shortcuts are disabled)
        let eventType = CGEventType(rawValue: 29)! // kCGEventGesture
        let phases: [(UInt32, Double)] = [
            (1, 0.0),                  // began
            (2, direction * 0.25),     // changed
            (2, direction * 0.60),     // changed
            (4, direction * 1.0)       // ended
        ]
        var postedAny = false
        for (phase, progress) in phases {
            guard let ev = CGEvent(source: nil) else { continue }
            ev.type = eventType
            // Field 55 = type (29), 110 = subtype (23 = DockSwipe)
            ev.setIntegerValueField(CGEventField(rawValue: 110)!, value: 23)
            // Field 123 = motion (1 = horizontal, 2 = vertical)
            ev.setIntegerValueField(CGEventField(rawValue: 123)!, value: horizontal ? 1 : 2)
            // Field 132 = phase (1 began, 2 changed, 4 ended)
            ev.setIntegerValueField(CGEventField(rawValue: 132)!, value: Int64(phase))
            // Field 124 = swipe progress / delta, 129 = velocity
            ev.setDoubleValueField(CGEventField(rawValue: 124)!, value: progress)
            ev.setDoubleValueField(CGEventField(rawValue: 129)!, value: direction * 2.0)
            ev.post(tap: .cghidEventTap)
            postedAny = true
            usleep(12_000)
        }
        if !postedAny {
            let code: CGKeyCode = direction > 0 ? 123 : 124
            postKeyCode(code, flags: [.maskControl, .maskSecondaryFn, .maskNumericPad], action: "tap")
        }
    }

    private func resolveNormalizedPoint(nx: Double, ny: Double, displayIndex: Int) -> CGPoint {
        let displays = listDisplays()
        let d = displays.indices.contains(displayIndex) ? displays[displayIndex] : displays[0]
        let cx = d.x + max(0.0, min(1.0, nx)) * max(1.0, d.width - 1.0)
        let cy = d.y + max(0.0, min(1.0, ny)) * max(1.0, d.height - 1.0)
        return CGPoint(x: cx, y: cy)
    }

    // MARK: - Keyboard & Text

    func typeText(_ text: String) {
        guard !text.isEmpty else { return }
        inputQueue.async {
            for scalar in text {
                if scalar == "\n" {
                    self.postKeyCode(36, flags: [], action: "tap")
                    continue
                }
                if scalar == "\t" {
                    self.postKeyCode(48, flags: [], action: "tap")
                    continue
                }
                let utf16 = Array(String(scalar).utf16)
                if let down = CGEvent(keyboardEventSource: nil, virtualKey: 0, keyDown: true),
                   let up = CGEvent(keyboardEventSource: nil, virtualKey: 0, keyDown: false) {
                    down.keyboardSetUnicodeString(stringLength: utf16.count, unicodeString: utf16)
                    up.keyboardSetUnicodeString(stringLength: utf16.count, unicodeString: utf16)
                    down.post(tap: .cghidEventTap)
                    up.post(tap: .cghidEventTap)
                }
                usleep(6_000)
            }
        }
    }

    func pressKey(key: String, modifiers: [String], action: String = "tap") {
        inputQueue.async {
            let flags = self.flagsFrom(modifiers)
            if let code = Self.keyCodeMap[key.lowercased()] {
                self.postKeyCode(code, flags: flags, action: action)
            } else if key.count == 1 && flags.isEmpty {
                let utf16 = Array(key.utf16)
                if let down = CGEvent(keyboardEventSource: nil, virtualKey: 0, keyDown: true),
                   let up = CGEvent(keyboardEventSource: nil, virtualKey: 0, keyDown: false) {
                    down.keyboardSetUnicodeString(stringLength: utf16.count, unicodeString: utf16)
                    up.keyboardSetUnicodeString(stringLength: utf16.count, unicodeString: utf16)
                    down.post(tap: .cghidEventTap)
                    up.post(tap: .cghidEventTap)
                }
            }
        }
    }

    private func postKeyCode(_ code: CGKeyCode, flags: CGEventFlags, action: String) {
        let lower = action.lowercased()
        let isArrow = (code == 123 || code == 124 || code == 125 || code == 126)
        var effectiveFlags = flags
        if isArrow {
            effectiveFlags.insert(.maskSecondaryFn)
            effectiveFlags.insert(.maskNumericPad)
        }

        // Send explicit modifier key down/up events for tap combos so macOS system shortcuts register reliably.
        let modifierKeys: [(CGEventFlags, CGKeyCode)] = [
            (.maskControl, 59),
            (.maskAlternate, 58),
            (.maskShift, 56),
            (.maskCommand, 55)
        ]
        let heldMods = lower == "tap" ? modifierKeys.filter { flags.contains($0.0) } : []

        if !heldMods.isEmpty {
            var runningFlags: CGEventFlags = []
            for (flag, modCode) in heldMods {
                runningFlags.insert(flag)
                if let modDown = CGEvent(keyboardEventSource: nil, virtualKey: modCode, keyDown: true) {
                    modDown.flags = runningFlags
                    modDown.post(tap: .cghidEventTap)
                }
            }
            usleep(10_000)
        }

        if lower == "down" || lower == "tap" {
            if let down = CGEvent(keyboardEventSource: nil, virtualKey: code, keyDown: true) {
                down.flags = effectiveFlags
                down.post(tap: .cghidEventTap)
            }
        }
        if lower == "tap" {
            usleep(18_000)
        }
        if lower == "up" || lower == "tap" {
            if let up = CGEvent(keyboardEventSource: nil, virtualKey: code, keyDown: false) {
                up.flags = effectiveFlags
                up.post(tap: .cghidEventTap)
            }
        }

        if !heldMods.isEmpty {
            usleep(10_000)
            var runningFlags = flags
            for (flag, modCode) in heldMods.reversed() {
                runningFlags.remove(flag)
                if let modUp = CGEvent(keyboardEventSource: nil, virtualKey: modCode, keyDown: false) {
                    modUp.flags = runningFlags
                    modUp.post(tap: .cghidEventTap)
                }
            }
        }
    }

    private func flagsFrom(_ modifiers: [String]) -> CGEventFlags {
        var flags: CGEventFlags = []
        for m in modifiers {
            switch m.lowercased() {
            case "cmd", "command", "meta", "super": flags.insert(.maskCommand)
            case "opt", "option", "alt": flags.insert(.maskAlternate)
            case "ctrl", "control": flags.insert(.maskControl)
            case "shift": flags.insert(.maskShift)
            case "fn": flags.insert(.maskSecondaryFn)
            default: break
            }
        }
        return flags
    }

    private static let shiftedCharMap: [Character: Character] = [
        "!": "1", "@": "2", "#": "3", "$": "4", "%": "5", "^": "6", "&": "7", "*": "8", "(": "9", ")": "0",
        "_": "-", "+": "=", "{": "[", "}": "]", "|": "\\", ":": ";", "\"": "'", "<": ",", ">": ".", "?": "/", "~": "`"
    ]

    private static func asciiKeyCode(for ch: Character) -> (CGKeyCode, Bool)? {
        if let unshifted = shiftedCharMap[ch], let code = keyCodeMap[String(unshifted)] {
            return (code, true)
        }
        let s = String(ch)
        if s.count == 1, let code = keyCodeMap[s.lowercased()] {
            let isUpper = ch.isUppercase
            return (code, isUpper)
        }
        return nil
    }

    private static let keyCodeMap: [String: CGKeyCode] = [
        "a": 0, "s": 1, "d": 2, "f": 3, "h": 4, "g": 5, "z": 6, "x": 7, "c": 8, "v": 9,
        "b": 11, "q": 12, "w": 13, "e": 14, "r": 15, "y": 16, "t": 17, "1": 18, "2": 19,
        "3": 20, "4": 21, "6": 22, "5": 23, "=": 24, "9": 25, "7": 26, "-": 27, "8": 28,
        "0": 29, "]": 30, "o": 31, "u": 32, "[": 33, "i": 34, "p": 35, "return": 36, "enter": 36,
        "l": 37, "j": 38, "'": 39, "k": 40, ";": 41, "\\": 42, ",": 43, "/": 44, "n": 45,
        "m": 46, ".": 47, "tab": 48, "space": 49, " ": 49, "`": 50,
        "backspace": 51, "delete": 51, "forwarddelete": 117,
        "escape": 53, "esc": 53,
        "command": 55, "cmd": 55, "shift": 56, "capslock": 57, "option": 58, "opt": 58,
        "control": 59, "ctrl": 59, "fn": 63,
        "f17": 64, "f18": 79, "f19": 80, "f20": 90,
        "f5": 96, "f6": 97, "f7": 98, "f3": 99, "f8": 100, "f9": 101, "f11": 103,
        "f13": 105, "f16": 106, "f14": 107, "f10": 109, "f12": 111, "f15": 113,
        "home": 115, "pageup": 116, "f4": 118, "end": 119, "f2": 120, "pagedown": 121, "f1": 122,
        "left": 123, "right": 124, "down": 125, "up": 126
    ]

    // MARK: - Media, Volume & Brightness

    func sendMediaKey(_ name: String) {
        let keyCode: Int?
        switch name.lowercased() {
        case "vol_up": keyCode = 0
        case "vol_down": keyCode = 1
        case "bright_up": keyCode = 2
        case "bright_down": keyCode = 3
        case "mute": keyCode = 7
        case "play_pause", "play", "pause": keyCode = 16
        case "next": keyCode = 17
        case "prev", "previous": keyCode = 18
        default: keyCode = nil
        }
        guard let code = keyCode else { return }
        DispatchQueue.main.async {
            for isDown in [true, false] {
                let flags = NSEvent.ModifierFlags(rawValue: isDown ? 0xa00 : 0xb00)
                let data1 = (code << 16) | ((isDown ? 0xa : 0xb) << 8)
                if let ev = NSEvent.otherEvent(
                    with: .systemDefined,
                    location: .zero,
                    modifierFlags: flags,
                    timestamp: 0,
                    windowNumber: 0,
                    context: nil,
                    subtype: 8,
                    data1: data1,
                    data2: -1
                ) {
                    ev.cgEvent?.post(tap: .cghidEventTap)
                }
            }
        }
    }

    func getVolumeState() -> (volume: Int, muted: Bool) {
        let out = runAppleScript("set v to get volume settings\nreturn (output volume of v as string) & \",\" & (output muted of v as string)")
        let parts = out.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: ",")
        let vol = parts.first.flatMap { Int($0) } ?? 50
        let muted = parts.count > 1 && parts[1].lowercased() == "true"
        return (vol, muted)
    }

    func setVolume(_ value: Int) {
        let clamped = max(0, min(100, value))
        _ = runAppleScript("set volume output volume \(clamped)")
    }

    func setMuted(_ muted: Bool) {
        _ = runAppleScript("set volume output muted \(muted ? "true" : "false")")
    }

    func getBrightness() -> Int {
        if let handle = displayServicesHandle,
           let sym = dlsym(handle, "DisplayServicesGetBrightness") {
            let fn = unsafeBitCast(sym, to: DisplayServicesGetBrightnessFn.self)
            var value: Float = 0.5
            if fn(CGMainDisplayID(), &value) == 0 {
                return max(0, min(100, Int((value * 100.0).rounded())))
            }
        }
        return -1
    }

    func setBrightness(_ percent: Int) {
        let clamped = max(0, min(100, percent))
        if let handle = displayServicesHandle,
           let sym = dlsym(handle, "DisplayServicesSetBrightness") {
            let fn = unsafeBitCast(sym, to: DisplayServicesSetBrightnessFn.self)
            _ = fn(CGMainDisplayID(), Float(clamped) / 100.0)
            return
        }
        // Fallback: nudge via brightness keys if DisplayServices unavailable
        sendMediaKey(clamped >= 50 ? "bright_up" : "bright_down")
    }

    // MARK: - Power & System Actions

    func lockScreen() {
        if let handle = loginFrameworkHandle,
           let sym = dlsym(handle, "SACLockScreenImmediate") {
            let fn = unsafeBitCast(sym, to: SACLockScreenImmediateFn.self)
            DispatchQueue.main.async { fn() }
            return
        }
        pressKey(key: "q", modifiers: ["ctrl", "cmd"])
    }

    func sleepDisplay() {
        runBinary("/usr/bin/pmset", args: ["displaysleepnow"])
    }

    func sleepMac() {
        runBinary("/usr/bin/pmset", args: ["sleepnow"])
    }

    func restartMac() {
        _ = runAppleScript("tell application \"System Events\" to restart")
    }

    func shutdownMac() {
        _ = runAppleScript("tell application \"System Events\" to shut down")
    }

    func isDarkMode() -> Bool {
        UserDefaults.standard.string(forKey: "AppleInterfaceStyle")?.lowercased() == "dark"
    }

    func toggleDarkMode() -> Bool {
        _ = runAppleScript("tell application \"System Events\" to tell appearance preferences to set dark mode to not dark mode")
        return isDarkMode()
    }

    // MARK: - Clipboard

    func getClipboard() -> String {
        var result = ""
        let work = {
            result = NSPasteboard.general.string(forType: .string) ?? ""
        }
        if Thread.isMainThread { work() } else { DispatchQueue.main.sync(execute: work) }
        return result
    }

    func setClipboard(_ text: String) {
        let work = {
            NSPasteboard.general.clearContents()
            NSPasteboard.general.setString(text, forType: .string)
        }
        if Thread.isMainThread { work() } else { DispatchQueue.main.sync(execute: work) }
    }

    // MARK: - Apps & Shell

    func listRunningApps() -> [RunningAppInfo] {
        var result: [RunningAppInfo] = []
        let work = {
            result = NSWorkspace.shared.runningApplications
                .filter { $0.activationPolicy == .regular }
                .map {
                    RunningAppInfo(
                        pid: $0.processIdentifier,
                        name: $0.localizedName ?? "Unknown",
                        bundleId: $0.bundleIdentifier ?? "",
                        isActive: $0.isActive
                    )
                }
                .sorted { ($0.isActive ? 0 : 1, $0.name.lowercased()) < ($1.isActive ? 0 : 1, $1.name.lowercased()) }
        }
        if Thread.isMainThread { work() } else { DispatchQueue.main.sync(execute: work) }
        return result
    }

    func listInstalledApps() -> [InstalledAppInfo] {
        let dirs = ["/Applications", "/System/Applications", NSHomeDirectory() + "/Applications"]
        var seen = Set<String>()
        var apps: [InstalledAppInfo] = []
        let fm = FileManager.default
        for dir in dirs {
            guard let items = try? fm.contentsOfDirectory(atPath: dir) else { continue }
            for item in items where item.hasSuffix(".app") {
                let fullPath = (dir as NSString).appendingPathComponent(item)
                let name = (item as NSString).deletingPathExtension
                if seen.insert(name.lowercased()).inserted {
                    let bundleId = Bundle(path: fullPath)?.bundleIdentifier ?? ""
                    apps.append(InstalledAppInfo(name: name, path: fullPath, bundleId: bundleId))
                }
            }
        }
        return apps.sorted { $0.name.lowercased() < $1.name.lowercased() }
    }

    func launchApp(path: String?, bundleId: String?) {
        if let path = path, !path.isEmpty {
            runBinary("/usr/bin/open", args: [path])
        } else if let bundleId = bundleId, !bundleId.isEmpty {
            runBinary("/usr/bin/open", args: ["-b", bundleId])
        }
    }

    func activateApp(pid: Int32) {
        DispatchQueue.main.async {
            NSRunningApplication(processIdentifier: pid)?.activate(options: [.activateIgnoringOtherApps, .activateAllWindows])
        }
    }

    func quitApp(pid: Int32) {
        DispatchQueue.main.async {
            NSRunningApplication(processIdentifier: pid)?.terminate()
        }
    }

    func runShellCommand(_ command: String, timeoutSeconds: Double = 15.0) -> ShellResult {
        let proc = Process()
        proc.executableURL = URL(fileURLWithPath: "/bin/zsh")
        proc.arguments = ["-lc", command]
        let outPipe = Pipe()
        let errPipe = Pipe()
        proc.standardOutput = outPipe
        proc.standardError = errPipe

        do {
            try proc.run()
        } catch {
            return ShellResult(exitCode: -1, stdout: "", stderr: error.localizedDescription)
        }

        let sema = DispatchSemaphore(value: 0)
        proc.terminationHandler = { _ in sema.signal() }
        if sema.wait(timeout: .now() + timeoutSeconds) == .timedOut {
            proc.terminate()
            return ShellResult(exitCode: 124, stdout: "", stderr: "Command timed out after \(Int(timeoutSeconds))s")
        }

        let stdout = String(data: outPipe.fileHandleForReading.readDataToEndOfFile(), encoding: .utf8) ?? ""
        let stderr = String(data: errPipe.fileHandleForReading.readDataToEndOfFile(), encoding: .utf8) ?? ""
        return ShellResult(exitCode: proc.terminationStatus, stdout: String(stdout.prefix(64_000)), stderr: String(stderr.prefix(16_000)))
    }

    // MARK: - Telemetry

    func getStatus() -> SystemStatus {
        let net = NetworkInspector.snapshot()
        let battery = readBatteryInfo()
        let vol = getVolumeState()
        let bright = getBrightness()
        let mem = readMemoryUsage()
        let load = readCpuLoadPercent()
        var frontApp = ""
        let getFront = {
            frontApp = NSWorkspace.shared.frontmostApplication?.localizedName ?? ""
        }
        if Thread.isMainThread { getFront() } else { DispatchQueue.main.sync(execute: getFront) }

        return SystemStatus(
            hostname: net.hostname,
            version: AppVersion.current,
            osVersion: ProcessInfo.processInfo.operatingSystemVersionString,
            ip: net.ip,
            broadcast: net.broadcast,
            macs: net.macs,
            wompAC: net.wompAC,
            wompBattery: net.wompBattery,
            batteryLevel: battery.level,
            isCharging: battery.charging,
            onACPower: battery.onAC,
            volume: vol.volume,
            isMuted: vol.muted,
            brightness: bright,
            darkMode: isDarkMode(),
            cpuLoadPercent: load,
            memoryUsedGB: mem.usedGB,
            memoryTotalGB: mem.totalGB,
            frontmostApp: frontApp,
            uptimeSeconds: Int(ProcessInfo.processInfo.systemUptime),
            accessibilityGranted: isAccessibilityGranted(),
            screenRecordingGranted: isScreenRecordingGranted(),
            displays: listDisplays()
        )
    }

    private func readBatteryInfo() -> (level: Int, charging: Bool, onAC: Bool) {
        guard let blob = IOPSCopyPowerSourcesInfo()?.takeRetainedValue(),
              let list = IOPSCopyPowerSourcesList(blob)?.takeRetainedValue() as? [CFTypeRef] else {
            return (100, false, true)
        }
        for item in list {
            if let desc = IOPSGetPowerSourceDescription(blob, item)?.takeUnretainedValue() as? [String: Any] {
                let current = desc[kIOPSCurrentCapacityKey] as? Int ?? 100
                let maxCap = max(1, desc[kIOPSMaxCapacityKey] as? Int ?? 100)
                let charging = desc[kIOPSIsChargingKey] as? Bool ?? false
                let state = desc[kIOPSPowerSourceStateKey] as? String ?? ""
                let onAC = state == kIOPSACPowerValue
                return (min(100, (current * 100) / maxCap), charging, onAC)
            }
        }
        return (100, false, true)
    }

    private func readCpuLoadPercent() -> Int {
        var avg = [Double](repeating: 0, count: 3)
        if getloadavg(&avg, 3) > 0 {
            let cores = max(1, ProcessInfo.processInfo.activeProcessorCount)
            return min(100, max(0, Int(((avg[0] / Double(cores)) * 100.0).rounded())))
        }
        return 0
    }

    private func readMemoryUsage() -> (usedGB: Double, totalGB: Double) {
        let totalBytes = Double(ProcessInfo.processInfo.physicalMemory)
        var stats = vm_statistics64()
        var count = mach_msg_type_number_t(MemoryLayout<vm_statistics64_data_t>.size / MemoryLayout<integer_t>.size)
        let hostPort = mach_host_self()
        let kr = withUnsafeMutablePointer(to: &stats) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                host_statistics64(hostPort, HOST_VM_INFO64, $0, &count)
            }
        }
        let totalGB = (totalBytes / 1_073_741_824.0 * 10).rounded() / 10
        guard kr == KERN_SUCCESS else { return (0, totalGB) }
        let pageSize = Double(vm_kernel_page_size)
        let usedBytes = Double(stats.active_count + stats.wire_count + stats.compressor_page_count) * pageSize
        let usedGB = (usedBytes / 1_073_741_824.0 * 10).rounded() / 10
        return (usedGB, totalGB)
    }

    // MARK: - Helpers

    private func runBinary(_ path: String, args: [String]) {
        DispatchQueue.global(qos: .userInitiated).async {
            let proc = Process()
            proc.executableURL = URL(fileURLWithPath: path)
            proc.arguments = args
            proc.standardOutput = Pipe()
            proc.standardError = Pipe()
            try? proc.run()
        }
    }

    private func runAppleScript(_ script: String) -> String {
        let proc = Process()
        proc.executableURL = URL(fileURLWithPath: "/usr/bin/osascript")
        proc.arguments = ["-e", script]
        let pipe = Pipe()
        proc.standardOutput = pipe
        proc.standardError = Pipe()
        do {
            try proc.run()
            proc.waitUntilExit()
        } catch {
            return ""
        }
        return String(data: pipe.fileHandleForReading.readDataToEndOfFile(), encoding: .utf8) ?? ""
    }
}
