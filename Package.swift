// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "PiyakCore",
    platforms: [.macOS(.v15)],
    products: [.library(name: "PiyakCore", targets: ["PiyakCore"])],
    targets: [
        .target(name: "PiyakCore", path: "PiyakBank", exclude: [
            "App/PiyakBankApp.swift", "Views", "Watch", "Widget", "Assets.xcassets", "Info.plist", "PiyakBank.entitlements",
            "Services/NotificationScheduler.swift", "Services/WatchSync.swift",
            "PrivacyInfo.xcprivacy", "Shared/DesignTokens.swift"
        ], sources: ["Shared/AppConfig.swift", "Shared/EarningsCalculator.swift", "Shared/Economy.swift", "Shared/PiyakActivityPlan.swift", "Shared/PiyakTalk.swift", "Shared/RewardPolicy.swift", "Shared/RewardTracking.swift",
                     "Shared/StoreMigration.swift", "Shared/ReminderScheduling.swift", "Shared/WatchState.swift",
                     "Shared/PayEstimates.swift", "Shared/Milestones.swift", "Shared/Snacks.swift", "Shared/Garden.swift", "Shared/PiyakRoomLayout.swift", "Shared/PiyakSpots.swift",
                     "Services/WorkSession.swift", "Services/SessionController.swift"]),
        .testTarget(name: "PiyakCoreTests", dependencies: ["PiyakCore"], path: "Tests/PiyakCoreTests")
    ],
    swiftLanguageModes: [.v5]
)
