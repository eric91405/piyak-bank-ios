#if os(iOS)
import ActivityKit
import Foundation
import WidgetKit

/// 근무 상태가 바뀔 때마다 잠금화면·다이나믹 아일랜드의 라이브 액티비티를 맞춘다.
/// 저장된 근무(`SessionSnapshot`)가 기준이며, 라이브 액티비티는 그 결과를 보여 주기만 한다.
@MainActor
final class WorkActivityManager {
    static let shared = WorkActivityManager()
    static let kEnabled = "live_activity_enabled"
    /// 근무를 마친 뒤 결과를 잠금화면에 남겨 두는 시간
    static let finishedLinger: TimeInterval = 15 * 60

    private var lastRunning: SessionSnapshot?
    /// 저장을 마친 근무의 구간을 읽는다. 끝난 화면은 저장된 값과 같아야 한다.
    var savedSegments: ((String) -> [WageSegment]?)?
    private var defaults: UserDefaults { AppConfig.shared ?? .standard }

    var isEnabled: Bool {
        get { defaults.object(forKey: Self.kEnabled) as? Bool ?? true }
        set { defaults.set(newValue, forKey: Self.kEnabled) }
    }

    var systemAllowsActivities: Bool { ActivityAuthorizationInfo().areActivitiesEnabled }

    func sync(_ snapshot: SessionSnapshot, now: Date = .now) {
        let activities = Activity<PiyakWorkAttributes>.activities
        guard isEnabled, let id = snapshot.sessionId,
              let state = PiyakWorkAttributes.ContentState(snapshot: snapshot, at: now) else {
            finish(activities, now: now, keepResult: isEnabled)
            lastRunning = nil
            reloadControls()
            return
        }
        lastRunning = snapshot
        // 다른 근무의 표시는 남기지 않는다(다른 창·워치에서 바뀐 경우).
        for activity in activities where activity.attributes.sessionId != id && Self.isLive(activity) {
            let final = activity.content.state
            Task { await activity.end(ActivityContent(state: final, staleDate: nil), dismissalPolicy: .immediate) }
        }
        if let existing = activities.first(where: { $0.attributes.sessionId == id }) {
            // 사용자가 잠금화면에서 지운 근무는 다시 띄우지 않는다.
            guard Self.isLive(existing), state.differs(from: existing.content.state) else { reloadControls(); return }
            Task { await existing.update(ActivityContent(state: state, staleDate: nil)) }
        } else if systemAllowsActivities {
            do {
                _ = try Activity.request(attributes: PiyakWorkAttributes(sessionId: id, startedAt: snapshot.startedAt ?? now),
                                         content: ActivityContent(state: state, staleDate: nil), pushType: nil)
            } catch {
                // 앱이 백그라운드에서 깨어난 경우(워치 명령 등)에는 시작할 수 없다. 다음에 앱을 열 때 다시 맞춘다.
            }
        }
        reloadControls()
    }

    private func finish(_ activities: [Activity<PiyakWorkAttributes>], now: Date, keepResult: Bool) {
        for activity in activities where Self.isLive(activity) {
            var final = activity.content.state
            let matched = lastRunning?.sessionId == activity.attributes.sessionId
            // 결과는 저장된 기록에서만 읽는다. 기록이 없으면(근무 중 삭제·초기화) 결과를 남기지 않는다.
            let saved = matched ? savedSegments?(activity.attributes.sessionId) : nil
            if let saved {
                final.paidSeconds = EarningsCalculator.workingSeconds(saved, until: now)
                final.earned = EarningsCalculator.total(saved, until: now)
                final.capturedAt = now
            }
            final.finished = true
            final.isPaused = true
            let policy: ActivityUIDismissalPolicy = keepResult && saved != nil
                ? .after(now.addingTimeInterval(Self.finishedLinger)) : .immediate
            Task { await activity.end(ActivityContent(state: final, staleDate: nil), dismissalPolicy: policy) }
        }
    }

    private static func isLive(_ activity: Activity<PiyakWorkAttributes>) -> Bool {
        activity.activityState == .active || activity.activityState == .stale
    }

    private func reloadControls() {
        if #available(iOS 18.0, *) {
            ControlCenter.shared.reloadControls(ofKind: "PiyakWorkControl")
        }
    }
}
#endif
