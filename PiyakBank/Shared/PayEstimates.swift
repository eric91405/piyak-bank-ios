import Foundation

/// 주휴수당·월급날 예상. 모두 세전 참고치이며 실제 급여나 법적 판단을 대신하지 않는다.
/// 예상 수익(`EarningsCalculator`)과 같은 기기 현지 달력을 쓰고, 포인트(KST 고정)와 섞지 않는다.
enum PayEstimates {
    /// 1주 소정근로시간 15시간 이상이면 주휴수당 대상이 될 수 있다.
    static let weeklyAllowanceThreshold: TimeInterval = 15 * 3600
    /// 주 40시간 이상이면 주휴시간은 8시간에서 더 늘지 않는다.
    static let fullTimeWeek: TimeInterval = 40 * 3600
    static let defaultFirstWeekday = 2 // 월요일

    struct WeekSummary: Equatable, Sendable {
        var interval: DateInterval
        var paidSeconds: TimeInterval
        var earnings: Int
        /// 15시간 미만이면 0.
        var allowance: Int

        var qualifies: Bool { paidSeconds >= PayEstimates.weeklyAllowanceThreshold }
        var remainingToThreshold: TimeInterval { max(0, PayEstimates.weeklyAllowanceThreshold - paidSeconds) }
    }

    struct PeriodSummary: Equatable, Sendable {
        var interval: DateInterval
        var earnings: Int
    }

    // MARK: - 기간 계산

    static func calendar(firstWeekday: Int, base: Calendar = .current) -> Calendar {
        var calendar = base
        calendar.firstWeekday = (1...7).contains(firstWeekday) ? firstWeekday : defaultFirstWeekday
        return calendar
    }

    static func weekInterval(containing date: Date, firstWeekday: Int, calendar base: Calendar = .current) -> DateInterval {
        let calendar = calendar(firstWeekday: firstWeekday, base: base)
        if let week = calendar.dateInterval(of: .weekOfYear, for: date) { return week }
        let start = calendar.startOfDay(for: date)
        return DateInterval(start: start, duration: 7 * 24 * 3600)
    }

    /// 정산 시작일(1~28)부터 다음 달 같은 날 전까지.
    static func periodInterval(containing date: Date, startDay: Int, calendar: Calendar = .current) -> DateInterval {
        let day = min(28, max(1, startDay))
        var components = calendar.dateComponents([.year, .month], from: date)
        components.day = day
        let thisMonthStart = calendar.date(from: components).map { calendar.startOfDay(for: $0) } ?? calendar.startOfDay(for: date)
        let start = date >= thisMonthStart
            ? thisMonthStart
            : (calendar.date(byAdding: .month, value: -1, to: thisMonthStart) ?? thisMonthStart)
        let end = calendar.date(byAdding: .month, value: 1, to: start) ?? start.addingTimeInterval(30 * 24 * 3600)
        return DateInterval(start: start, end: end)
    }

    /// 이번 달 또는 다음 달의 월급날(그날 0시). 없는 날짜(31일 등)는 그달 말일로 당긴다.
    static func nextPayday(onOrAfter date: Date, payday: Int, calendar: Calendar = .current) -> Date? {
        guard (1...31).contains(payday) else { return nil }
        let today = calendar.startOfDay(for: date)
        for offset in 0...1 {
            guard let month = calendar.date(byAdding: .month, value: offset, to: today),
                  let range = calendar.range(of: .day, in: .month, for: month) else { continue }
            var components = calendar.dateComponents([.year, .month], from: month)
            components.day = min(payday, range.count)
            if let candidate = calendar.date(from: components).map({ calendar.startOfDay(for: $0) }), candidate >= today {
                return candidate
            }
        }
        return nil
    }

    static func daysUntil(_ day: Date, from date: Date, calendar: Calendar = .current) -> Int {
        calendar.dateComponents([.day], from: calendar.startOfDay(for: date), to: calendar.startOfDay(for: day)).day ?? 0
    }

    // MARK: - 금액·시간 합산

    /// 구간 안의 유급(시급 > 0) 근무 시간. 진행 중인 구간은 `now`까지 센다.
    static func paidSeconds(_ segments: [WageSegment], in interval: DateInterval, until now: Date) -> TimeInterval {
        segments.reduce(0) { result, segment in
            guard segment.hourlyWage > 0 else { return result }
            let start = max(segment.start, interval.start)
            let end = min(segment.end ?? now, now, interval.end)
            return result + max(0, end.timeIntervalSince(start))
        }
    }

    /// 날짜별 배분(`EarningsCalculator.daily`)을 그대로 더해 기록·달력 화면과 같은 금액이 나오게 한다.
    /// 구간 경계는 현지 자정이어야 한다.
    static func earnings(_ segments: [WageSegment], in interval: DateInterval, until now: Date,
                         calendar: Calendar = .current) -> Int {
        guard segments.contains(where: { $0.start < interval.end && ($0.end ?? now) > interval.start }) else { return 0 }
        return EarningsCalculator.daily(segments, until: now, calendar: calendar)
            .filter { $0.day >= interval.start && $0.day < interval.end }
            .reduce(0) { $0 + $1.amount }
    }

    /// 주휴수당 = (주 근무시간 ÷ 40, 최대 1) × 8시간 × 평균 시급.
    /// 평균 시급 = 그 주 예상 수익 ÷ 근무시간이므로 수익 × 8h ÷ max(근무시간, 40h)로 한 번에 나눈다.
    static func weeklyAllowance(earnings: Int, paidSeconds: TimeInterval) -> Int {
        guard earnings > 0, paidSeconds >= weeklyAllowanceThreshold else { return 0 }
        let worked = Decimal((paidSeconds * 1000).rounded())
        let divisor = max(worked, Decimal(fullTimeWeek * 1000))
        return floorToInt(Decimal(earnings) * Decimal(8 * 3600 * 1000) / divisor)
    }

    static func week(containing date: Date, records: [[WageSegment]], firstWeekday: Int,
                     now: Date, calendar: Calendar = .current) -> WeekSummary {
        let interval = weekInterval(containing: date, firstWeekday: firstWeekday, calendar: calendar)
        var seconds: TimeInterval = 0
        var earned = 0
        for segments in records {
            seconds += paidSeconds(segments, in: interval, until: now)
            earned += earnings(segments, in: interval, until: now, calendar: calendar)
        }
        return WeekSummary(interval: interval, paidSeconds: seconds, earnings: earned,
                           allowance: weeklyAllowance(earnings: earned, paidSeconds: seconds))
    }

    static func period(_ interval: DateInterval, records: [[WageSegment]], now: Date,
                       calendar: Calendar = .current) -> PeriodSummary {
        PeriodSummary(interval: interval, earnings: records.reduce(0) {
            $0 + earnings($1, in: interval, until: now, calendar: calendar)
        })
    }
}

/// 급여 계산 설정. 위젯·워치가 아닌 iPhone 화면만 읽는다.
struct PaySettings: Equatable, Sendable {
    static let kAllowanceEnabled = "pay_allowance_enabled"
    static let kFirstWeekday = "pay_first_weekday"
    static let kPayday = "pay_payday"
    static let kPeriodStart = "pay_period_start"
    static let kGoal = "pay_goal"
    static let maximumGoal = 100_000_000

    var allowanceEnabled = true
    var firstWeekday = PayEstimates.defaultFirstWeekday
    /// 0이면 정하지 않음, 31은 말일.
    var payday = 0
    var periodStart = 1
    /// 0이면 목표 없음.
    var goal = 0

    init() {}

    init(defaults: UserDefaults) {
        allowanceEnabled = defaults.object(forKey: Self.kAllowanceEnabled) as? Bool ?? true
        let weekday = defaults.integer(forKey: Self.kFirstWeekday)
        firstWeekday = (1...7).contains(weekday) ? weekday : PayEstimates.defaultFirstWeekday
        let payday = defaults.integer(forKey: Self.kPayday)
        self.payday = (0...31).contains(payday) ? payday : 0
        let start = defaults.integer(forKey: Self.kPeriodStart)
        periodStart = (1...28).contains(start) ? start : 1
        let goal = defaults.integer(forKey: Self.kGoal)
        self.goal = (0...Self.maximumGoal).contains(goal) ? goal : 0
    }
}
