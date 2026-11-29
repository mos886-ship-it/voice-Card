// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "DylanHostAdmin",
    platforms: [.macOS(.v14)],
    targets: [
        .executableTarget(name: "DylanHostAdmin"),
        .testTarget(name: "DylanHostAdminTests", dependencies: ["DylanHostAdmin"])
    ]
)
