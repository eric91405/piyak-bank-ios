import Foundation

/// 도감·근무 목표 배지. 배지는 포인트를 주지 않는다(포인트는 타이머 보상 원장만 바꾼다).
/// 근무 시간·연속 근무는 기기 현지 달력, 레벨은 타이머로 받은 포인트 기준이다.
struct WorkStats: Equatable, Sendable {
    var paidSeconds: TimeInterval = 0
    var completedShifts = 0
    var longestStreak = 0
    var currentStreak = 0
    var bestWeekSeconds: TimeInterval = 0
    var earnedPoints = 0
    var ownedItems = 0
    var catalogItems = 0

    var level: Int { max(1, earnedPoints / RewardPolicy.pointsPerLevel + 1) }

    /// 기록 목록에서 근무 통계를 만든다. 진행 중인 근무는 시간에는 들어가지만 완료 횟수에는 빠진다.
    static func make(records: [(segments: [WageSegment], isActive: Bool)], now: Date,
                     firstWeekday: Int = PayEstimates.defaultFirstWeekday, calendar: Calendar = .current) -> WorkStats {
        var stats = WorkStats()
        var workDays = Set<Date>()
        var weeks: [Date: TimeInterval] = [:]
        let weekCalendar = PayEstimates.calendar(firstWeekday: firstWeekday, base: calendar)
        for record in records {
            if !record.isActive { stats.completedShifts += 1 }
            for segment in record.segments where segment.hourlyWage > 0 {
                let end = min(segment.end ?? now, now)
                var cursor = segment.start
                while cursor < end {
                    let day = calendar.startOfDay(for: cursor)
                    guard let next = calendar.date(byAdding: .day, value: 1, to: day), next > cursor else { break }
                    let stop = min(end, next)
                    let seconds = stop.timeIntervalSince(cursor)
                    stats.paidSeconds += seconds
                    // 1분 미만의 잘못 누른 기록으로 연속 근무가 이어지지 않게 한다.
                    if seconds >= 60 { workDays.insert(day) }
                    if let week = weekCalendar.dateInterval(of: .weekOfYear, for: cursor)?.start {
                        weeks[week, default: 0] += seconds
                    }
                    cursor = stop
                }
            }
        }
        stats.bestWeekSeconds = weeks.values.max() ?? 0
        (stats.longestStreak, stats.currentStreak) = streaks(workDays, today: now, calendar: calendar)
        return stats
    }

    /// 가장 긴 연속 근무일과, 오늘 또는 어제까지 이어지는 현재 연속 근무일.
    static func streaks(_ days: Set<Date>, today: Date, calendar: Calendar = .current) -> (longest: Int, current: Int) {
        let sorted = days.map { calendar.startOfDay(for: $0) }.sorted()
        var longest = 0
        var run = 0
        var previous: Date?
        for day in sorted {
            if let previous, calendar.date(byAdding: .day, value: 1, to: previous) == day { run += 1 } else { run = 1 }
            longest = max(longest, run)
            previous = day
        }
        let start = calendar.startOfDay(for: today)
        let set = Set(sorted)
        var cursor = set.contains(start) ? start : (calendar.date(byAdding: .day, value: -1, to: start) ?? start)
        var current = 0
        while set.contains(cursor) {
            current += 1
            guard let before = calendar.date(byAdding: .day, value: -1, to: cursor) else { break }
            cursor = before
        }
        return (longest, current)
    }
}

enum Milestone: String, CaseIterable, Identifiable, Sendable {
    case firstShift, hours10, hours50, hours100, hours300
    case streak3, streak7, fullWeek
    case level5, level10
    case collect10, collectHalf, collectAll

    var id: String { rawValue }

    var title: String {
        switch self {
        case .firstShift: "첫 출근"
        case .hours10: "열 시간의 성실함"
        case .hours50: "오십 시간 베테랑"
        case .hours100: "백 시간 장인"
        case .hours300: "삼백 시간 전설"
        case .streak3: "사흘 연속 근무"
        case .streak7: "일주일 연속 근무"
        case .fullWeek: "한 주 15시간"
        case .level5: "삐약이 Lv.5"
        case .level10: "삐약이 Lv.10"
        case .collect10: "수집의 첫걸음"
        case .collectHalf: "방 절반 채우기"
        case .collectAll: "도감 완성"
        }
    }

    var detail: String {
        switch self {
        case .firstShift: "근무를 한 번 마쳐요"
        case .hours10: "휴식을 뺀 근무 10시간"
        case .hours50: "휴식을 뺀 근무 50시간"
        case .hours100: "휴식을 뺀 근무 100시간"
        case .hours300: "휴식을 뺀 근무 300시간"
        case .streak3: "3일 연속으로 근무해요"
        case .streak7: "7일 연속으로 근무해요"
        case .fullWeek: "한 주에 15시간 이상 근무해요"
        case .level5: "타이머 보상으로 레벨 5"
        case .level10: "타이머 보상으로 레벨 10"
        case .collect10: "아이템 10개 모으기"
        case .collectHalf: "도감의 절반 모으기"
        case .collectAll: "모든 아이템 모으기"
        }
    }

    var symbol: String {
        switch self {
        case .firstShift: "figure.walk.arrival"
        case .hours10, .hours50, .hours100, .hours300: "clock.badge.checkmark.fill"
        case .streak3, .streak7: "flame.fill"
        case .fullWeek: "calendar.badge.checkmark"
        case .level5, .level10: "leaf.fill"
        case .collect10, .collectHalf, .collectAll: "books.vertical.fill"
        }
    }

    /// (현재 값, 목표 값). 둘 다 같은 단위라 진행률 막대와 문구에 그대로 쓴다.
    func progress(_ stats: WorkStats) -> (value: Int, target: Int) {
        let hours = Int(stats.paidSeconds / 3600)
        switch self {
        case .firstShift: return (stats.completedShifts, 1)
        case .hours10: return (hours, 10)
        case .hours50: return (hours, 50)
        case .hours100: return (hours, 100)
        case .hours300: return (hours, 300)
        case .streak3: return (stats.longestStreak, 3)
        case .streak7: return (stats.longestStreak, 7)
        case .fullWeek: return (Int(stats.bestWeekSeconds / 3600), 15)
        case .level5: return (stats.level, 5)
        case .level10: return (stats.level, 10)
        case .collect10: return (stats.ownedItems, 10)
        case .collectHalf: return (stats.ownedItems, max(1, (stats.catalogItems + 1) / 2))
        case .collectAll: return (stats.ownedItems, max(1, stats.catalogItems))
        }
    }

    var unit: String {
        switch self {
        case .firstShift: "회"
        case .hours10, .hours50, .hours100, .hours300, .fullWeek: "시간"
        case .streak3, .streak7: "일"
        case .level5, .level10: ""
        case .collect10, .collectHalf, .collectAll: "개"
        }
    }

    func isDone(_ stats: WorkStats) -> Bool {
        let p = progress(stats)
        return p.value >= p.target
    }

    /// 레벨은 1부터 시작하므로 진행률을 셀 때 출발점을 빼 준다.
    private var baseline: Int {
        switch self {
        case .level5, .level10: 1
        default: 0
        }
    }

    func ratio(_ stats: WorkStats) -> Double {
        let p = progress(stats)
        let span = max(1, p.target - baseline)
        return min(1, max(0, Double(p.value - baseline) / Double(span)))
    }

    /// 새로 받은 배지와, 다음 비교에 쓸 '이미 축하한 배지' 목록.
    /// 처음 확인할 때(`seen == nil`)는 이미 받은 배지를 축하하지 않고 기록만 한다.
    /// 기록을 지우거나 초기화해 조건에서 벗어난 배지는 목록에서도 빠지므로, 다시 받으면 또 축하한다.
    static func newlyEarned(_ stats: WorkStats, seen: Set<String>?) -> (earned: [Milestone], seen: Set<String>) {
        let done = Set(allCases.filter { $0.isDone(stats) }.map(\.rawValue))
        guard let seen else { return ([], done) }
        return (allCases.filter { done.contains($0.rawValue) && !seen.contains($0.rawValue) }, done)
    }

    /// 다음 목표. 첫 근무 전에는 '첫 출근', 그 뒤에는 아직 못 받은 배지 중 진행률이 가장 높은 것(같으면 정의 순서).
    static func next(_ stats: WorkStats) -> Milestone? {
        if !Milestone.firstShift.isDone(stats) { return .firstShift }
        return allCases.filter { !$0.isDone(stats) }.max { a, b in
            let ra = a.ratio(stats), rb = b.ratio(stats)
            if ra == rb { return allCases.firstIndex(of: a)! > allCases.firstIndex(of: b)! }
            return ra < rb
        }
    }
}
