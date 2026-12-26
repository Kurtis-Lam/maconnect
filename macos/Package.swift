// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "MaConnect",
    platforms: [
        .macOS(.v13)
    ],
    products: [
        .executable(name: "MaConnect", targets: ["MaConnect"])
    ],
    targets: [
        .executableTarget(
            name: "MaConnect",
            path: "Sources/MaConnect",
            linkerSettings: [
                .linkedFramework("AppKit"),
                .linkedFramework("SwiftUI"),
                .linkedFramework("Network"),
                .linkedFramework("ScreenCaptureKit"),
                .linkedFramework("CoreGraphics"),
                .linkedFramework("CoreImage"),
                .linkedFramework("CoreMedia"),
                .linkedFramework("CoreVideo"),
                .linkedFramework("ApplicationServices"),
                .linkedFramework("IOKit"),
                .linkedFramework("CryptoKit")
            ]
        )
    ]
)
