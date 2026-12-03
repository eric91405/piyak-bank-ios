#if os(iOS)
import ActivityKit
import Foundation

/// 잠금화면·다이나믹 아일랜드에 보여 주는 진행 중 근무(라이브 액티비티).
/// 앱과 위젯 확장이 함께 쓰며, 돈은 앱이 상태를 바꿀 때만 갱신된다.
/// 계속 흐르는 값은 유급 근무 시간 타이머뿐이다(시스템이 그린다).
struct PiyakWorkAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var isPaused: Bool
        /// `capturedAt` 시점까지의 휴식 제외 근무 시간
        var paidSeconds: TimeInterval
        var capturedAt: Date
        /// `capturedAt` 시점까지의 이번 근무 예상 수익
        var earned: Int
        /// 마지막 유급 구간의 시급
        var wage: Int
        var finished = false

        /// 휴식을 뺀 근무 시간이 0부터 흐르도록 맞춘 가상의 시작 시각
        var timerStart: Date { capturedAt.addingTimeInterval(-paidSeconds) }
    }

    var sessionId: String
    var startedAt: Date
}

extension PiyakWorkAttributes.ContentState {
    init?(snapshot: SessionSnapshot, at date: Date) {
        guard snapshot.isRunning, let segments = snapshot.segments else { return nil }
        self.init(isPaused: snapshot.isPaused,
                  paidSeconds: EarningsCalculator.workingSeconds(segments, until: date),
                  capturedAt: date,
                  earned: EarningsCalculator.total(segments, until: date),
                  wage: segments.last(where: { $0.hourlyWage > 0 })?.hourlyWage ?? snapshot.wage)
    }

    /// 같은 근무에서 화면에 보이는 값이 바뀌었는지. `capturedAt`만 다른 갱신은 보내지 않는다.
    func differs(from other: Self) -> Bool {
        isPaused != other.isPaused || wage != other.wage || finished != other.finished
            || abs(timerStart.timeIntervalSince(other.timerStart)) >= 1
            || (isPaused && earned != other.earned)
    }
}
#endif
