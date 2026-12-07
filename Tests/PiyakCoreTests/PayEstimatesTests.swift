import Foundation
import Testing
@testable import PiyakCore

private func utc(_ text: String) -> Date { ISO8601DateFormatter().date(from: text)! }
private var calendar: Calendar {
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = TimeZone(secondsFromGMT: 0)!
    return calendar
}
private func shift(_ start: String, hours: Double, wage: Int = 10_000) -> [WageSegment] {
    let begin = utc(start)
    return [WageSegment(start: begin, end: begin.addingTimeInterval(hours * 3600), hourlyWage: wage)]
}

@Test func weeklyAllowanceFollowsHoursOverForty() {
    // 20시간: 20/40 × 8시간 × 10,000원
    #expect(PayEstimates.weeklyAllowance(earnings: 200_000, paidSeconds: 20 * 3600) == 40_000)
    // 40시간: 8시간 × 10,030원
    #expect(PayEstimates.weeklyAllowance(earnings: 401_200, paidSeconds: 40 * 3600) == 80_240)
    // 40시간을 넘어도 주휴시간은 8시간
    #expect(PayEstimates.weeklyAllowance(earnings: 500_000, paidSeconds: 50 * 3600) == 80_000)
    // 시급이 섞이면 평균 시급(11,000원) × 4시간
    #expect(PayEstimates.weeklyAllowance(earnings: 220_000, paidSeconds: 20 * 3600) == 44_000)
}

@Test func weeklyAllowanceNeedsFifteenHours() {
    #expect(PayEstimates.weeklyAllowance(earnings: 149_000, paidSeconds: 15 * 3600 - 1) == 0)
    #expect(PayEstimates.weeklyAllowance(earnings: 150_000, paidSeconds: 15 * 3600) == 30_000)
    #expect(PayEstimates.weeklyAllowance(earnings: 0, paidSeconds: 20 * 3600) == 0)
}

@Test func weekClipsShiftsAcrossTheWeekBoundary() {
    // 2026-11-29은 일요일, 30일은 월요일. 월요일 시작 주에는 자정 이후 2시간만 들어간다.
    let records = [shift("2026-11-29T22:00:00Z", hours: 4), shift("2026-12-01T09:00:00Z", hours: 6)]
    let week = PayEstimates.week(containing: utc("2026-12-02T12:00:00Z"), records: records,
                                 firstWeekday: 2, now: utc("2026-12-03T00:00:00Z"), calendar: calendar)
    #expect(week.interval.start == utc("2026-11-30T00:00:00Z"))
    #expect(week.paidSeconds == 8 * 3600)
    #expect(week.earnings == 80_000)
    #expect(!week.qualifies)
    #expect(week.remainingToThreshold == 7 * 3600)
    #expect(week.allowance == 0)

    // 일요일 시작 주로 바꾸면 일요일 밤 근무 전체가 같은 주에 들어간다.
    let sundayWeek = PayEstimates.week(containing: utc("2026-12-02T12:00:00Z"), records: records,
                                       firstWeekday: 1, now: utc("2026-12-03T00:00:00Z"), calendar: calendar)
    #expect(sundayWeek.paidSeconds == 10 * 3600)
}

@Test func weekCountsRunningShiftUntilNow() {
    let running = [WageSegment(start: utc("2026-12-01T09:00:00Z"), end: nil, hourlyWage: 12_000)]
    let paused = [WageSegment(start: utc("2026-12-02T09:00:00Z"), end: utc("2026-12-02T10:00:00Z"), hourlyWage: 12_000),
                  WageSegment(start: utc("2026-12-02T10:00:00Z"), end: nil, hourlyWage: 0)]
    let week = PayEstimates.week(containing: utc("2026-12-02T12:00:00Z"), records: [running, paused],
                                 firstWeekday: 2, now: utc("2026-12-01T19:00:00Z").addingTimeInterval(86_400), calendar: calendar)
    // 진행 중 근무 34시간 + 쉬는 중인 기록의 유급 1시간
    #expect(week.paidSeconds == 35 * 3600)
    #expect(week.earnings == 420_000)
    #expect(week.allowance == 84_000)
}

@Test func payPeriodStartsOnChosenDay() {
    let first = PayEstimates.periodInterval(containing: utc("2026-12-03T10:00:00Z"), startDay: 1, calendar: calendar)
    #expect(first.start == utc("2026-12-01T00:00:00Z"))
    #expect(first.end == utc("2027-01-01T00:00:00Z"))
    let mid = PayEstimates.periodInterval(containing: utc("2026-12-03T10:00:00Z"), startDay: 25, calendar: calendar)
    #expect(mid.start == utc("2026-11-25T00:00:00Z"))
    #expect(mid.end == utc("2026-12-25T00:00:00Z"))
    let onStart = PayEstimates.periodInterval(containing: utc("2026-12-25T00:00:00Z"), startDay: 25, calendar: calendar)
    #expect(onStart.start == utc("2026-12-25T00:00:00Z"))
}

@Test func paydayClampsToMonthEnd() {
    let date = utc("2026-12-03T10:00:00Z")
    let tenth = PayEstimates.nextPayday(onOrAfter: date, payday: 10, calendar: calendar)!
    #expect(tenth == utc("2026-12-10T00:00:00Z"))
    #expect(PayEstimates.daysUntil(tenth, from: date, calendar: calendar) == 7)
    #expect(PayEstimates.nextPayday(onOrAfter: utc("2026-12-10T23:00:00Z"), payday: 10, calendar: calendar) == utc("2026-12-10T00:00:00Z"))
    #expect(PayEstimates.nextPayday(onOrAfter: utc("2026-12-11T00:00:00Z"), payday: 10, calendar: calendar) == utc("2027-01-10T00:00:00Z"))
    #expect(PayEstimates.nextPayday(onOrAfter: utc("2026-11-15T00:00:00Z"), payday: 31, calendar: calendar) == utc("2026-11-30T00:00:00Z"))
    #expect(PayEstimates.nextPayday(onOrAfter: utc("2027-02-01T00:00:00Z"), payday: 30, calendar: calendar) == utc("2027-02-28T00:00:00Z"))
    #expect(PayEstimates.nextPayday(onOrAfter: date, payday: 0, calendar: calendar) == nil)
}

@Test func periodEarningsMatchDailyAllocation() {
    // 11월 30일 23시~12월 1일 1시 근무는 기간 경계에서 날짜별 배분대로 나뉜다.
    let records = [shift("2026-11-30T23:00:00Z", hours: 2, wage: 10_001)]
    let now = utc("2026-12-03T00:00:00Z")
    let november = PayEstimates.period(DateInterval(start: utc("2026-11-01T00:00:00Z"), end: utc("2026-12-01T00:00:00Z")),
                                       records: records, now: now, calendar: calendar)
    let december = PayEstimates.period(DateInterval(start: utc("2026-12-01T00:00:00Z"), end: utc("2027-01-01T00:00:00Z")),
                                       records: records, now: now, calendar: calendar)
    #expect(november.earnings + december.earnings == EarningsCalculator.total(records[0], until: now))
    #expect(november.earnings == 10_001)
}

@Test func paySettingsRejectOutOfRangeValues() {
    let defaults = UserDefaults(suiteName: "pay-settings-\(UUID().uuidString)")!
    #expect(PaySettings(defaults: defaults) == PaySettings())
    defaults.set(9, forKey: PaySettings.kFirstWeekday)
    defaults.set(40, forKey: PaySettings.kPayday)
    defaults.set(31, forKey: PaySettings.kPeriodStart)
    defaults.set(-5, forKey: PaySettings.kGoal)
    defaults.set(false, forKey: PaySettings.kAllowanceEnabled)
    let settings = PaySettings(defaults: defaults)
    #expect(settings.firstWeekday == 2)
    #expect(settings.payday == 0)
    #expect(settings.periodStart == 1)
    #expect(settings.goal == 0)
    #expect(!settings.allowanceEnabled)
}

@Test func streaksCountConsecutiveLocalDays() {
    let days: Set<Date> = Set(["01", "02", "03", "05", "06"].map { utc("2026-12-\($0)T00:00:00Z") })
    let a = WorkStats.streaks(days, today: utc("2026-12-06T15:00:00Z"), calendar: calendar)
    #expect(a.longest == 3)
    #expect(a.current == 2)
    // 오늘 아직 근무하지 않았어도 어제까지 이어지면 유지
    #expect(WorkStats.streaks(days, today: utc("2026-12-07T08:00:00Z"), calendar: calendar).current == 2)
    #expect(WorkStats.streaks(days, today: utc("2026-12-08T08:00:00Z"), calendar: calendar).current == 0)
}

@Test func workStatsSplitsMidnightAndIgnoresMisclicks() {
    let records: [(segments: [WageSegment], isActive: Bool)] = [
        (shift("2026-12-01T22:00:00Z", hours: 4), false),          // 1일·2일
        (shift("2026-11-28T10:00:00Z", hours: 0.5 / 60), false),   // 30초: 근무일로 세지 않음(지난주)
        ([WageSegment(start: utc("2026-12-03T09:00:00Z"), end: nil, hourlyWage: 10_000)], true)
    ]
    let stats = WorkStats.make(records: records, now: utc("2026-12-03T12:00:00Z"), calendar: calendar)
    #expect(stats.completedShifts == 2)
    #expect(stats.paidSeconds == 4 * 3600 + 30 + 3 * 3600)
    #expect(stats.longestStreak == 3)
    #expect(stats.currentStreak == 3)
    #expect(stats.bestWeekSeconds == 7 * 3600)
}

@Test func milestonesGiveBadgesWithoutPoints() {
    var stats = WorkStats()
    #expect(Milestone.allCases.allSatisfy { !$0.isDone(stats) })
    #expect(Milestone.next(stats) == .firstShift)
    stats.completedShifts = 1
    stats.paidSeconds = 9 * 3600
    stats.catalogItems = 81
    stats.ownedItems = 4
    #expect(Milestone.firstShift.isDone(stats))
    #expect(Milestone.hours10.progress(stats).value == 9)
    #expect(Milestone.hours10.progress(stats).target == 10)
    #expect(Milestone.collectHalf.progress(stats).target == 41)
    #expect(Milestone.next(stats) == .hours10)
    stats.earnedPoints = RewardPolicy.pointsPerLevel * 4
    #expect(stats.level == 5)
    #expect(Milestone.level5.isDone(stats))
}

@Test func newBadgesAreCelebratedOnceAndAgainAfterBeingLost() {
    var stats = WorkStats()
    stats.completedShifts = 1
    stats.catalogItems = 81
    // The first check after an update only remembers badges already earned.
    let first = Milestone.newlyEarned(stats, seen: nil)
    #expect(first.earned.isEmpty)
    #expect(first.seen == ["firstShift"])
    // Nothing new: nothing to celebrate.
    #expect(Milestone.newlyEarned(stats, seen: first.seen).earned.isEmpty)
    // Two badges in one stop are both celebrated, in definition order.
    stats.paidSeconds = 10 * 3600
    stats.earnedPoints = RewardPolicy.pointsPerLevel * 4
    let second = Milestone.newlyEarned(stats, seen: first.seen)
    #expect(second.earned == [.hours10, .level5])
    #expect(second.seen == ["firstShift", "hours10", "level5"])
    // Deleting records drops a badge from the list, so earning it again is celebrated again.
    stats.paidSeconds = 2 * 3600
    let lost = Milestone.newlyEarned(stats, seen: second.seen)
    #expect(lost.earned.isEmpty)
    #expect(!lost.seen.contains("hours10"))
    stats.paidSeconds = 11 * 3600
    #expect(Milestone.newlyEarned(stats, seen: lost.seen).earned == [.hours10])
}
