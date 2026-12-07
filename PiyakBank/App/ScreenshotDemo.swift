#if DEBUG && targetEnvironment(simulator)
import Foundation
import SwiftData

/// Launch-only QA for App Store screenshots: `--piyak-screenshot-demo` (with `--piyak-test-points`).
/// Simulator Debug builds only. On an empty store it adds a month of manual records through the
/// same API as 「놓친 근무 추가」, pay settings that put this week over the 15-hour line, and a few
/// purchases. Manual records never earn points, so the economy rules stay those of the app.
@MainActor
enum ScreenshotDemo {
    static func seedIfRequested(context: ModelContext, economy: EconomyStore) throws {
        guard ProcessInfo.processInfo.arguments.contains("--piyak-screenshot-demo") else { return }
        guard try context.fetchCount(FetchDescriptor<WorkSession>()) == 0 else { return }

        let wage = 10_320
        let calendar = Calendar.current
        let today = calendar.startOfDay(for: .now)
        // (days ago, start hour, hours). Days 6, 5, 4 and 2 make 18 hours in the week below.
        let plan: [(Int, Int, Int)] = [
            (6, 10, 5), (5, 17, 4), (4, 10, 5), (2, 11, 4),
            (8, 17, 4), (9, 10, 5), (11, 10, 5), (12, 17, 4), (13, 11, 3),
            (15, 10, 5), (16, 17, 4), (18, 10, 5), (20, 11, 4),
            (22, 17, 4), (23, 10, 5), (25, 10, 5), (27, 11, 4), (29, 17, 4), (30, 10, 5),
        ]
        for (daysAgo, hour, hours) in plan {
            guard let day = calendar.date(byAdding: .day, value: -daysAgo, to: today),
                  let start = calendar.date(bySettingHour: hour, minute: 0, second: 0, of: day),
                  let end = calendar.date(byAdding: .hour, value: hours, to: start) else { continue }
            try economy.replaceRecord(nil, segments: [WageSegment(start: start, end: end, hourlyWage: wage)])
        }

        let shared = AppConfig.shared ?? .standard
        shared.set(wage, forKey: "hourly_wage")
        if let weekStart = calendar.date(byAdding: .day, value: -6, to: today) {
            shared.set(calendar.component(.weekday, from: weekStart), forKey: PaySettings.kFirstWeekday)
        }
        shared.set(true, forKey: PaySettings.kAllowanceEnabled)
        shared.set(1, forKey: PaySettings.kPeriodStart)
        shared.set(10, forKey: PaySettings.kPayday)
        shared.set(600_000, forKey: PaySettings.kGoal)
        UserDefaults.standard.set(true, forKey: "did_onboard")

        try? economy.unlockPlace("farm")
        let purchases: [(String, Bool)] = [
            ("bodyFront.overalls", true), ("headTop.straw_hat", true), ("rug.cloud", true),
            ("bigFurniture.sofa", true), ("wallDeco.garland", true), ("floorProp.lamp", true),
            ("neck.scarf_coral", false), ("eyes.round_glasses", false),
            ("streetProp.flower_cart", true), ("farmProp.beehive", true),
        ]
        for (id, equip) in purchases { try? economy.purchase(id, equip: equip) }
    }

    /// `-piyak_screenshot_tab decorate|history|settings|collection`: the tab shown at launch.
    /// Opening a tab by link asks for confirmation first, which a capture cannot answer.
    static var initialTab: AppRouter.Tab {
        switch UserDefaults.standard.string(forKey: "piyak_screenshot_tab") {
        case "decorate": .decorate
        case "history": .history
        case "settings": .settings
        default: .home
        }
    }

    /// `collection` pushes 「도감과 배지」 on Home, as tapping the next-badge card does.
    static var opensCollection: Bool { UserDefaults.standard.string(forKey: "piyak_screenshot_tab") == "collection" }

    /// `--piyak-screenshot-start`: starts a timer session at launch, the same as tapping 「근무 시작」,
    /// so the work card and the Live Activity can be captured without touching the screen.
    static func startIfRequested(_ controller: SessionController) {
        guard ProcessInfo.processInfo.arguments.contains("--piyak-screenshot-start"),
              !controller.snapshot.isRunning else { return }
        _ = controller.perform { try controller.start() }
    }
}
#endif
