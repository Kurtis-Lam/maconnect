import Foundation
import ScreenCaptureKit
import CoreImage
import CoreGraphics
import CoreMedia
import CoreVideo

final class ScreenStreamer: NSObject, SCStreamOutput, SCStreamDelegate {
    private let lock = NSLock()
    private let sampleQueue = DispatchQueue(label: "com.maconnect.screen.sample", qos: .userInteractive)
    private let ciContext = CIContext(options: [.useSoftwareRenderer: false])
    private let colorSpace = CGColorSpaceCreateDeviceRGB()

    private var stream: SCStream?
    private var isEncoding = false
    private var currentDisplayIndex = 0
    private var currentFps = 18
    private var currentQuality: CGFloat = 0.52
    private var currentMaxWidth = 1280
    private var activeSubscribers = 0

    var onFrame: ((Data) -> Void)?

    func configureAndStart(displayIndex: Int, fps: Int, quality: Double, maxWidth: Int) {
        lock.lock()
        let clampedFps = max(5, min(30, fps))
        let clampedQuality = CGFloat(max(0.2, min(0.9, quality)))
        let clampedWidth = max(480, min(2560, maxWidth))
        let needsRestart = stream == nil || currentDisplayIndex != displayIndex || currentFps != clampedFps || currentMaxWidth != clampedWidth
        currentDisplayIndex = displayIndex
        currentFps = clampedFps
        currentQuality = clampedQuality
        currentMaxWidth = clampedWidth
        activeSubscribers = max(1, activeSubscribers)
        lock.unlock()

        if needsRestart {
            Task { [weak self] in
                await self?.restartStream()
            }
        }
    }

    func updateSubscriberCount(_ count: Int) {
        lock.lock()
        activeSubscribers = count
        lock.unlock()
        if count <= 0 {
            Task { [weak self] in
                await self?.stopStream()
            }
        }
    }

    func stop() {
        Task { [weak self] in
            await self?.stopStream()
        }
    }

    private func stopStream() async {
        let existing: SCStream? = lock.withLock {
            let s = stream
            stream = nil
            return s
        }
        if let s = existing {
            try? await s.stopCapture()
        }
    }

    private func restartStream() async {
        await stopStream()

        let params: (wantedSubscribers: Int, displayIdx: Int, fps: Int, maxW: Int) = lock.withLock {
            (activeSubscribers, currentDisplayIndex, currentFps, currentMaxWidth)
        }
        let wantedSubscribers = params.wantedSubscribers
        let displayIdx = params.displayIdx
        let fps = params.fps
        let maxW = params.maxW

        guard wantedSubscribers > 0 else { return }

        do {
            let content = try await SCShareableContent.excludingDesktopWindows(false, onScreenWindowsOnly: true)
            let mainId = CGMainDisplayID()
            let displays = content.displays.sorted { ($0.displayID == mainId ? 0 : 1) < ($1.displayID == mainId ? 0 : 1) }
            guard !displays.isEmpty else { return }
            let target = displays.indices.contains(displayIdx) ? displays[displayIdx] : displays[0]

            let scale = min(1.0, Double(maxW) / max(1.0, Double(target.width)))
            let outW = max(320, Int((Double(target.width) * scale).rounded()) & ~1)
            let outH = max(200, Int((Double(target.height) * scale).rounded()) & ~1)

            let filter = SCContentFilter(display: target, excludingWindows: [])
            let config = SCStreamConfiguration()
            config.width = outW
            config.height = outH
            config.minimumFrameInterval = CMTime(value: 1, timescale: CMTimeScale(fps))
            config.pixelFormat = kCVPixelFormatType_32BGRA
            config.showsCursor = true
            config.queueDepth = 3

            let newStream = SCStream(filter: filter, configuration: config, delegate: self)
            try newStream.addStreamOutput(self, type: .screen, sampleHandlerQueue: sampleQueue)
            try await newStream.startCapture()

            let kept: Bool = lock.withLock {
                if activeSubscribers > 0 {
                    stream = newStream
                    return true
                }
                return false
            }
            if !kept {
                try? await newStream.stopCapture()
            }
        } catch {
            NSLog("MAConnect ScreenStreamer error: \(error.localizedDescription)")
        }
    }

    func stream(_ stream: SCStream, didOutputSampleBuffer sampleBuffer: CMSampleBuffer, of type: SCStreamOutputType) {
        guard type == .screen, sampleBuffer.isValid else { return }
        guard let attachments = CMSampleBufferGetSampleAttachmentsArray(sampleBuffer, createIfNecessary: false) as? [[SCStreamFrameInfo: Any]],
              let statusRaw = attachments.first?[.status] as? Int,
              let status = SCFrameStatus(rawValue: statusRaw),
              status == .complete else {
            return
        }
        guard let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }

        lock.lock()
        if isEncoding || activeSubscribers <= 0 {
            lock.unlock()
            return
        }
        isEncoding = true
        let quality = currentQuality
        let displayIdx = UInt8(clamping: currentDisplayIndex)
        lock.unlock()

        defer {
            lock.lock()
            isEncoding = false
            lock.unlock()
        }

        let width = UInt16(clamping: CVPixelBufferGetWidth(pixelBuffer))
        let height = UInt16(clamping: CVPixelBufferGetHeight(pixelBuffer))
        let ciImage = CIImage(cvPixelBuffer: pixelBuffer)
        let options: [CIImageRepresentationOption: Any] = [
            kCGImageDestinationLossyCompressionQuality as CIImageRepresentationOption: quality
        ]
        guard let jpeg = ciContext.jpegRepresentation(of: ciImage, colorSpace: colorSpace, options: options) else {
            return
        }

        // 12-byte header: "MCFR" + width(u16BE) + height(u16BE) + displayIdx(u8) + flags(u8) + reserved(u16)
        var packet = Data(capacity: 12 + jpeg.count)
        packet.append(contentsOf: [0x4D, 0x43, 0x46, 0x52])
        packet.append(UInt8((width >> 8) & 0xFF))
        packet.append(UInt8(width & 0xFF))
        packet.append(UInt8((height >> 8) & 0xFF))
        packet.append(UInt8(height & 0xFF))
        packet.append(displayIdx)
        packet.append(0)
        packet.append(0)
        packet.append(0)
        packet.append(jpeg)

        onFrame?(packet)
    }

    func stream(_ stream: SCStream, didStopWithError error: Error) {
        NSLog("MAConnect SCStream stopped: \(error.localizedDescription)")
        lock.lock()
        if self.stream === stream {
            self.stream = nil
        }
        lock.unlock()
    }
}
